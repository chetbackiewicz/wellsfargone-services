# account-service migration notes

Spring Boot 2.7.18 on Java 11 → Boot 3.5.16 on Java 21 (hop 1) → Boot 4.2.0 on Java 21 (hop 2), following
`.factory/skills/spring-boot-4-migration/SKILL.md`. The contracts in `contracts/account-service/` are unchanged
and still match 12/12 after each hop.

## 1. Versions

| Component | Before (main) | Hop 1 | Hop 2 |
| --- | --- | --- | --- |
| Spring Boot | 2.7.18 | 3.5.16 | 4.2.0 |
| Java (`<java.version>`) | 11 | 21 | 21 |
| Spring Framework | 5.3.31 | 6.2.19 | 7.1.0 |
| Spring Security | 5.7.11 | 6.5.11 | 7.2.0 |
| Hibernate ORM | 5.6.15.Final | 6.6.53.Final | 7.4.15.Final |
| Hibernate Validator | 6.2.5.Final | 8.0.3.Final | 9.1.6.Final |
| Jackson | 2.13.5 | 2.21.4 | 3.1.8 (`tools.jackson`; `jackson-annotations` 2.21) |
| Tomcat | 9.0.83 | 10.1.55 | 11.0.27 |
| H2 | 2.1.214 | 2.3.232 | 2.5.252 |
| Micrometer | 1.9.17 | 1.15.12 | 1.18.0 |
| API docs | springfox 3.0.0 | springdoc-openapi 2.8.17 (swagger-ui 5.32.2) | springdoc-openapi 3.2.1 (swagger-ui 5.35.1) |

pom changes, hop 1:

- Removed `io.springfox:springfox-boot-starter` 3.0.0 and the `springfox.version` property.
- Added `org.springdoc:springdoc-openapi-starter-webmvc-ui` 2.8.17 (`springdoc.version` property), the latest 2.8.x.
- Removed the `maven-surefire-plugin.version` 3.5.2 pin. It existed only because Boot 2.7 managed Surefire 2.22.
  Boot 3.5.16 manages 3.5.6, so the pin would have been a downgrade.
- JaCoCo 0.8.12, Spotless 2.46.1, google-java-format 1.24.0 and Checkstyle 10.21.4 already run on Java 21. They are
  unchanged, and so are the rules and the gate (`jacoco.line.minimum` 0.80).
- `spring-boot-properties-migrator` was added while working and removed before the commit. It reported no renamed or
  removed property.

pom changes, hop 2:

- Parent `spring-boot-starter-parent` 3.5.16 → 4.2.0, `springdoc.version` 2.8.17 → 3.2.1 (the springdoc line for
  Boot 4).
- `spring-boot-starter-web` → `spring-boot-starter-webmvc` (Boot 4 name, same Spring MVC and Tomcat stack).
- `spring-boot-starter-test` → `spring-boot-starter-webmvc-test` and `spring-boot-starter-data-jpa-test`. Boot 4 moved
  `@WebMvcTest`/`@AutoConfigureMockMvc` and `@DataJpaTest` into these modules. `spring-security-test` was not added:
  no test uses `@WithMockUser` or the Security test request post-processors (they send a real `Authorization` header).
- No classic starter, no `spring-boot-jackson2`, no Jackson 2 `jackson-databind` on the classpath (`dependency:tree`).
- `spring-boot-properties-migrator` was added while working and removed before the commit. It reported nothing.

## 2. Behavior changes

None of these touch a contract call. Each was found by replaying the same requests against the 2.7 jar (`main`) and the
migrated jar and diffing status, headers and body.

### Hop 1 (Boot 2.7 → 3.5)

- **Trailing slash (Spring Framework 6).** `/api/accounts/`, `/api/accounts/1/`, `/api/accounts/search/?holder=...`
  and every other `.../` variant answered 200 on 2.7 and now return 404 (after authentication; 401 without it). No
  contract calls a path that ends in `/`, so no slash mapping was added.
