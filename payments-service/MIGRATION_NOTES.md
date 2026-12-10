# payments-service migration notes

Spring Boot 2.7.18 on Java 11 to Spring Boot 4.2.0 on Java 21, in two hops:

1. Boot 2.7.18 to 3.5.16, with Java 11 to 21 in the same hop.
2. Boot 3.5.16 to 4.2.0.

Each hop is its own commit and ended with `make test`, `make lint` and `make contract` passing for
payments-service. The repo-level log in [`../MIGRATION_NOTES.md`](../MIGRATION_NOTES.md) points here.

## 1. Versions

| | `main` | Hop 1 | Hop 2 |
| --- | --- | --- | --- |
| Spring Boot | 2.7.18 | 3.5.16 | |
| Java (`<java.version>`) | 11 | 21 | |
| Spring Framework | 5.3.x | 6.2.19 | |
| Hibernate ORM | 5.6.x | 6.6.53.Final | |
| Hibernate Validator | 6.2.x | 8.0.3.Final | |
| Jackson | 2.13.x | 2.21.4 | |
| Tomcat | 9.0.x | 10.1.55 | |
| H2 | 2.1.214 | 2.3.232 | |
| WireMock (test) | `com.github.tomakehurst:wiremock-jre8-standalone` 2.35.2 | unchanged | |

Pom dependency changes:

- Hop 1: the `maven-surefire-plugin.version` override (3.5.2) is removed. It only existed because Boot
  2.7 managed Surefire 2.22; Boot 3.5.16 manages Surefire 3.5.6, which is newer and reruns failing
  JUnit 5 tests (`-Dsurefire.rerunFailingTestsCount`) the same way. `spring-boot-properties-migrator`
  was added while working and removed before the commit. No dependency was added or removed.

## 2. Behavior changes

- **Trailing-slash matching (hop 1).** Spring Framework 6 disabled trailing-slash matching. `GET
  /api/payments/` is a contract call (`contracts/payments-service/01-list-payments-trailing-slash`), so
  the list handler maps it explicitly with `@GetMapping({"", "/"})` (with and without `?accountId=`).
  Every other URL with a trailing slash that matched on Boot 2.7 no longer does. Checked on the hop-1
  jar: `GET /api/payments/1/`, `POST /api/payments/1/hold/` and `POST /api/payments/1/release/`
  return 404; `POST /api/payments/` returns **405 Method Not Allowed**, because `/api/payments/` is
  now mapped for GET only (it created a payment on Boot 2.7). All of them now get Boot's default error
  body. No contract calls those URLs: the only path in `contracts/` that ends in `/` is
  `GET /api/payments/`.
- **Error body field order (hop 1, fixed).** The Boot 3 parent compiles with `-parameters`, so
  Jackson 2's parameter-names module treats the `ApiError` constructor as a creator and wrote
  `{status, message, error, timestamp}` instead of the golden `{status, error, message, timestamp,
  fieldErrors}`. `contract-check.sh` ignores field order; the skill's `jq` key-order check found it
  (6/13 endpoints matched before the fix). Fixed with `@JsonPropertyOrder` on `ApiError`, so the
  wire order is unchanged from `main`.
- **Timestamp precision (hop 1, fixed).** On JDK 15+ Linux `LocalDateTime.now()` has nanosecond
  precision, so `timestamp` and `createdAt` could gain up to 9 fraction digits on Java 21. JDK 11 and
  the golden files have at most 6. Both are now truncated to microseconds where they are set
  (`ApiError.timestamp`, `Payment#onCreate`), so the format is unchanged from `main`.
- **Outbound HTTP client (hop 1, fixed).** With no Apache, Jetty or Reactor client on the classpath,
  Boot 3.4+ builds `RestTemplate` on the JDK `HttpClient` instead of `HttpURLConnection`. Every account lookup
  then offered an HTTP/2 cleartext upgrade (`Connection: Upgrade, HTTP2-Settings`, `Upgrade: h2c`), sent
  `User-Agent: Java-http-client/21`, and the I/O errors in the log changed ("Request cancelled" for a read
  timeout, "null" for a refused connection). `ClientConfig` now selects the `HttpURLConnection` factory
  explicitly, so the request headers are the same as on `main` (User-Agent `Java/21.0.13.1` instead of
  `Java/11.0.33.1`). The log keeps "Read timed out"; a refused connection logs `Connection refused (connect
  failed)` (JDK 21 wording; JDK 11 said `Connection refused (Connection refused)`), and Spring Framework 6
  no longer appends `; nested exception is ...` to the message (the cause is still printed).
- **Unmapped paths (hop 1).** Spring Framework 6.1+ raises `NoResourceFoundException` for an unmapped
  path. `ApiExceptionHandler` has no catch-all handler, so the response is still Boot's default 404
  error, as before.

