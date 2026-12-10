# payments-service migration notes

Spring Boot 2.7.18 on Java 11 to Spring Boot 4.2.0 on Java 21, in two hops:

1. Boot 2.7.18 to 3.5.16, with Java 11 to 21 in the same hop.
2. Boot 3.5.16 to 4.2.0.

Each hop is its own commit and ended with `make lint`, `make test` and `make contract` passing for
payments-service. The repo-level log in [`../MIGRATION_NOTES.md`](../MIGRATION_NOTES.md) points here.
The branch builds on the loan-service and account-service migrations; the payments contract check runs
against the upgraded account-service (Boot 4.2.0) from the same checkout.

## 1. Versions

| | `main` | Hop 1 | Hop 2 (final) |
| --- | --- | --- | --- |
| Spring Boot | 2.7.18 | 3.5.16 | 4.2.0 |
| Java (`<java.version>`) | 11 | 21 | 21 |
| Spring Framework | 5.3.31 | 6.2.19 | 7.1.0 |
| Spring Security | not used | not used | not used |
| Hibernate ORM | 5.6.15.Final | 6.6.53.Final | 7.4.15.Final |
| Hibernate Validator | 6.2.5.Final | 8.0.3.Final | 9.1.6.Final |
| Jackson | 2.13.5 | 2.21.4 | 3.1.8 (`tools.jackson`; annotations stay `com.fasterxml.jackson.annotation`) |
| Tomcat | 9.0.83 | 10.1.55 | 11.0.27 |
| H2 | 2.1.214 | 2.3.232 | 2.5.252 |
| JUnit / Mockito (test) | 5.8.2 / 4.5.1 | 5.12.2 / 5.17.0 | 6.1.3 / 5.24.0 |
| WireMock (test) | `com.github.tomakehurst:wiremock-jre8-standalone` 2.35.2 | unchanged | unchanged |
| springdoc | not used | not used | not used |

Pom dependency changes:

- Hop 1: the `maven-surefire-plugin.version` override (3.5.2) is removed. It only existed because Boot
  2.7 managed Surefire 2.22; Boot 3.5.16 and 4.2.0 manage a newer Surefire (3.5.6 on 3.5.16), which reruns
  failing JUnit 5 tests (`-Dsurefire.rerunFailingTestsCount`) the same way.
- Hop 2: `spring-boot-starter-web` replaced by `spring-boot-starter-webmvc`; `spring-boot-starter-restclient`
  added (Boot 4 moved `RestTemplateBuilder` into it); `spring-boot-starter-test` replaced by
  `spring-boot-starter-webmvc-test` (MockMvc, `@WebMvcTest`, `@AutoConfigureMockMvc`, and through it JUnit,
  Mockito, AssertJ). No `-test` companion for data-jpa, validation or actuator: no test uses their test support.
- WireMock stays on `wiremock-jre8-standalone` 2.35.2. It is a shaded jar (its own Jetty 9 and Jackson 2 are
  relocated), so it does not clash with Boot 4's Jetty-free Tomcat 11 stack or Jackson 3: all 6
  `PaymentAccountCheckTest` tests pass (the 5 from `main` unchanged, plus `accountLookupUsesHttpUrlConnection`
  from hop 1) and `mvnw dependency:tree` shows no unshaded
  `com.fasterxml.jackson.core:jackson-databind`.
- `spring-boot-properties-migrator` was added while working on each hop and removed before each commit.
  No `spring-boot-starter-classic`, `spring-boot-jackson2` or `use-jackson2-defaults`.

## 2. Behavior changes

Checked against `main` by replaying the contracts, a recording stand-in for account-service, and about
130 requests the contracts do not cover (see Evidence). Every difference found is listed below: the
trailing-slash URLs, `TRACE`, CORS pre-flight, and a set of header-level changes in the table under "Other
HTTP-level differences". The outbound call to account-service and the log text are back to `main`'s
behavior except where noted.

