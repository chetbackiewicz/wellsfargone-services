# loan-service migration notes: Spring Boot 3.5.16 / Java 17 to Spring Boot 4.2.0 / Java 21

Path: one hop (the service was already on Boot 3.5). Commits on `boot4/loan-service`:

1. `loan-service: Java 21 on Boot 3.5.16`: JDK-only bump, CI and docs get JDK 21.
2. `loan-service: Spring Boot 4.2.0`: the Boot 4.2 hop (this file). `@MockBean` to `@MockitoBean` was
   applied and verified on Boot 3.5.16 + Java 21 first (13 tests green, no deprecation warning), then
   committed with the hop.

## 1. Versions

| Component | Before | After |
| --- | --- | --- |
| Spring Boot | 3.5.16 | 4.2.0 |
| Java | 17 | 21 |
| Spring Framework | 6.2.19 | 7.1.0 |
| Spring Data JPA | 3.5.13 | 4.2.0 |
| Hibernate ORM | 6.6.53.Final | 7.4.15.Final |
| Hibernate Validator | 8.0.3.Final | 9.1.6.Final |
| Jackson | 2.21.4 (`com.fasterxml.jackson`) | 3.1.8 (`tools.jackson`); `jackson-annotations` 2.21 stays `com.fasterxml.jackson.annotation` |
| Tomcat | 10.1.55 | 11.0.27 |
| JUnit Jupiter / Mockito | 5.12.2 / 5.17.0 | 6.1.3 / 5.24.0 |
| Spring Security, springdoc | not used | not used |

pom dependencies:

- `spring-boot-starter-web` replaced by `spring-boot-starter-webmvc`.
- `spring-boot-starter-test` replaced by `spring-boot-starter-webmvc-test` (brings `spring-boot-starter-test`,
  MockMvc and `@WebMvcTest`). No other `-test` companion is needed: no test uses a JPA, validation or
  Actuator test slice.
- Unchanged: `spring-boot-starter-data-jpa`, `-validation`, `-actuator`, `h2` (2.3.232 to 2.5.252, from the BOM).
- Not present in the final pom: `spring-boot-starter-classic`, `spring-boot-starter-test-classic`,
  `spring-boot-properties-migrator` (used while working, removed), `spring-boot-jackson2`.
- Plugin versions unchanged (JaCoCo 0.8.12, Spotless 2.46.1 with google-java-format 1.24.0, Checkstyle
  10.21.4 all run on Java 21). No managed version is overridden.

## 2. Behavior changes

Requests to the mapped API endpoints keep their status, headers and body. Some HTTP-level responses differ
("Remaining differences" below). All 13 contracts match, every response keeps the golden field order, and a spot
check of 16 requests outside the contracts (unknown JSON property, trailing content after the body, money
as a number, `null` and fractional integers, a non-numeric id, malformed dates, trailing-slash URLs, an
unmapped path, a repeated query parameter, an unsupported method) gave the same status and body on
`main` (Boot 3.5.16, JDK 17) and on this branch. Ids are masked, and in `createdAt` and `timestamp` only the
digits are masked, so their format is compared too.

Spring Boot's own error body (`{timestamp, status, error, path}`, for example `GET /api/nope` (404) or
`DELETE /api/loans/1` (405)) keeps `"timestamp":"2026-12-10T05:41:46.755+00:00"`. Without the
`spring.jackson.date-format` setting in section 3, Jackson 3 writes this `java.util.Date` as
`"2026-12-10T05:41:52.529Z"`. No contract covers these responses, and the contract check would mask the
field anyway.

Actuator responses are also byte-for-byte the same as on `main`: `/actuator`, `/actuator/health`,
`/actuator/health/liveness`, `/actuator/health/readiness`, `/actuator/health/foo`, `/actuator/metrics`
and `/actuator/info`, each with `Accept: */*`, `application/json` and the Actuator v3 media type (body,
status and content type; the headers differ only on the Actuator 404s, see "Remaining differences"). Without `management.endpoints.jackson.isolated-json-mapper: false` (section 3),
Boot 4 reorders the health body from `{"status":"UP","groups":[...]}` to `{"groups":[...],"status":"UP"}`:
Actuator's own isolated JsonMapper is not reached by `spring.jackson.*` and keeps Jackson 3's alphabetical sort.