## 3. Configuration

- `application.yml` is unchanged. Starting the hop-1 jar with `spring-boot-properties-migrator` on the
  classpath reported no renamed or removed property.
- No default was pinned: the defaults `connect-timeout: 2s`, `read-timeout: 5s` (`@DefaultValue` in
  `AccountServiceProperties`) and `max-amount: 50000.00` (`PaymentLimitProperties`) bind as before.

## 4. Code and test changes that are not mechanical

- `AccountServiceProperties` and `PaymentLimitProperties`: the type-level `@ConstructorBinding` is
  removed (Boot 3 no longer allows it on a type). Each class has a single constructor, so Boot binds
  it by constructor automatically. `@DefaultValue` stays in
  `org.springframework.boot.context.properties.bind`.
- `ClientConfig`: `RestTemplateBuilder#setConnectTimeout`/`#setReadTimeout` (deprecated in Boot 3.4)
  become `connectTimeout`/`readTimeout` with the same `Duration` values, and
  `requestFactoryBuilder(ClientHttpRequestFactoryBuilder.simple())` keeps `HttpURLConnection` (see Behavior
  changes). The Basic auth, the root URI and the `requirePassword` guard against an unresolved `${...}`
  password are unchanged.
- `ApiError`: `@JsonPropertyOrder({"status", "error", "message", "timestamp", "fieldErrors"})` and
  `LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)`; `Payment#onCreate`: the same truncation for
  `createdAt`. Why: see Behavior changes (field order and timestamp precision stay as on `main`).
- `PaymentController#list`: `@GetMapping` becomes `@GetMapping({"", "/"})` (see Behavior changes).
- Tests: `PaymentControllerTest` uses `@MockitoBean`
  (`org.springframework.test.context.bean.override.mockito`) instead of `@MockBean`. Every stub,
  verification and assertion is unchanged. `PaymentAccountCheckTest` keeps WireMock 2.35.2 with
  every stub and verification, and gets one **added** test, `accountLookupUsesHttpUrlConnection`: the lookup
  must carry no `Upgrade`, `HTTP2-Settings` or `Accept-Encoding` header and a `Java/<version>` User-Agent
  (it fails without the factory selection).
- Import-only: `javax.persistence` and `javax.validation` to `jakarta.persistence` and
  `jakarta.validation` in `Payment`, `CreatePaymentRequest`, `HoldRequest` and `PaymentController`.

## 5. Security

payments-service has no Spring Security and no auth on its own API, before and after. Its only
credential is the Basic auth it sends to account-service, which still comes from
`ACCOUNT_SERVICE_PASSWORD` with no default. Actuator exposure is unchanged (`health` only).
No rule widened.

## 6. Known follow-ups

- JDK 21 prints "A Java agent has been loaded dynamically" for Mockito's inline mock maker during
  tests. It is a JVM warning in the test run only, not a Spring warning and not at service startup.

## 7. Evidence

Hop 1 (Boot 3.5.16, Java 21), run from the repo root:

| Command | Result |
| --- | --- |
| `make test SERVICE=payments-service` on `main` (baseline) | 19 tests, 0 failures, 0 skipped; line coverage 0.8728 (151/173) vs gate 0.85 |
| `./scripts/with-jdk.sh 21 payments-service/mvnw -f payments-service/pom.xml -Dmaven.compiler.showDeprecation=true clean test-compile` | BUILD SUCCESS, no deprecation warnings |
| `make lint SERVICE=payments-service` | exit 0 |
| `make test SERVICE=payments-service` | 20 tests (ActuatorEndpointsTest 2, ClientConfigTest 2, PaymentAccountCheckTest 6, PaymentControllerTest 10), 0 failures, 0 skipped; line coverage 0.8736 (152/174) vs gate 0.85 |
| `make contract SERVICE=payments-service` (account-service Boot 4.2.0 from the same checkout) | `13/13 contracts matched` |
| Recording stand-in for account-service on `main` and hop 1, `POST /api/payments` with the stand-in up, stopped, and delaying 9 s | headers: `Authorization`, `Accept`, `User-Agent: Java/<jdk>`, `Host`, `Connection: keep-alive` on both; 201 / 503 / 503 after 5.0 s on both; log "Read timed out" on both |
| `git diff --stat main -- contracts/` | empty |
| Startup with the properties migrator, `grep -inE "deprecat\|WARN\|migrat"` | no lines |
| Key-order check (`jq -c '[.body \| paths]'` golden vs `jq -c '[paths]'` live, every contract request in order against a running account-service and payments-service) | 13/13 match (6/13 before the `ApiError` fix) |
| Fraction digits of every live `timestamp`/`createdAt` in those responses | at most 6 (45 values) |