- **Trailing-slash matching (hop 1).** Spring Framework 6 disabled trailing-slash matching. `GET
  /api/payments/` is a contract call (`contracts/payments-service/01-list-payments-trailing-slash`), so
  the list handler maps it explicitly with `@GetMapping({"", "/"})` (with and without `?accountId=`).
  Every other URL with a trailing slash that matched on Boot 2.7 no longer does:

  | Request | `main` (Boot 2.7) | Branch |
  | --- | --- | --- |
  | `GET /api/payments/1/` | 200 payment | 404 (Boot default error body) |
  | `POST /api/payments/` | 201 created | **405 Method Not Allowed**: `/api/payments/` is now mapped for GET only |
  | `POST /api/payments/{id}/hold/` | handled (200/409) | 404 |
  | `POST /api/payments/{id}/release/` | handled (200/409) | 404 |

  No contract calls those URLs: the only path in `contracts/` that ends in `/` is `GET /api/payments/`.
- **Outbound HTTP client (hop 1, fixed).** With no Apache, Jetty or Reactor client on the classpath,
  Boot 3.4+ builds `RestTemplate` on the JDK `java.net.http.HttpClient` instead of `HttpURLConnection`. Before
  the fix every account lookup offered an HTTP/2 cleartext upgrade (`Connection: Upgrade, HTTP2-Settings`,
  `HTTP2-Settings: ...`, `Upgrade: h2c`) with `User-Agent: Java-http-client/21.0.13.1`, and on Boot 4.2 also
  `Accept-Encoding: gzip` and `deflate`. The I/O errors in the log changed too: a read timeout logged
  "Request cancelled", a refused connection "null", a connect timeout "HTTP connect timed out".
  `ClientConfig` now selects the `HttpURLConnection` factory explicitly
  (`requestFactoryBuilder(ClientHttpRequestFactoryBuilder.simple())`), so, checked with a recording stand-in:

  | | `main` (Boot 2.7, JDK 11) | Branch (hop 1 and hop 2) |
  | --- | --- | --- |
  | Request headers, in order | `Authorization: Basic ...`, `Accept: application/json, application/*+json`, `User-Agent: Java/11.0.33.1`, `Host`, `Connection: keep-alive` | same headers and order; `User-Agent: Java/21.0.13.1` |
  | account-service down | `I/O error on GET request for "...": Connection refused (Connection refused); nested exception is java.net.ConnectException: Connection refused (Connection refused)` | `I/O error on GET request for "...": Connection refused (connect failed)`, `Caused by: java.net.ConnectException: Connection refused (connect failed)` |
  | read timeout (5 s) | `...: Read timed out; nested exception is java.net.SocketTimeoutException: Read timed out` | `...: Read timed out`, `Caused by: java.net.SocketTimeoutException: Read timed out` |
  | connect timeout (2 s) | `...: connect timed out; nested exception is java.net.SocketTimeoutException: connect timed out` | `...: Connect timed out`, `Caused by: java.net.SocketTimeoutException: Connect timed out` |

  The remaining differences are the JDK 21 wording of the socket errors and Spring Framework 6, which no
  longer appends `; nested exception is ...` to the message (the `Caused by:` line still names the cause).
  The `account-service lookup failed for account <id>` line that `runbooks/payments-account-lookup-503.md`
  refers to is unchanged. Timeouts (2 s connect, 5 s read), Basic auth, the 404 → `AccountNotFoundException`
  and other failures → 503 mapping are unchanged. Test: `PaymentAccountCheckTest.accountLookupUsesHttpUrlConnection`.
- **Log format (hop 1).** Boot 3 changed the default console pattern: ISO-8601 timestamps
  (`2026-12-10T06:13:48.102Z`) and the application name in brackets (`[payments-service]`) before the
  thread. Spring Framework 7 also rewords some request-time WARN lines from
  `DefaultHandlerExceptionResolver`: `Content type 'text/plain;charset=UTF-8' not supported` → `Content-Type
  'text/plain;charset=UTF-8' is not supported`, `Could not find acceptable representation` → `No acceptable
  representation`, `Request method 'PUT' not supported` → `Request method 'PUT' is not supported`. Startup
  logs no WARN or deprecation line (Evidence).