- **Anonymous error responses on public paths.** Spring Security 6 also authorizes the ERROR dispatch. An anonymous
  request to a permitted path that ends in a servlet error (`sendError`, forwarded to `/error`) used to get the
  original status with Boot's JSON error body. It now gets `401` with an empty body and `WWW-Authenticate: Basic`,
  because `/error` needs authentication. This is a narrowing, not a widening, and neither `/error` nor the ERROR
  dispatch was opened (see "Security"). The same rule also turns a few authenticated requests into 401, see the
  TRACE item under "Hop 2" and "Security". Measured without credentials (2.7 jar from `main` on Java 11 vs. the hop 1
  jar on Java 21):

  | Request (no credentials) | Boot 2.7 | Boot 3.5 | Why |
  | --- | --- | --- | --- |
  | `GET /webjars/x` (any missing webjar) | 404, JSON error body | 401, empty | ERROR dispatch secured |
  | `GET /swagger-ui/missing.js` (any missing UI file) | 404, JSON error body | 401, empty | ERROR dispatch secured |
  | `GET /v3/api-docs/unknown` | 404, JSON error body | 401, empty | ERROR dispatch secured |
  | `POST /v3/api-docs` | 405, JSON error body | 401, empty | ERROR dispatch secured |
  | `GET /swagger-ui/` | 200, springfox UI | 401, empty | springdoc does not serve it (404), then ERROR dispatch secured |
  | `GET /swagger-resources`, `GET /swagger-resources/configuration/ui` | 200, springfox JSON | 401, empty | springfox-only, then ERROR dispatch secured |
  | `GET /actuator/health` with `Accept: application/yaml` (any unacceptable type) | 406, empty | 401, empty | ERROR dispatch secured. Hop 1 only: on hop 2 `ApiExceptionHandler` answers the 406 without the ERROR dispatch, so it is 406 again as on 2.7 |
  | `GET /actuator/health/foo` | 404, empty | 404, empty | unchanged (Actuator writes the 404 itself) |
  | `GET /actuator/health`, `/actuator/health/liveness`, `/v3/api-docs`, `/swagger-ui/index.html` | 200 | 200 | unchanged |
- **API docs (springfox to springdoc).**
  - Unchanged and still public: `GET /v3/api-docs` (title, description, version, tag `Accounts` with description
    `Account Controller`, the same four `/api/**` paths, no actuator paths) and `GET /swagger-ui/index.html`.
  - New: `GET /v3/api-docs/swagger-config` (public, under the existing `/v3/api-docs/**` rule; the UI loads it).
  - `GET /swagger-ui.html`: still 401 without credentials. With credentials it now redirects (302) to
    `/swagger-ui/index.html` instead of 404.
  - Gone (springfox-only): `GET /swagger-ui/` (was the UI, now 404, or 401 without credentials, see above),
    `GET /swagger-resources` (was 200) and `GET /v2/api-docs` (Swagger 2 document, was 200 with credentials).
  - The generated document differs in detail: `openapi` is `3.1.0` (was `3.0.3`), operationIds are the method
    names (`list`, `get`, `search`, `open`, `updateStatus`; were `listUsingGET` and so on), springfox's generic
    401/403/404 response entries and schema `title`s are gone, enum values are listed in declaration order, and request
    bodies are marked `required`.
  - New: `GET /v3/api-docs.yaml` with credentials is 200 (the same document as YAML, `application/vnd.oai.openapi`);
    it was 404 on 2.7. Still 401 without credentials (it is not under `/v3/api-docs/**`).
  - Swagger UI files: `.js` files are served as `text/javascript` (were `application/javascript`), and the
    UI bundle is a newer swagger-ui build. Two files of that build are new and public under the existing
    `/swagger-ui/**` rule: `/swagger-ui/swagger-initializer.js` (`text/javascript`, `Cache-Control: no-store`) and
    `/swagger-ui/index.css` (2.7: 404, now 200 without credentials).
- **YAML (hop 1 only, removed again in hop 2).** springdoc depends on `jackson-dataformat-yaml`, and Spring MVC
  registers a YAML message converter when that is on the classpath. On the hop 1 commit alone the API reads and writes
  `application/yaml` (`Accept: application/yaml` 200, YAML request bodies 201/200; 2.7: 406/415). Hop 2 removes the
  converter (`WebConfig`), so the final branch answers 406/415 again, see "Hop 2".
- **Wrong password: one `WWW-Authenticate` header** instead of two. Security 5.7 sent the same challenge twice for a
  wrong password, an unknown user or an undecodable `Authorization` header; Security 6+ sends it once. Same value,
  same status and empty body. Not restored (it would mean writing a duplicate header on purpose).
- **`/actuator/metrics`** (Basic auth, operational only) lists more meter names with Micrometer 1.15.

### Hop 2 (Boot 3.5 → 4.2)

Compared with hop 1 and with 2.7: the same 20 paths with and without credentials, 30 out-of-contract requests
(malformed JSON, wrong types, unknown fields, trailing content, wrong methods, bad credentials, huge ids; same status and
body as on 2.7), 25 media-type, TRACE, CORS and header probes, and 342 `Accept` variants (19 `Accept` values on 9 paths,
with and without credentials). The net change against 2.7 for each item is stated.