Remaining differences, found by diffing status, every response header (except `Date`, `Content-Length` and
connection headers) and the body (digits masked) of 33 requests on the `main` jar (JDK 17) and this branch, plus three `TRACE` requests compared the same way.
None of them is fixed. The pre-flight and `Vary` rows need a custom `CorsProcessor` (see "Known follow-ups"),
`Accept-Query` cannot be turned off, and `TRACE` is still rejected with the same status and `Allow` header:

| Request | `main` (Boot 3.5.16) | this branch (Boot 4.2.0) |
| --- | --- | --- |
| CORS pre-flight from another origin (`OPTIONS` with `Origin` and `Access-Control-Request-Method`) to any path: `/api/loans`, `/api/loans/1`, `/api/loans/1/repayments`, `/actuator/health`, `/api/nope`, `/` | 403, body `Invalid CORS request`, `Vary: Origin`, `Vary: Access-Control-Request-Method`, `Vary: Access-Control-Request-Headers` | 200, empty body, `Allow: GET, HEAD, PATCH, POST, PUT, DELETE, OPTIONS` (the servlet default), no `Vary` |
| Responses Spring Boot handles itself on a path with no API mapping: the 404s for `/api/nope`, `/`, `/api/loans/`, `/actuator/info`, `/actuator/metrics`, the same 404 with a cross-origin `Origin` header, plain `OPTIONS /api/nope`, a same-origin pre-flight | the three `Vary` headers | no `Vary` headers; status and body unchanged |
| Plain `OPTIONS /api/loans`, `/api/loans/1`, `/actuator/health` | `Allow`, empty `Accept-Patch` | the same plus an empty `Accept-Query` header |
| `TRACE /api/loans`, `/api/loans/1`, `/actuator/health` | 405, `Allow`, `Content-Length: 0`, empty body | 405, the same `Allow`, `Content-Type: application/json`, chunked, Spring Boot's error body `{"timestamp":"...+00:00","status":405,"error":"Method Not Allowed","path":"/api/loans"}` |

- No CORS access is granted. The branch sends no `Access-Control-Allow-*` header, so a browser still blocks
  the cross-origin call. Cross-origin simple requests to the API (GET, POST, a 400, a 405, each with an
  `Origin` header) have the same status, headers and body as on `main`, and so do all normal API and
  Actuator calls.