- **Other HTTP-level differences.** Status codes and bodies are the same; only headers differ. None grants
  access or changes what a client can call.

  | Request | `main` (Boot 2.7) | Branch | Hop |
  | --- | --- | --- | --- |
  | `PUT` / `DELETE /api/payments` (405) | `Allow: GET, POST` or `POST, GET` | same two methods; the order is not stable between runs on either side (we and the validator saw opposite orders) | 1 |
  | plain `OPTIONS /api/payments` | `Allow: GET,HEAD,POST,OPTIONS` (or `POST` first) | same four methods, order not stable | 1 |
  | `OPTIONS /api/payments/` | `Allow: GET,HEAD,POST,OPTIONS` | `Allow: GET,HEAD,OPTIONS` (the trailing-slash path is mapped for GET only) | 1 |
  | any `OPTIONS` | `Accept-Patch:` (empty) | `Accept-Patch:` plus an empty `Accept-Query:` | 2 |
  | 406 (`Accept: application/yaml`, `application/xml`, `text/html`) | no `Accept` header | `Accept: application/json, application/*+json` (on `/actuator/health`: the actuator media types) | 1 |
  | 200 JSON from controller methods (get, list, hold, release) | `Transfer-Encoding: chunked` | `Content-Length: <n>` (201, error bodies and Boot error bodies stay chunked) | 2 |
  | Boot's 404s (unmapped paths, `/`, `/favicon.ico`, `/actuator/info`, trailing-slash 404s) | three `Vary` headers (`Origin`, `Access-Control-Request-Method`, `Access-Control-Request-Headers`) | no `Vary` header (same Spring Framework 7 change as the pre-flight) | 2 |

  `createdAt` and `timestamp` drop trailing zeros on both sides (Jackson writes `...51.34267`), so a
  single response can show 5 instead of 6 fraction digits; that is not a change. Neither is the order of
  the three `GET /actuator` `_links` (`self`, `health`, `health-path`): it varies between restarts on `main`
  as well, so compare them as a set.
- **Error body field order (hop 1, fixed).** The Boot 3 parent compiles with `-parameters`, so
  Jackson 2's parameter-names module treats the `ApiError` constructor as a creator and wrote
  `{status, message, error, timestamp}` instead of the golden `{status, error, message, timestamp,
  fieldErrors}`. `contract-check.sh` ignores field order; the skill's `jq` key-order check found it
  (6/13 endpoints matched before the fix). Fixed with `@JsonPropertyOrder` on `ApiError`, so the wire order
  is unchanged from `main`.
- **Timestamp precision (hop 1, fixed).** On JDK 15+ Linux `LocalDateTime.now()` has nanosecond
  precision, so `timestamp` and `createdAt` could gain up to 9 fraction digits on Java 21. JDK 11 and the
  golden files have at most 6. Both are truncated to microseconds where they are set (`ApiError.timestamp`,
  `Payment#onCreate`), so the format is unchanged from `main`.
- **Jackson 3 defaults (hop 2, pinned, no change on the wire).** Without settings, Boot 4.2 changed: the
  field order of every response (alphabetical; key-order check 0/13 in a trial build), the `/actuator/health`
  body (`{"groups":...,"status":...}`), the `timestamp` format of Boot's default error body (unmapped path,
  unsupported method: `...Z` instead of `...+00:00`), and requests with content after the JSON body
  (400 instead of accepted). All four are pinned to the old behavior (see Configuration).
- **422 reason phrase (hop 2, kept).** Spring Framework 7.1 deprecates `HttpStatus.UNPROCESSABLE_ENTITY`;
  its replacement `UNPROCESSABLE_CONTENT` has the phrase "Unprocessable Content". The error body keeps
  `"error": "Unprocessable Entity"` (contracts 06 and 09).