- **Media types: JSON only, as on 2.7.** `WebConfig` removes the YAML converter (see "Hop 1"), so
  `Accept: application/yaml` or `application/*+yaml` gets 406 and a YAML request body gets 415, with the same
  headers and bodies as 2.7. Every 406 is as on 2.7, on the API, Actuator and `/v3/api-docs`, with and without
  credentials: a client whose `Accept` has a type compatible with `text/html` (`text/html`, `text/*`, also with a
  low or zero quality next to other types) gets Boot's Whitelabel error page ("type=Not Acceptable, status=406",
  `text/html;charset=UTF-8`, `Content-Language: en`), every other client an empty 406 with no `Content-Type`.
  Spring Framework 6+ adds an `Accept` header (the supported types) to 406 responses; neither form sends it, as on
  2.7. An unparsable `Accept` value (for example `foo`, `a/b/c`, `text/html;q=abc`) gets the empty 406, as on 2.7;
  the one exception is a list of empty values (`Accept: ,`) on Actuator health, see the next item. The `Accept` header on 415
  (`application/json, application/*+json`) is the same as on 2.7. Pinned by `MediaTypesTest`; measured with the
  342 `Accept` probes, where every 406 is identical to 2.7.
- **`Accept: ,` on `/actuator/health` and its probes: 500 → 200** (off-contract improvement). On 2.7 a list of empty
  media types (`Accept: ,`) made Actuator fail with `InvalidMimeTypeException`: 500 with Boot's JSON error body, with and
  without credentials, on `/actuator/health` and `/actuator/health/liveness`. Spring Framework 7 treats the empty list as
  "any type", so the branch answers 200 with the normal health body. Deterministic on both jars. Other paths answer
  `Accept: ,` as on 2.7 (`/api/accounts/1` 200 with credentials, `/v3/api-docs` 200). Not reverted: it only removes a
  500 on a public endpoint for a malformed header.