- Cause: Spring Framework 7.0 changed `DefaultCorsProcessor` (issue
  [spring-framework#31839](https://github.com/spring-projects/spring-framework/issues/31839), 7.0.0-M4). With
  no CORS configuration it now returns before it adds the `Vary` headers and before it rejects a pre-flight.
  In 6.2.19 it added the `Vary` headers first and rejected a pre-flight with 403 "Invalid CORS request".
  The pre-flight then reaches `FrameworkServlet`, which answers it like a plain `OPTIONS` request. Framework 7.1
  has no switch for the old behavior. `Accept-Query` comes from Spring Framework 7.1's HTTP `QUERY` support:
  `RequestMappingInfoHandlerMapping` adds it only to the answer to a plain `OPTIONS` request for a mapped path
  (not to `OPTIONS /api/nope`, a 404, and not to a pre-flight), and it cannot be turned off either.
- The order of methods in `Allow` also varies between starts on the branch. The set is the same, and the
  order has no meaning in HTTP.
- Framing: JSON responses from the controllers and the `/actuator` index now carry `Content-Length` where
  `main` sent `Transfer-Encoding: chunked` (for example `GET /api/loans/1`, 173 bytes, `GET /api/loans?accountId=1`,
  358 bytes, `GET /actuator`, 246 bytes). `/actuator/health` and Spring Boot's error bodies (`GET /api/nope`)
  are still chunked. The bodies are the same, and both framings are valid HTTP.

Changes an operator could notice:

- The service needs JDK 21 (`<java.version>21</java.version>`).
- Boot 4 serves liveness and readiness probes by default. The service already enabled them, so
  `/actuator/health` still lists the same two groups, in the same body (see above).
- Generated timestamps (`createdAt`, `timestamp`) already had nanosecond precision on JDK 17 on Linux;
  no change. Goldens with six fractional digits come from the recording machine, and the contract check
  masks these fields.
- Trailing-slash URLs such as `GET /api/loans/` already returned 404 on Boot 3.5 and still do. No
  explicit slash mapping was added (no loan-service contract uses one).

## 3. Configuration

`application.yml`:

| Property | Before | After | Why |
| --- | --- | --- | --- |
| `spring.jackson.serialization.write-dates-as-timestamps: false` | set | removed | Boot 4 binds `spring.jackson.serialization` to Jackson 3's `SerializationFeature`, which no longer has this constant. The old key fails startup (`No enum constant tools.jackson.databind.SerializationFeature.write-dates-as-timestamps`); the properties migrator does not report it. |
| `spring.jackson.datatype.datetime.write-dates-as-timestamps: false` | - | added | New home of the feature (`DateTimeFeature`). `false` is already Jackson 3's default; pinned so `Instant` stays `2023-09-12T14:30:00Z` and `LocalDate` stays `2024-05-01`. |
| `spring.jackson.mapper.sort-properties-alphabetically: false` | - | added | Jackson 3 sorts properties alphabetically by default. Without this, every `Loan` and `Repayment` body changed field order (caught by the `jq` key-order check, 0/13 matched). |
| `management.endpoints.jackson.isolated-json-mapper: false` | - | added | Boot 4's isolated Actuator mapper ignores `spring.jackson.*` and sorts alphabetically (a Jackson 3 default). With `false`, Actuator uses the application mapper, so `/actuator/health` stays `{"status":"UP","groups":[...]}`. All 21 probed Actuator responses are byte-identical to `main`. |
| `spring.jackson.date-format: "yyyy-MM-dd'T'HH:mm:ss.SSS'+00:00'"` and `spring.jackson.time-zone: UTC` | - | added | Keeps the `java.util.Date` timestamp in Spring Boot's own error body as Jackson 2 wrote it (`...+00:00`; Jackson 3 writes `...Z`). Boot parses the pattern with `SimpleDateFormat`, so the `xxx` offset pattern would fail startup. `Instant` and `LocalDate` fields are not affected (formats identical to `main`). |
| `spring.jackson.deserialization.fail-on-trailing-tokens: false` | - | added | Jackson 3 rejects content after the JSON body by default. On Boot 3.5 `POST /api/loans` with `{...} xyz` created a loan (201); without this it returned 400. Pinned to keep that behavior (see follow-ups). |

Other Jackson 3 defaults checked and left alone: enums use `name()` either way (`LoanStatus` does not
override `toString()`); `FAIL_ON_NULL_FOR_PRIMITIVES` does not apply (request fields are boxed types);
the time zone and `Date` format only affect `java.util.Date`, which appears only in Spring Boot's own error
body (pinned above).

## 4. Code and test changes that are not mechanical

- `json/MoneySerializer`: Jackson 3 API (`ValueSerializer`, `SerializationContext`, no `throws
  IOException` because Jackson 3 exceptions are unchecked). The logic is byte for byte the same:
  `setScale(2, HALF_EVEN).toPlainString()` written as a JSON string.
- `domain/Loan`, `domain/Repayment`: `@JsonSerialize` now imported from `tools.jackson.databind.annotation`.
  With Jackson 2 gone the old import no longer compiles, which is how it was found; money stays
  `"15000.00"`.
- `web/ApiError`: `@JsonPropertyOrder({"status", "message", "fieldErrors", "error", "timestamp"})`. The
  golden order came from Jackson 2 writing the parameters of the (then only) constructor first (Boot
  compiles with `-parameters`). It is now pinned instead of depending on creator detection. A second
  constructor takes the `error` text explicitly.
- `web/ApiExceptionHandler`: Spring Framework 7.1 deprecates `HttpStatus.UNPROCESSABLE_ENTITY`. The
  replacement `UNPROCESSABLE_CONTENT` has the reason phrase "Unprocessable Content", but the contract
  (`10-record-repayment-exceeds-balance`) says `"error": "Unprocessable Entity"`. The handler responds with
  `UNPROCESSABLE_CONTENT` (still 422) and sets the golden phrase explicitly.
- Tests: `@MockBean` became `@MockitoBean` (`org.springframework.test.context.bean.override.mockito`),
  same stubs and verifications. `@WebMvcTest` and `@AutoConfigureMockMvc` moved to
  `org.springframework.boot.webmvc.test.autoconfigure` (import-only). `ActuatorEndpointsTest` already had
  `@AutoConfigureMockMvc`.
- New test `LoanControllerTest#repaymentOverBalanceIs422WithContractReasonPhraseAndFieldOrder` covers the
  422 reason phrase and the error-body field order. New test
  `ActuatorEndpointsTest#healthBodiesKeepTheirFieldOrder` asserts the exact health, liveness and readiness
  bodies; it fails with `isolated-json-mapper` set to `true` (`but was:<{"groups":["liveness","readiness"],"status":"UP"}>`).
  New test class `BootErrorBodyTest` (real port, because MockMvc does not run the servlet error dispatch)
  checks the exact Spring Boot error body for a 404 and a 405, including the `+00:00` timestamp; both tests
  fail without the `date-format` setting (`"timestamp":"...Z"`). No existing test or assertion changed.

## 5. Security

loan-service has no Spring Security, before or after: every endpoint is unauthenticated, and only
`/actuator/health` (with liveness and readiness) is exposed over HTTP (`management.endpoints.web.exposure.include:
health`, unchanged). No rule widened.

## 6. Known follow-ups

- `fail-on-trailing-tokens: false` keeps accepting bodies with trailing garbage, as Boot 3.5 did. Turning
  it on (Jackson 3's default) is a behavior change: request bodies such as `{...} xyz` would get 400
  "Malformed request". Decide that separately.
- CORS pre-flight and `Vary` (section 2): decide whether to keep Boot 4's behavior (pre-flight 200 with no
  CORS headers, no `Vary` on Boot-handled responses) or restore Boot 3.5's. No supported setting restores it.
  A global CORS mapping with no allowed origins (`addCorsMappings`) brings back the 403 for API
  pre-flights, but it also rejects every cross-origin API request with 403. It adds `Vary` to every API
  response and does not reach Actuator. A `CorsProcessor` subclass that repeats the 6.2 handling when there
  is no configuration, set on every `AbstractHandlerMapping`, restored every pre-flight and `Vary` difference;
  only the `Accept-Query` header on plain `OPTIONS` to mapped paths (Framework 7.1) remained. That is custom framework code. Neither is applied.
- No RestTemplate in this service, so the skill's RestTemplate deprecation exception does not apply. The
  compile log on 4.2.0 has no deprecation warnings.

## 7. Evidence

Run on Ubuntu 24.04, OpenJDK 21.0.13.1, Maven 3.9.16 via `loan-service/mvnw`, from the repo root.

| Check | Command | Result |
| --- | --- | --- |
| Baseline on `main` | `make test SERVICE=loan-service`, `make contract SERVICE=loan-service` (JDK 17) | 13 tests, coverage 0.9412 (144/153), 13/13 contracts |
| Java 21 commit | same, on JDK 21, Boot 3.5.16 | 13 tests, gate met, 13/13 contracts |
| Build and tests | `./scripts/with-jdk.sh 21 loan-service/mvnw -B -f loan-service/pom.xml verify` | BUILD SUCCESS, 17 tests (Actuator 3, BootErrorBody 2, LoanService 4, LoanController 8), 0 failures, errors or skips |
| Coverage | JaCoCo gate `jacoco.line.minimum` 0.90 (unchanged) | 0.9490 (149/157), "All coverage checks have been met" |
| Deprecations | `-Dmaven.compiler.showDeprecation=true clean compile` | no deprecation warnings |
| Lint | `make lint SERVICE=loan-service` | exit 0 |
| Contracts | `scripts/contract-check.sh loan-service` | `13/13 contracts matched`, exit 0 |
| Golden files | `git diff --stat main -- contracts/` | empty |
| Field order | `jq -c '[.body \| paths]'` (golden) vs `jq -c '[paths]'` (live), one request per contract | 13/13 match |
| Startup | the Definition of done startup check on port 18099 | health UP, `grep -inE "deprecat\|WARN"` finds nothing (exit 1) |
| Actuator bodies | `main` jar (JDK 17) and branch jar (JDK 21) side by side: 7 Actuator paths × 3 `Accept` headers, raw body, status and content type | 21/21 identical (`diff` empty), health `{"status":"UP","groups":["liveness","readiness"]}` |
| Outside the contracts | 16 edge requests on the `main` jar and the branch jar, ids masked, timestamp digits masked | identical, including timestamp formats |
| Headers | 33 requests (7 pre-flights, 8 cross-origin simple requests, 2 same-origin, 4 plain `OPTIONS`, 5 Boot 404s, 7 normal calls): status, all headers, body with digits masked, `main` jar vs branch jar | 15/33 identical; the 18 differences are the ones listed in section 2 |
| `TRACE` and framing | 3 `TRACE` requests (same comparison) and the `Content-Length` / `Transfer-Encoding` headers of 5 GET requests, `main` jar vs branch jar | as listed in section 2 ("Remaining differences" and "Framing") |
| Leftovers | `rg "com\.fasterxml\.jackson\.(databind\|core)\|MockBean\|classic\|properties-migrator\|use-jackson2\|spring-boot-jackson2" loan-service` and `mvnw dependency:tree` | no source match; only `tools.jackson` and `jackson-annotations` on the classpath |