- **`TRACE` (hop 1 and hop 2).** Still 405 with the same `Allow` header. On `main` the body was
  `message/http` and echoed the request line and request headers back; hop 1 sends no body, hop 2 sends
  Boot's default JSON error body (`{"timestamp",...,"status":405,"error":"Method Not Allowed","path"}`).
  Request headers are no longer reflected.
- **CORS pre-flight (hop 2).** payments-service has no CORS configuration. An `OPTIONS` request with
  `Origin` and `Access-Control-Request-Method` got **403 "Invalid CORS request"** on `main` and hop 1; on
  Boot 4.2 / Spring Framework 7 it gets **200** with the servlet default `Allow: GET, HEAD, PATCH, POST, PUT,
  DELETE, OPTIONS` and an empty body ([spring-framework#31839](https://github.com/spring-projects/spring-framework/issues/31839)).
  The response still has no `Access-Control-Allow-*` header (and a cross-origin `GET` or `POST` still gets
  none), so a browser still refuses every cross-origin call: no origin is allowed before or after. Same for
  `/actuator/health` and an unmapped path. There is no setting for the old 403; only a custom `CorsProcessor`
  would bring it back, so the change is kept and recorded here.
- **Media types (unchanged).** No YAML, XML, CBOR or Smile converter on the runtime classpath (no
  `jackson-dataformat-*`; `jaxb-runtime` comes with Hibernate on `main` too, and no type is
  `@XmlRootElement`). `Accept: application/yaml`, `application/x-yaml`, `application/xml`, `text/xml`,
  `application/cbor` or `application/x-jackson-smile` still get 406, and `Content-Type: application/yaml`,
  `application/xml` or `text/plain` on `POST /api/payments` still get 415, same as `main`. A 404 lookup
  with `Accept: application/yaml` or `application/xml` answers 500 on `main` and on the branch alike.
- **Unmapped paths.** Spring Framework 6.1+ raises `NoResourceFoundException` for an unmapped path.
  `ApiExceptionHandler` has no catch-all handler, so the response is still Boot's default 404 error body,
  same fields and format as on `main`.

## 3. Configuration

`application.yml` changes, all in hop 2, each pinning the `main` behavior:

| Property | Value | Why |
| --- | --- | --- |
| `spring.jackson.mapper.sort-properties-alphabetically` | `false` | Jackson 3 sorts properties alphabetically; responses keep declaration order (= golden order) |
| `spring.jackson.date-format` | `yyyy-MM-dd'T'HH:mm:ss.SSS'+00:00'` | Boot's default error body has a `java.util.Date` timestamp; Jackson 3 writes it as `...Z`, Jackson 2 wrote `...+00:00` |
| `spring.jackson.time-zone` | `UTC` | Jackson's default zone, set explicitly because the `+00:00` above is a literal and is only correct in UTC |
| `spring.jackson.deserialization.fail-on-trailing-tokens` | `false` | Jackson 3 rejects content after the JSON body (400); Boot 2.7 and 3.5 accepted it (201) |
| `management.endpoints.jackson.isolated-json-mapper` | `false` | Actuator's own isolated mapper keeps alphabetical sorting and reorders the health body; use the application mapper |

- `spring.jackson.date-format` applies to `java.util.Date` only. `createdAt` and `ApiError.timestamp` are
  `LocalDateTime` and stay ISO-8601 without offset (checked by the contract and key-order runs).
- No property was renamed or removed: starting each hop's jar with `spring-boot-properties-migrator`
  reported nothing.
- Unchanged defaults: `connect-timeout: 2s`, `read-timeout: 5s` (`@DefaultValue` in
  `AccountServiceProperties`) and `max-amount: 50000.00` (`PaymentLimitProperties`) bind as before.
  `ACCOUNT_SERVICE_PASSWORD` still has no default.

## 4. Code and test changes that are not mechanical

- `AccountServiceProperties` and `PaymentLimitProperties` (hop 1): the type-level `@ConstructorBinding` is
  removed (Boot 3 no longer allows it on a type). Each class has a single constructor, so Boot binds it by
  constructor automatically. `@DefaultValue` stays in `org.springframework.boot.context.properties.bind`.
- `ClientConfig` (hop 1): `RestTemplateBuilder#setConnectTimeout`/`#setReadTimeout` (deprecated in Boot 3.4)
  become `connectTimeout`/`readTimeout` with the same `Duration` values, and
  `requestFactoryBuilder(ClientHttpRequestFactoryBuilder.simple())` keeps `HttpURLConnection` (see "Outbound
  HTTP client"; the builder still applies both timeouts to that factory). Hop 2: the builder is imported from
  `org.springframework.boot.restclient`; `ClientHttpRequestFactoryBuilder` stays in
  `org.springframework.boot.http.client`. The Basic auth, the root URI and the `requirePassword` guard against an
  unresolved `${...}` password are unchanged; `AccountClient` and its 404/503 mapping are unchanged.
- `PaymentController#list` (hop 1): `@GetMapping` becomes `@GetMapping({"", "/"})` (see Behavior changes).
- `ApiError` (hop 1): `@JsonPropertyOrder({"status", "error", "message", "timestamp", "fieldErrors"})` and
  `LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)`. `Payment#onCreate` (hop 1): the same truncation for
  `createdAt`. Why: see Behavior changes.
- `ApiError` / `ApiExceptionHandler` (hop 2): `ApiError` gets a second constructor that takes the `error`
  text; the 422 handler responds with `HttpStatus.UNPROCESSABLE_CONTENT` and passes "Unprocessable Entity".
  Why: the deprecated constant is not allowed, and the new constant's phrase would change the body.
- Tests:
  - `PaymentControllerTest` (hop 1): `@MockBean` becomes `@MockitoBean`
    (`org.springframework.test.context.bean.override.mockito`). Every stub, verification and assertion is unchanged.
  - Hop 2: `@WebMvcTest` and `@AutoConfigureMockMvc` are imported from
    `org.springframework.boot.webmvc.test.autoconfigure`. In `PaymentAccountCheckTest`,
    `status().isUnprocessableEntity()` becomes `status().isUnprocessableContent()` (both assert 422; the old
    name is deprecated in Spring Framework 7.1).
  - `ActuatorEndpointsTest.healthBodyKeepsFieldOrder` (hop 2, **added**): pins the exact `/actuator/health` body
    `{"status":"UP","groups":["liveness","readiness"]}` so the Actuator mapper setting cannot regress unnoticed.
  - `PaymentAccountCheckTest.accountLookupUsesHttpUrlConnection` (hop 1, **added**): the account lookup must carry
    no `Upgrade`, `HTTP2-Settings` or `Accept-Encoding` header and a `Java/<version>` User-Agent. It fails on both
    hops when the factory selection is removed (WireMock reports the `Upgrade: h2c` request).
  - `PaymentAccountCheckTest` keeps WireMock 2.35.2 with every stub and verification. No test was removed,
    disabled or loosened.
- Import-only (hop 1): `javax.persistence` and `javax.validation` to `jakarta.persistence` and
  `jakarta.validation` in `Payment`, `CreatePaymentRequest`, `HoldRequest` and `PaymentController`.

## 5. Security

payments-service has no Spring Security and no auth on its own API, before and after:

| | Before (`main`) | After |
| --- | --- | --- |
| API (`/api/payments/**`) | no auth | no auth |
| Actuator over HTTP | `health` only (plus liveness/readiness probes) | `health` only (plus probes); `/actuator/env`, `/actuator/metrics` still 404 |
| CORS | no configuration; pre-flight 403, no `Access-Control-Allow-*` header | no configuration; pre-flight 200 (hop 2), still no `Access-Control-Allow-*` header, so no origin is allowed |
| `TRACE` | 405, body echoes the request headers | 405, no echo (Boot JSON error body) |
| Outbound call to account-service | HTTP Basic, user `wf-service`, password from `ACCOUNT_SERVICE_PASSWORD` (no default, `${...}` rejected), HTTP/1.1 over `HttpURLConnection` | unchanged (no h2c upgrade offer, no compression request) |

No rule widened.

## 6. Known follow-ups

- **RestTemplate deprecation (accepted exception).** On Boot 4.2 / Spring Framework 7.1, `RestTemplate` and
  Boot's `RestTemplateBuilder` are deprecated for removal. Compiling with
  `-Dmaven.compiler.showDeprecation=true` prints five warnings, none suppressed:
  - `AccountClient.java:[17,19]` and `[19,26]`: `org.springframework.web.client.RestTemplate ... has been deprecated and marked for removal`
  - `ClientConfig.java:[13,12]`: `RestTemplate ... deprecated and marked for removal`
  - `ClientConfig.java:[14,13]`: `org.springframework.boot.restclient.RestTemplateBuilder ... deprecated and marked for removal`
  - `ClientConfig.java:[19,17]`: `rootUri(java.lang.String) in org.springframework.boot.restclient.RestTemplateBuilder ... deprecated and marked for removal`

  `requestFactoryBuilder(...)` and `ClientHttpRequestFactoryBuilder.simple()` are not deprecated (no sixth warning).

  Follow-up: move `AccountClient` to `RestClient` (keeping Basic auth, both timeouts, the password guard and
  the 404/503 mapping and the `HttpURLConnection` factory, `ClientHttpRequestFactoryBuilder.simple()`, so the
  request headers stay the same), then drop `spring-boot-starter-restclient`'s `RestTemplateBuilder` use. Not part of
  this migration. These are compile-time only; startup logs no deprecation.
- **Trailing-slash URLs** other than `GET /api/payments/` now return 404 or 405 (see Behavior changes). If a
  client still uses one, add an explicit mapping for that call with a contract.
- `fail-on-trailing-tokens: false` keeps accepting trailing content after a JSON body, as Boot 2.7 did. A
  stricter parser would be a deliberate API change.
- JDK 21 prints "A Java agent has been loaded dynamically" for Mockito's inline mock maker during tests. JVM
  warning in the test run only, not a Spring warning and not at service startup.

## 7. Evidence

All from the repo root with JDK 11/17/21 exported (`. ~/.jdk-env.sh`). GitHub Actions cannot check out this
SHA-256 repository, so these local runs are the evidence.

Baseline (`main`): `make test SERVICE=payments-service` 19 tests, 0 failures, 0 skipped, line coverage 0.8728
(151/173) vs gate 0.85; `make contract SERVICE=payments-service` 13/13 matched.

Hop 1 (Boot 3.5.16, Java 21), re-gated on the final account-service branch (account-service 4.2.0 in the same
checkout):

| Command | Result |
| --- | --- |
| `./scripts/with-jdk.sh 21 payments-service/mvnw -f payments-service/pom.xml -Dmaven.compiler.showDeprecation=true clean test-compile` | BUILD SUCCESS, no deprecation warnings |
| `make lint SERVICE=payments-service` | exit 0 |
| `make test SERVICE=payments-service` | 20 tests (ActuatorEndpointsTest 2, ClientConfigTest 2, PaymentAccountCheckTest 6, PaymentControllerTest 10), 0 failures, 0 skipped; line coverage 0.8736 (152/174) vs 0.85 |
| `make contract SERVICE=payments-service` (account-service Boot 4.2.0 on JDK 21) | `13/13 contracts matched` |
| Key-order check (every contract request in order against running account-service and payments-service; `jq -c '[.body \| paths]'` golden vs `jq -c '[paths]'` live) | 13/13 match (6/13 before the `ApiError` fix); max 6 fraction digits in 45 live `timestamp`/`createdAt` values |
| Startup with the properties migrator, `grep -inE "deprecat\|WARN\|migrat"` | no lines |
| Recording stand-in for account-service (prints request headers; up, stopped, 9 s delay) and an unroutable base URL, `POST /api/payments` | headers equal to `main` apart from the JDK version in `User-Agent`; 201 / 503 / 503 after 5.0 s / 503 after 2.1 s, as on `main`; log lines as in "Outbound HTTP client" |

Hop 2 (Boot 4.2.0, Java 21):

| Command | Result |
| --- | --- |
| `./scripts/with-jdk.sh 21 payments-service/mvnw -f payments-service/pom.xml -Dmaven.compiler.showDeprecation=true clean test-compile` | BUILD SUCCESS; only the five RestTemplate warnings listed under Known follow-ups |
| `make lint SERVICE=payments-service` | exit 0 |
| `./scripts/with-jdk.sh 21 payments-service/mvnw -B -f payments-service/pom.xml verify` | BUILD SUCCESS; 21 tests (ActuatorEndpointsTest 3, ClientConfigTest 2, PaymentAccountCheckTest 6, PaymentControllerTest 10), 0 failures, 0 skipped; line coverage 0.8764 (156/178) vs gate 0.85 (unchanged) |
| Same `PaymentAccountCheckTest` run with the factory selection removed from `ClientConfig` (not committed) | `accountLookupUsesHttpUrlConnection` fails, the other 5 pass |
| Recording stand-in and unroutable base URL, as for hop 1 | request headers equal to `main` (only the JDK version in `User-Agent` differs, no `Accept-Encoding`); 201 / 503 / 503 after 5.0 s / 503 after 2.1 s; log lines as in "Outbound HTTP client" |
| `make contract SERVICE=payments-service` | `13/13 contracts matched` |
| `git diff --stat main -- contracts/` | empty |
| Key-order check | 13/13 match; max 6 fraction digits in 45 values |
| Startup (account-service on 8081 first, then the jar on 18099, 30 s), `grep -inE "deprecat\|WARN" /tmp/payments-service-startup.log` | exit 1, no lines; `/actuator/health` → `{"status":"UP","groups":["liveness","readiness"]}`; `POST /api/payments` → 201 |
| Off-contract requests on `main` and on the branch, diffed (unknown property, trailing content, wrong types, `null` field, malformed and empty body, 3-decimal amount, bad path and query types, unmapped path, unsupported methods, `//` path, trailing-slash URLs, `/actuator/health`, liveness, readiness, `/actuator/env`; timestamps compared by shape) | identical except the four trailing-slash URLs in Behavior changes; `/actuator/health`, liveness and readiness byte-identical (bodies and headers) |
| Media-type, `TRACE`, `OPTIONS` and CORS pre-flight requests on `main`, hop 1 and hop 2, diffed (32 requests: `Accept` yaml/x-yaml/xml/text-xml/cbor/smile/`*/*`/problem+json on get, list, 404 and actuator; `Content-Type` yaml/x-yaml/xml/text on POST; `TRACE` on API and actuator; `OPTIONS` with and without `Origin`; cross-origin `GET`; `HEAD`) | media types identical (406/415); differences only in `TRACE` body, pre-flight status and `Allow` order, as in Behavior changes |
| Full-header comparison, 33 requests on `main` and the branch (every endpoint once, 404, 400, 405 on `PUT`/`DELETE`, `OPTIONS` on four paths, 406 and 415, Boot 404s, `/actuator`, `/actuator/health`, `TRACE`, pre-flight to an API path, Actuator and an unmapped path, cross-origin `GET` and `POST`); all headers except `Date`, `Keep-Alive`, `Connection`, digits masked | same statuses and bodies except `TRACE` and the pre-flights; header differences exactly the rows of "Other HTTP-level differences" |
| `rg -n "javax\.\|com\.fasterxml\.jackson\.databind" payments-service/src`; `dependency:tree` grep for `com.fasterxml.jackson.core:jackson-(databind\|core)`, `spring-boot-jackson2`, `javax.` | no matches |
| `grep -nE "classic\|properties-migrator\|jackson2\|use-jackson2-defaults"` in the pom and `application.yml` | no matches |
