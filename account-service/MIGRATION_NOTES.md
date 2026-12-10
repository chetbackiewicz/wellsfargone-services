# account-service migration notes

Spring Boot 2.7.18 on Java 11 → Boot 3.5.16 on Java 21 (hop 1) → Boot 4.2.0 on Java 21 (hop 2), following
`.factory/skills/spring-boot-4-migration/SKILL.md`. The contracts in `contracts/account-service/` are unchanged
and still match 12/12 after each hop.

## 1. Versions

| Component | Before (main) | Hop 1 |
| --- | --- | --- |
| Spring Boot | 2.7.18 | 3.5.16 |
| Java (`<java.version>`) | 11 | 21 |
| Spring Framework | 5.3.31 | 6.2.19 |
| Spring Security | 5.7.11 | 6.5.11 |
| Hibernate ORM | 5.6.15.Final | 6.6.53.Final |
| Hibernate Validator | 6.2.5.Final | 8.0.3.Final |
| Jackson | 2.13.5 | 2.21.4 |
| Tomcat | 9.0.83 | 10.1.55 |
| H2 | 2.1.214 | 2.3.232 |
| Micrometer | 1.9.17 | 1.15.12 |
| API docs | springfox 3.0.0 | springdoc-openapi 2.8.17 (swagger-ui 5.32.2) |

pom changes, hop 1:

- Removed `io.springfox:springfox-boot-starter` 3.0.0 and the `springfox.version` property.
- Added `org.springdoc:springdoc-openapi-starter-webmvc-ui` 2.8.17 (`springdoc.version` property), the latest 2.8.x.
- Removed the `maven-surefire-plugin.version` 3.5.2 pin. It existed only because Boot 2.7 managed Surefire 2.22.
  Boot 3.5.16 manages 3.5.6, so the pin would have been a downgrade.
- JaCoCo 0.8.12, Spotless 2.46.1, google-java-format 1.24.0 and Checkstyle 10.21.4 already run on Java 21. They are
  unchanged, and so are the rules and the gate (`jacoco.line.minimum` 0.80).
- `spring-boot-properties-migrator` was added while working and removed before the commit. It reported no renamed or
  removed property.

## 2. Behavior changes

None of these touch a contract call. Each was found by replaying the same requests against the 2.7 jar (`main`) and the
migrated jar and diffing status, headers and body.

- **Trailing slash (Spring Framework 6).** `/api/accounts/`, `/api/accounts/1/`, `/api/accounts/search/?holder=...`
  and every other `.../` variant answered 200 on 2.7 and now return 404 (after authentication; 401 without it). No
  contract calls a path that ends in `/`, so no slash mapping was added.
- **Anonymous error responses on public paths.** Spring Security 6 also authorizes the ERROR dispatch. An anonymous
  request to a permitted path that ends in a servlet error (`sendError`, forwarded to `/error`) used to get the
  original status with Boot's JSON error body. It now gets `401` with an empty body and `WWW-Authenticate: Basic`,
  because `/error` needs authentication. This is a narrowing, not a widening, and neither `/error` nor the ERROR
  dispatch was opened (see "Security"). Authenticated callers and every `/api/**` response are unchanged.
  Measured without credentials (2.7 jar from `main` on Java 11 vs. the hop 1 jar on Java 21):

  | Request (no credentials) | Boot 2.7 | Boot 3.5 | Why |
  | --- | --- | --- | --- |
  | `GET /webjars/x` (any missing webjar) | 404, JSON error body | 401, empty | ERROR dispatch secured |
  | `GET /swagger-ui/missing.js` (any missing UI file) | 404, JSON error body | 401, empty | ERROR dispatch secured |
  | `GET /v3/api-docs/unknown` | 404, JSON error body | 401, empty | ERROR dispatch secured |
  | `POST /v3/api-docs` | 405, JSON error body | 401, empty | ERROR dispatch secured |
  | `GET /swagger-ui/` | 200, springfox UI | 401, empty | springdoc does not serve it (404), then ERROR dispatch secured |
  | `GET /swagger-resources`, `GET /swagger-resources/configuration/ui` | 200, springfox JSON | 401, empty | springfox-only, then ERROR dispatch secured |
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
- **`Vary: Origin, Access-Control-Request-Method, Access-Control-Request-Headers`** now appears on 404 responses for
  unmapped paths. All other response headers are byte-identical to 2.7 (`X-XSS-Protection` is pinned, see "Configuration").
- **`/actuator/metrics`** (Basic auth, operational only) lists more meter names with Micrometer 1.15.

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
- Not needed: the `ConstraintViolationException` handler still receives the `@NotBlank` violation on `holder`
  (method validation is still done by the class-level `@Validated` proxy), and Hibernate 6 needed no mapping change
  (`IDENTITY` ids continue at 21 after the seed).

## 5. Security

Old (`WebSecurityConfigurerAdapter`, Security 5.7) and new (`SecurityFilterChain`, Security 6.5), in order (first match wins):

| # | Before (2.7) | After (hop 1) |
| --- | --- | --- |
| 1 | `csrf().disable()` | `csrf(csrf -> csrf.disable())` |
| 2 | `sessionCreationPolicy(STATELESS)` | `sessionManagement(s -> s.sessionCreationPolicy(STATELESS))` |
| 3 | `antMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-resources/**", "/webjars/**").permitAll()` | `requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-resources/**", "/webjars/**").permitAll()` |
| 4 | `antMatchers(GET, "/actuator/health", "/actuator/health/**").permitAll()` | `requestMatchers(GET, "/actuator/health", "/actuator/health/**").permitAll()` |
| 5 | `anyRequest().authenticated()` | `anyRequest().authenticated()` |
| 6 | `httpBasic()` | `httpBasic(Customizer.withDefaults())` |
| 7 | `inMemoryAuthentication().withUser(username).password(bcrypt(password)).roles("SERVICE")` | `InMemoryUserDetailsManager(User.withUsername(username).password(bcrypt(password)).roles("SERVICE"))` |
| 8 | default headers (`X-XSS-Protection: 1; mode=block`) | default headers, with `X-XSS-Protection` pinned to `1; mode=block` |

**No rule widened.** The same paths and methods are public, everything else needs Basic auth, and `/error` is not
opened. One narrowing comes from the framework, not from a rule: Security 6 also authorizes the ERROR dispatch, so
anonymous callers of a public path that ends in an error get 401 instead of the error status (see "Behavior changes").
Checked by `ActuatorEndpointsTest` (health public, POST to health 401, metrics and `/actuator` need auth, API needs
auth, `/v3/api-docs` public), `AccountControllerTest` (401 with empty body, wrong password 401, unauthenticated write
401) and contract `12-unauthenticated-is-401` (401, empty body).

## 6. Known follow-ups

- `X-XSS-Protection: 1; mode=block` is kept only for byte compatibility. Current guidance (OWASP, Spring Security's
  new default) is `0`. Changing it is a separate, reviewed change.
- springfox-only doc URLs (`/swagger-ui/`, `/swagger-resources`, `/v2/api-docs`) are gone. Tell anyone who bookmarked them to use
  `/swagger-ui/index.html` and `/v3/api-docs`.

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