- **`WWW-Authenticate` kept**: every 401 still sends `Basic realm="Realm"`. Spring Security 7 adds
  `charset="UTF-8"` (RFC 7617) by default; `SecurityConfig` turns that off on the Basic entry point (see "Code and
  test changes"). XHR requests still get a 401 without the header, as on 2.7.
- **`Content-Length` instead of `Transfer-Encoding: chunked`** on JSON responses (for example `GET /api/accounts/1`:
  `Content-Length: 158`) and on `/v3/api-docs`. Same bytes, different HTTP framing. `HEAD` answers with an empty body
  (the 401s, anonymous or with a wrong password, on `/api/accounts` and `/actuator/health`, and the authenticated
  `HEAD /actuator/health` 200) no longer send `Transfer-Encoding: chunked`, and send no `Content-Length` either.
- **`TRACE` on any path is 401** with an empty body, with or without credentials (2.7: 405 with Tomcat's HTML page;
  hop 1: 400). Tomcat rejects `TRACE` before the security filter chain runs, so the error dispatch carries no
  authentication and is denied by the existing `anyRequest().authenticated()` rule. A narrowing, not a widening.
- The next items (`Vary`, `Accept-Query`, the CORS preflights) come from Spring Framework 7 and
  show up the same way in every service. They are recorded here as the current behavior and are not changed in this
  migration (see "Known follow-ups"). The preflight and `Vary` changes are one Framework 7.0 change
  ([spring-framework#31839](https://github.com/spring-projects/spring-framework/issues/31839)): with no CORS
  configuration, `DefaultCorsProcessor` now lets a preflight through and no longer adds the `Vary` headers. No
  setting restores the old behavior. A global CORS mapping with no allowed origins rejects every cross-origin API
  request with 403 and adds `Vary` to every response, so it is not used; only a custom `CorsProcessor` would restore
  it. `Accept-Query` comes from Framework 7.1's HTTP `QUERY` support, which sets it on the plain `OPTIONS` answer for a
  mapped path; there is no switch for it.
- **`Vary: Origin, Access-Control-Request-Method, Access-Control-Request-Headers`** is no longer sent. 2.7 and hop 1
  sent these three headers on 404s (for example `/api/nope`, `/webjars/x` with credentials), on
  `/swagger-ui/index.html` and on static UI files, and on the rejected CORS preflight.
- **Plain `OPTIONS` to a mapped path** (for example `OPTIONS /api/accounts` or `/api/accounts/1` with credentials)
  carries a new, empty `Accept-Query` header (Spring Framework 7.1). Status and `Allow` are unchanged. Pre-flights,
  404s (`OPTIONS /api/nope`) and 401s do not get it.
- **Authenticated CORS preflight** (`OPTIONS` with `Origin` and `Access-Control-Request-Method`, plus valid
  credentials): 200 with an empty body, `Allow: GET, HEAD, PATCH, POST, PUT, DELETE, OPTIONS, TRACE` and no
  `Access-Control-*` header (2.7 and hop 1: 403 "Invalid CORS request"). No CORS configuration exists before or after,
  and no `Access-Control-Allow-Origin` is sent, so no cross-origin access is granted.
- **Anonymous CORS preflight to the public docs paths** (`/v3/api-docs`, `/v3/api-docs/swagger-config`,
  `/swagger-ui/index.html`, `/webjars/x`; a browser sends pre-flights without credentials): 200 with an empty body,
  the same `Allow` header and no `Access-Control-*` or `Vary` header (2.7: 403 "Invalid CORS request" with the three
  `Vary` headers). These paths are `permitAll` for every method, so the pre-flight reaches the CORS processor without
  credentials. Same Framework 7 change and the same reasoning: nothing cross-origin is allowed. An anonymous preflight to
  a path that needs authentication (`/api/accounts`) or is public for `GET` only (`/actuator/health`) is 401 on both.
- **`/swagger-ui/index.html`** now has `Cache-Control: no-store` and no `Pragma`, `Expires` or `Last-Modified`
  (springdoc 3 sets its own cache header on the UI page). Same body as hop 1.
- **`GET /actuator`** (Basic auth): same links and hrefs. The order of `metrics` and `metrics-requiredMetricName`
  in `_links` is not stable between runs (it has come out both ways against 2.7).
- **`/actuator/metrics`** (Basic auth): Micrometer 1.18 lists more meter names than 2.7 (every 2.7 name is kept;
  new ones include `spring.security.*`, `jdbc.connections.*` and some `jvm.*` meters).
- Kept identical on purpose (see "Configuration"): `/actuator/health` (`{"status":"UP","groups":["liveness","readiness"]}`),
  the liveness and readiness bodies, `/actuator/metrics/{name}` field order, the `timestamp` format of Boot's default
  error body (`2026-12-10T05:34:08.459+00:00`), field order of every API body, and 201 for a JSON body followed by
  trailing content.

## 3. Configuration

- Removed `spring.mvc.pathmatch.matching-strategy: ant_path_matcher`. It existed only for springfox. The default
  PathPattern parser does the same matching for every contract path.
- Added `springdoc.packages-to-scan: com.wellsfargone.accounts.web` and `springdoc.paths-to-match: /api/**`, the
  same scope as the springfox `Docket` (`basePackage("com.wellsfargone.accounts.web")`, `PathSelectors.ant("/api/**")`).
- Added `springdoc.api-docs.enabled: true` and `springdoc.swagger-ui.enabled: true`. Both are springdoc's defaults.
  Setting them explicitly stops springdoc 2.8 from logging two startup WARN lines ("... endpoint is enabled by default").
- Pinned `X-XSS-Protection: 1; mode=block` in `SecurityConfig`. Spring Security 5.8+ writes `0` by default; the
  pin keeps the 2.7 header.
- `spring.jpa.defer-datasource-initialization: true`, `open-in-view: false`, `ddl-auto: create-drop` and the actuator
  settings are unchanged.

Hop 2 (Jackson 3 defaults that would change responses; each was caught by a check, then pinned):

| Setting | Why |
| --- | --- |
| `spring.jackson.mapper.sort-properties-alphabetically: false` | Jackson 3 sorts properties alphabetically. Without it, 5 of 12 contract bodies changed field order (`jq` key-order check). |
| `management.endpoints.jackson.isolated-json-mapper: false` | Actuator writes its JSON with its own isolated `JsonMapper`, which the setting above does not reach. Without it, `/actuator/health` became `{"groups":[...],"status":"UP"}` and `/actuator/metrics/{name}` came out alphabetical. Actuator now uses the application mapper. `ActuatorEndpointsTest.healthBodyKeepsFieldOrder` pins the body (it fails with the setting `true`). |
| `spring.jackson.date-format: "yyyy-MM-dd'T'HH:mm:ss.SSS'+00:00'"` and `spring.jackson.time-zone: UTC` | Boot's default error body (unmapped paths, `/error`) has a `java.util.Date` timestamp. Jackson 3 writes it as `...459Z`; Jackson 2 wrote `...459+00:00`. Boot builds a `SimpleDateFormat` from the pattern, which has no letter for `+00:00` (`xxx` fails at startup: "Illegal pattern character 'x'"), so the offset is a literal and is correct only with `time-zone: UTC`, which is Jackson's default and is now explicit. The app's own `LocalDateTime` fields are not affected. |
| `spring.jackson.deserialization.fail-on-trailing-tokens: false` | Jackson 3 enables `FAIL_ON_TRAILING_TOKENS`. A request body like `{...} x` would get 400 instead of 201 as on 2.7 and 3.5. |

## 4. Code and test changes that are not mechanical

- **`SecurityConfig`**: `WebSecurityConfigurerAdapter` replaced by `PasswordEncoder`, `UserDetailsService`
  (`InMemoryUserDetailsManager`, same user, role `SERVICE`, BCrypt, credentials still from
  `wellsfargone.security.*` / `ACCOUNT_SERVICE_PASSWORD` with no default) and `SecurityFilterChain` beans, in
  lambda DSL. The rules are translated one to one (see "Security").
- **`SwaggerConfig`**: the `Docket` became an `OpenAPI` bean with the same title, description and version. The
  springfox `BeanPostProcessor` workaround for Actuator handler mappings was removed with springfox.
- **`AccountController`**: `@Api(tags = "Accounts")` → `@Tag(name = "Accounts", description = "Account Controller")`
  (springfox generated that description; it is set explicitly to keep the document's tag), and
  `@ApiOperation("...")` → `@Operation(summary = "...")` with the same text.
- **`ApiError`**: `@JsonPropertyOrder({"status", "error", "message", "timestamp", "fieldErrors"})`. Boot 3's parent
  compiles with `-parameters`, so Jackson sees the constructor `ApiError(status, message, fieldErrors)` as a
  creator and writes creator properties first. Without the pin, error bodies came out as `status, message, error,
  timestamp`. `contract-check.sh` ignores field order; the skill's `jq` key-order check caught it.
- **`ApiError.timestamp` and `Account.createdAt`**: `LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)`. On Linux,
  Java 15+ clocks have nanosecond precision, so timestamps would have gained three digits
  (`...:53.406183427` instead of `...:13.941244`). The truncation keeps the 6-digit format of Java 11, and of the
  `TIMESTAMP` column that `createdAt` is read back from.
- **`AccountControllerTest`**: `@MockBean` → `@MockitoBean` (`org.springframework.test.context.bean.override.mockito`)
  with every stub and verification unchanged, and `@Import(SecurityConfig.class)`. `@WebMvcTest` used to pick up the
  `WebSecurityConfigurerAdapter` subclass by type. It does not pick up a plain `@Configuration`, so without the import
  the slice ran with Boot's default security, and 17 of 19 tests got 401/403. The import makes the test run against
  the production rules. No assertion changed.
- Import-only: `javax.persistence`, `javax.validation` → `jakarta.*` in `Account`, `AccountController`,
  `ApiExceptionHandler`, `OpenAccountRequest` and `UpdateStatusRequest`.
- **Hop 2, tests**: import-only moves for Boot 4's test modules:
  `org.springframework.boot.webmvc.test.autoconfigure.{WebMvcTest, AutoConfigureMockMvc}` (`AccountControllerTest`,
  `ActuatorEndpointsTest`) and `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest`
  (`AccountRepositoryTest`). No assertion changed. Added: `ActuatorEndpointsTest.healthBodyKeepsFieldOrder`,
  `AccountControllerTest.basicChallengeKeepsTheBoot27Header` and `MediaTypesTest` (below).
- **Hop 2, `WebConfig`** (new): a `WebMvcConfigurer` whose `configureMessageConverters(ServerBuilder)` removes
  `JacksonYamlHttpMessageConverter`, so the API stays JSON only although springdoc brings `jackson-dataformat-yaml`.
  springdoc writes `/v3/api-docs.yaml` itself and does not use that converter.
- **Hop 2, `ApiExceptionHandler`**: handles `HttpMediaTypeNotAcceptableException` itself, so the 406 has no `Accept`
  header and does not go through the ERROR dispatch (which Security would answer with 401 for anonymous requests to
  public paths). It renders Boot's `error` view (the Whitelabel page) when the `Accept` header has a type compatible
  with `text/html`, which is what Boot's error controller did on 2.7, and otherwise returns an empty 406.
- **Hop 2, `MediaTypesTest`** (new, 4 tests): YAML and XML `Accept` → 406 with no `Accept` header and an empty body;
  YAML request bodies on `POST /api/accounts` and `PUT /api/accounts/{id}/status` → 415 with
  `Accept: application/json, application/*+json`; `text/plain`, `image/png`, `application/xhtml+xml` → empty 406
  with no `Content-Type`, and an anonymous YAML request to `/actuator/health` → empty 406; `text/html`, `text/*` and
  `application/yaml, text/html;q=0.5` on the API, `/actuator/health` (anonymous) and `/v3/api-docs` (anonymous) → 406
  Whitelabel page. Without `WebConfig` the YAML cases get 200 and 201; with the earlier empty-only 406 handler the
  HTML case has no `Content-Type`.
- **Hop 2, `SecurityConfig`**: `httpBasic` gets an explicit entry point, built like the one `httpBasic()` creates
  (a `DelegatingAuthenticationEntryPoint`: `HttpStatusEntryPoint(401)` for `X-Requested-With: XMLHttpRequest`,
  otherwise `BasicAuthenticationEntryPoint` with realm `Realm`), with `setCharset(null)` on the Basic entry point.
  Security 7 defaults that charset to UTF-8, which adds `charset="UTF-8"` to every challenge. The rules are unchanged.
  Pinned by `AccountControllerTest.basicChallengeKeepsTheBoot27Header` (anonymous, wrong password, XHR), which fails
  without the change.
- **Hop 2, other main code**: none. `SecurityConfig`'s rules already use the lambda DSL and plain-string `requestMatchers`,
  which Security 7 keeps; no Jackson 2 type is used in `src/main`; springdoc 3 reads the same `@Tag`/`@Operation`
  annotations and `OpenAPI` bean (`/v3/api-docs` is identical to hop 1).
- Not needed: the `ConstraintViolationException` handler still receives the `@NotBlank` violation on `holder`
  (method validation is still done by the class-level `@Validated` proxy), and Hibernate 6 needed no mapping change
  (`IDENTITY` ids continue at 21 after the seed).

## 5. Security

Old (`WebSecurityConfigurerAdapter`, Security 5.7) and new (`SecurityFilterChain`, Security 6.5 in hop 1, 7.2 in hop 2),
in order (first match wins). Hop 2 changed only the Basic entry point (row 6), to keep the 2.7 challenge header.

| # | Before (2.7) | After (hop 1 and hop 2) |
| --- | --- | --- |
| 1 | `csrf().disable()` | `csrf(csrf -> csrf.disable())` |
| 2 | `sessionCreationPolicy(STATELESS)` | `sessionManagement(s -> s.sessionCreationPolicy(STATELESS))` |
| 3 | `antMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-resources/**", "/webjars/**").permitAll()` | `requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-resources/**", "/webjars/**").permitAll()` |
| 4 | `antMatchers(GET, "/actuator/health", "/actuator/health/**").permitAll()` | `requestMatchers(GET, "/actuator/health", "/actuator/health/**").permitAll()` |
| 5 | `anyRequest().authenticated()` | `anyRequest().authenticated()` |
| 6 | `httpBasic()` | hop 1: `httpBasic(Customizer.withDefaults())`; hop 2: `httpBasic(basic -> basic.authenticationEntryPoint(basicEntryPoint()))`, the default entry point rebuilt with the charset removed (same realm, same plain 401 for `X-Requested-With: XMLHttpRequest`) |
| 7 | `inMemoryAuthentication().withUser(username).password(bcrypt(password)).roles("SERVICE")` | `InMemoryUserDetailsManager(User.withUsername(username).password(bcrypt(password)).roles("SERVICE"))` |
| 8 | default headers (`X-XSS-Protection: 1; mode=block`) | default headers, with `X-XSS-Protection` pinned to `1; mode=block` |

**No rule widened.** The same paths and methods are public, everything else needs Basic auth, and `/error` is not
opened. There is no CORS configuration before or after. Security-visible differences, all from the framework and none
from a rule (details under "Behavior changes"):

| Request | 2.7 | Final branch | Why |
| --- | --- | --- | --- |
| Anonymous request to a public path that ends in a servlet error (`/webjars/x`, `/v3/api-docs/unknown`, `POST /v3/api-docs`, `/swagger-ui/missing.js`, `POST /swagger-ui/index.html`) | error status (404, 405) | 401, empty | Security 6+ authorizes the ERROR dispatch (narrowing). A 406 (unacceptable `Accept`, for example on `/actuator/health`) is not affected on the final branch: `ApiExceptionHandler` answers it without the ERROR dispatch, as on 2.7 (hop 1 gave 401) |
| `TRACE` on any path, with or without credentials | 405 (Tomcat HTML) | 401, empty | Tomcat rejects `TRACE` before the chain; the error dispatch is unauthenticated and denied (narrowing) |
| Authenticated CORS preflight to `/api/accounts` | 403 "Invalid CORS request" | 200, empty, no `Access-Control-*` header | Spring Framework 7 (spring-framework#31839); no CORS configuration, nothing cross-origin is allowed |
| Anonymous CORS preflight to `/v3/api-docs`, `/v3/api-docs/swagger-config`, `/swagger-ui/index.html`, `/webjars/x` | 403 "Invalid CORS request" | 200, empty, no `Access-Control-*` header | Same change; these paths are `permitAll` for every method. Anonymous preflight to `/api/accounts` or `/actuator/health` is 401 on both |
| Wrong password, unknown user, undecodable `Authorization` | 401, `WWW-Authenticate` sent twice | 401, sent once | Security 6+ |

The challenge itself is unchanged: every 401 sends `WWW-Authenticate: Basic realm="Realm"` as on 2.7 (Security 7 would add
`charset="UTF-8"`; row 6), and an `X-Requested-With: XMLHttpRequest` request still gets a 401 without it.
Checked by `ActuatorEndpointsTest` (health public, POST to health 401, metrics and `/actuator` need auth, API needs
auth, `/v3/api-docs` public), `AccountControllerTest` (401 with empty body, wrong password 401, unauthenticated write
401) and contract `12-unauthenticated-is-401` (401, empty body). On hop 2 the anonymous table under "Hop 1" gives the
same results as on hop 1, except the 406 row (406 again, as on 2.7).

## 6. Known follow-ups

- `X-XSS-Protection: 1; mode=block` is kept only for byte compatibility. Current guidance (OWASP, Spring Security's
  new default) is `0`. Changing it is a separate, reviewed change.
- springfox-only doc URLs (`/swagger-ui/`, `/swagger-resources`, `/v2/api-docs`) are gone. Tell anyone who bookmarked them to use
  `/swagger-ui/index.html` and `/v3/api-docs`.
- Spring Framework 7 header and CORS changes are recorded but not reverted: no `Vary: Origin, Access-Control-*`
  headers, an empty `Accept-Query` header on plain `OPTIONS` to mapped paths, and 200 instead of 403 for a CORS
  preflight that reaches the application (with credentials, or anonymous to the public docs paths; no
  `Access-Control-*` header is sent, so nothing cross-origin is allowed). A restore, if wanted, means a custom
  `CorsProcessor` that repeats Framework 6.2's handling (spring-framework#31839) and is a separate, reviewed change.
  `Accept-Query` cannot be removed.
- The Jackson pins of hop 2 keep Jackson 2 behavior. Each could be dropped in a reviewed API change: rejecting trailing
  content (`fail-on-trailing-tokens`) is stricter and arguably correct, and the error-body `timestamp` could use `Z`
  if callers accept it. The literal `'+00:00'` in `date-format` is only right while `time-zone` stays `UTC`.

## 7. Evidence

Hop 1 (Boot 3.5.16, Java 21), from the repo root with `. ~/.jdk-env.sh` (the `JAVA_HOME_11/17/21` exports):

| Check | Command | Result |
| --- | --- | --- |
| Lint | `make lint SERVICE=account-service` | exit 0 |
| Tests | `make test SERVICE=account-service` | 29 run, 0 failures, 0 errors, 0 skipped: `ActuatorEndpointsTest` 4, `AccountRepositoryTest` 5, `AccountServiceTest` 1, `AccountControllerTest` 19 (same as `main`; `legacy-baseline` has `AccountServiceTest` 1) |
| Coverage | JaCoCo `jacoco.csv` | line 0.8759 (120/137) against the unchanged gate 0.80 (`main`: 0.8859, 132/149; the springfox workaround lines are gone) |
| Verify | `./scripts/with-jdk.sh 21 account-service/mvnw -B -f account-service/pom.xml verify` | BUILD SUCCESS |
| Contracts | `make contract SERVICE=account-service` | `==> account-service: 12/12 contracts matched` |
| Contracts unchanged | `git diff --stat main -- contracts/` | empty |
| Startup | the skill's startup block (jar on port 18099, 30 s, `grep -inE "deprecat\|WARN"`) | health `{"status":"UP",...}`, grep exit 1 (no lines) |
| Key order | replay every contract request against the running jar; `jq -c '[.body \| paths]'` on golden vs `jq -c '[paths]'` live | 12/12 identical |
| Leftovers | `dependency:tree`; `rg` for `javax.(persistence\|validation\|servlet\|annotation\|inject)`, `springfox` code, `ant_path_matcher`, `@MockBean`, `@Disabled` | none (only comments that name springfox) |
| Docs | `make check-docs` | AGENTS.md checks passed |

Hop 2 (Boot 4.2.0, Java 21), same setup:

| Check | Command | Result |
| --- | --- | --- |
| Format, lint | `make format SERVICE=account-service`, `make lint SERVICE=account-service` | exit 0 |
| Deprecations | `./scripts/with-jdk.sh 21 account-service/mvnw -B -f account-service/pom.xml clean compile test-compile -Dmaven.compiler.showDeprecation=true` | no deprecation warning |
| Tests | `make test SERVICE=account-service` | 35 run, 0 failures, 0 errors, 0 skipped: `ActuatorEndpointsTest` 5 (one added), `AccountRepositoryTest` 5, `AccountServiceTest` 1, `AccountControllerTest` 20 (one added), `MediaTypesTest` 4 (new) |
| Coverage | JaCoCo `jacoco.csv` | line 0.8902 (146/164) against the unchanged gate 0.80 |
| Whole repo | `make all` | exit 0: 35 + 19 + 17 tests pass; contracts 12/12, 13/13, 13/13; "all contracts matched" |
| Verify | `./scripts/with-jdk.sh 21 account-service/mvnw -B -f account-service/pom.xml verify` | BUILD SUCCESS |
| Contracts | `./scripts/contract-check.sh account-service` | 12/12 PASS, exit 0 |
| Contracts unchanged | `git diff --stat main -- contracts/` | empty |
| Startup | jar on a free port, `grep -inE "deprecat\|WARN"` on the log | grep exit 1 (no lines); `Spring Boot (v4.2.0)`, Java 21.0.13.1, health `{"status":"UP","groups":["liveness","readiness"]}` |
| Key order | as in hop 1 | 12/12 identical |
| Actuator bodies | `/actuator/health`, `/health/liveness`, `/health/readiness` with and without credentials, byte for byte against the 2.7 jar | identical |
| Out-of-contract requests | 30 requests (see "Behavior changes"), status and body against the 2.7 jar, digits of timestamps masked | identical (both trim trailing zeros of the fraction, so 4- and 5-digit fractions occur on both: 200 samples each, same distribution) |
| Media types | YAML and XML `Accept`, YAML/XML/text request bodies, against the 2.7 jar, status, sorted headers and body | identical apart from `Content-Length` framing |
| `Accept` variants | 19 `Accept` values (`text/html`, `text/*`, YAML, XML, `text/plain`, `image/png`, `image/*`, `application/xhtml+xml`, mixed lists with qualities, invalid values) on 9 paths (API, Actuator, `/v3/api-docs`, unmapped), with and without credentials: 342 requests against the 2.7 jar | every 406 identical to 2.7 (status, headers apart from `Content-Length`, body with the Whitelabel date masked); the other differences are the listed `Vary`, `Content-Length`, `/v3/api-docs` content and new `/v3/api-docs/swagger-config` items, and timestamp fraction digits |
| Basic challenge | anonymous, XHR, wrong password, unknown user, undecodable header, `Bearer`, against the 2.7 jar | same status and `WWW-Authenticate` value everywhere; header sent once instead of twice for bad credentials |
| New tests fail without the fix | `MediaTypesTest` without `WebConfig`, without the 406 handler, and with the earlier empty-only 406 handler; `basicChallengeKeepsTheBoot27Header` without the entry point | 406 expected, was 200; 415 expected, was 201; no `Accept` header expected on the 406, was present (3 of 4 tests fail); `Content-Type` `text/html;charset=UTF-8` expected, was none; `Basic realm="Realm"` expected, was `..., charset="UTF-8"` |
| Swagger UI | `/swagger-ui/index.html` in a browser, no credentials | loads "Account Service" (OAS 3.1), tag "Accounts", the 5 operations, no page errors |
| Leftovers | `dependency:tree`; `rg` for `com.fasterxml.jackson.databind`, `jackson2`, `use-jackson2-defaults`, `classic`, `@MockBean`, `@Disabled`, `javax.` in `src/` and `pom.xml` | none; only `com.fasterxml.jackson.core:jackson-annotations` 2.21, which Jackson 3 uses |
| Docs | `make check-docs` | AGENTS.md checks passed |
