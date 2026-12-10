---
name: spring-boot-4-migration
description: Rulebook for upgrading one Wells Fargone service (account-service, payments-service or loan-service) to Spring Boot 4.2.x on Java 21, via Boot 3.5 first when the service is on 2.7. Use when you are assigned a service migration, touch a pom.xml Boot or Java version, or fix a javax/jakarta, Spring Security, springfox, Jackson 3, trailing-slash or @MockBean break during that work.
---

# Spring Boot 4.2 on Java 21: migration rulebook

Every worker follows this for the one service it is assigned. The API contracts in `contracts/` are
the source of truth: after the migration every service must answer exactly as the golden files say.
Read `AGENTS.md` and the `contract-check` skill first. This skill adds the migration-specific rules.

## Never

These hold for every step, with no exceptions:

1. **Never delete, skip or weaken a test.** No `@Disabled`, no commenting out, no `-DskipTests` or
   `-Dmaven.test.skip` standing in for a test run, no loosened assertion, no lowered `jacoco.line.minimum`,
   no loosened `checkstyle.xml`. A test may change only where the framework API under it changed
   (annotation, import, test starter), and its assertions must stay the same. Add tests if coverage drops.
2. **Never edit anything under `contracts/`.** No hand edits and no `RECORD=1`. If the service can only
   pass by changing a golden file, stop and report it (see "When to stop").
3. **Never widen a security rule.** No new `permitAll`, no extra public path or method, no CSRF or
   header relaxation, no `addFilters = false` in tests, no `/error` opened up to make a diff go away.
   Translate each existing rule one to one. Narrowing is also a change: report it.

Also: keep the three projects independent (no parent POM, no shared code), do not run a service under a
JDK other than the one in its `pom.xml`, and do not touch another service's files.

## Upgrade path

Read the current Boot version from the service's `pom.xml` first. Then follow its row.

| Service starts on | Path | Hops |
| --- | --- | --- |
| Boot 2.7.x (account-service, payments-service) | 2.7 to 3.5, then 3.5 to 4.2 | 2 |
| Boot 3.5.x (loan-service) | 3.5 to 4.2 | 1 |

- Use 3.5.16 for the Boot 3.5 hop (the version loan-service already uses) unless a newer 3.5.x exists. For
  the last hop, use the latest 4.2.x patch.
- Do not jump 2.7 straight to 4.2. The 3.5 stop is there to surface and fix deprecations while the old
  APIs still exist, because Boot 4.0 removes everything deprecated in 3.x (and 4.1 removes what 4.0
  deprecated). Boot 3.5 also exposes the `jakarta.*`, Security 6 and trailing-slash breaks without
  mixing in Jackson 3 and the module split.
- Move to Java 21 in the first hop (`<java.version>21</java.version>`). Boot 2.7 is not tested on 21, so
  do not bump the JDK on 2.7 alone. For a service already on 3.5, bump the JDK as its own commit first.
- Each hop ends green and is its own commit: `make test SERVICE=<service>` and
  `make contract SERVICE=<service>` pass before you start the next hop. Never stack two red hops.
- payments-service's contract check starts a real account-service from the repo. If account-service is
  broken at your base commit, the payments contract fails for a reason that is not yours: report it.

## Workflow

1. **Baseline.** On the base commit run `make test SERVICE=<service>` and `make contract SERVICE=<service>`.
   Both must pass before you change anything. Record the coverage numbers and `jacoco.line.minimum`.
2. **Start the service-level notes** (see "Migration notes"), and add entries as you go, not at the end.
3. **Hop.** Apply the rules below for that hop. Add `spring-boot-properties-migrator` (runtime scope)
   while you work to see renamed or removed properties at startup, and remove it before the hop commit.
4. **Compile with deprecations visible** and fix every one that Spring reports, while it still compiles:
   `./scripts/with-jdk.sh <jdk> <service>/mvnw -f <service>/pom.xml -Dmaven.compiler.showDeprecation=true clean compile`.
5. **Format and lint**: `make format SERVICE=<service>`, then `make lint SERVICE=<service>`.
6. **Gate**: `make test` and `make contract` for the service, then `git diff --stat -- contracts/` must be empty.
7. Commit the hop. Repeat for the next hop. At the end, check the Definition of done.

Fix contract diffs in the code, never in the golden file. Common causes are in "Reading a contract diff".

## Rules by topic

### Java 21 and build

- Set `<java.version>21</java.version>`. `scripts/with-jdk.sh 21` already resolves JDK 21, and the Makefile
  and `scripts/contract-check.sh` read the version from the pom.
- Plugin versions must run on 21: bump JaCoCo, Spotless, google-java-format and Checkstyle versions
  only as far as needed (never change rules). Keep the Maven wrapper; do not call a system `mvn`.
- CI provisions JDKs by hand in `.github/workflows/ci.yml` and exports `JAVA_HOME_<version>`. A service on
  21 needs `JAVA_HOME_21` there, and AGENTS.md's service table must show the new Boot and JDK. Only one
  MR in the batch should add the CI change; if it is missing at your base, add it, otherwise leave it.
- Boot 4 also needs Servlet 6.1 / Jakarta EE 11, Spring Framework 7, Hibernate ORM 7 and Hibernate
  Validator 9. Do not pin versions that fight the BOM. If you must override a managed version, say why in
  the notes.

### Starters and modules (Boot 4)

Boot 4 splits the code into modules. A service that compiles on 3.5 can fail to compile on 4.0 because a
class moved or a feature lost its transitive dependency. Update the pom:

| Was | Now |
| --- | --- |
| `spring-boot-starter-web` | `spring-boot-starter-webmvc` |
| `spring-boot-starter-test` | the test starter of each technology under test, for example `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-security-test` (each brings `spring-boot-starter-test`) |
| `spring-boot-starter-validation`, `-data-jpa`, `-security`, `-actuator` | same names, each with its `-test` companion |
| `RestTemplate` / `RestTemplateBuilder` | `spring-boot-starter-restclient` (`spring-boot-starter-restclient-test` for its test support) |
| Jackson | `spring-boot-starter-jackson` (normally transitive through the web starter) |

- `@WithMockUser` and `@WithUserDetails` need `spring-boot-starter-security-test`.
- Test slice annotations and their packages move to `org.springframework.boot.<technology>.test...`
  (for example `@WebMvcTest` and `@DataJpaTest`). Let the compiler find them, then import from the new
  package. Do not guess.
- `@SpringBootTest` no longer provides MockMvc: add `@AutoConfigureMockMvc` to those test classes.
- You may add `spring-boot-starter-classic` and `spring-boot-starter-test-classic` for a first compiling
  state, but they must be gone before the hop's final commit.
- Do not add a dependency just because a tool suggests it. Add what the code needs.

### javax.* to jakarta.* (Boot 3.0 hop)

Boot 3 uses Jakarta EE 10 and `jakarta.*` packages. Boot 4 uses Jakarta EE 11. Spring Framework 7 no
longer supports `javax.annotation` and `javax.inject` at all.

| From | To |
| --- | --- |
| `javax.persistence.*` | `jakarta.persistence.*` |
| `javax.validation.*` | `jakarta.validation.*` |
| `javax.servlet.*` | `jakarta.servlet.*` |
| `javax.annotation.*`, `javax.inject.*` | `jakarta.annotation.*`, `jakarta.inject.*` |

- Replace imports everywhere, including tests. Check for stragglers with
  `rg -n "javax\.(persistence|validation|servlet|annotation|inject)" <service>/src`. Also check the pom
  and the dependency tree for `javax.*` artifacts that came in transitively, such as springfox.
- Hibernate 6 and 7 changed SQL and mapping details. Read the failing tests, not the guess: watch
  `@GeneratedValue` strategies, enum and `BigDecimal` columns, and the `data.sql` seed
  (`defer-datasource-initialization` stays). A seed that stops matching the contract is a bug in the
  mapping, not in the golden file.

### Spring Security (account-service)

`WebSecurityConfigurerAdapter` is removed in Security 6. Replace it with beans, using the lambda DSL
(Security 7 removes `and()` and the non-lambda style):

```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService users(
            PasswordEncoder encoder,
            @Value("${wellsfargone.security.username}") String username,
            @Value("${wellsfargone.security.password}") String password) {
        return new InMemoryUserDetailsManager(
                User.withUsername(username).password(encoder.encode(password)).roles("SERVICE").build());
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(/* the same public paths as before */).permitAll()
                        .requestMatchers(HttpMethod.GET, /* the same health paths */).permitAll()
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }
}
```

Rules:

- Carry the existing rules over one to one, in the same order (first match wins): `authorizeRequests` to
  `authorizeHttpRequests`, `antMatchers`/`mvcMatchers`/`regexMatchers` to `requestMatchers`. Same paths,
  same methods, same `anyRequest().authenticated()`. Keep the username and password coming from the
  environment (`ACCOUNT_SERVICE_PASSWORD`); never add a default password anywhere.
- Method security: `@EnableGlobalMethodSecurity` becomes `@EnableMethodSecurity`. Compile with
  `-parameters` (the Boot parent does) if a `@PreAuthorize` uses parameter names.
- `authorizeHttpRequests` applies to every dispatch type, including ERROR. If an unauthenticated or error
  response changes shape, fix it in the exception handling. Do not open `/error` to everyone.
- Security 7: `AntPathRequestMatcher` and `MvcRequestMatcher` are gone and `PathPatternRequestMatcher`
  is the default, so use plain string `requestMatchers(...)` and do not construct matcher classes.
  `HttpSecurity#apply` becomes `with`. The Access API (`AccessDecisionManager`) moved to a legacy module.
  Redirects use relative URIs. Review the Spring Security 6.0 and 7.0 migration guides if you use anything
  beyond Basic auth.
- Tests: `@WebMvcTest` slices may not pick up a `SecurityFilterChain` declared in a plain `@Configuration`.
  If a controller test starts to get 401/403 it did not get before, add `@Import(SecurityConfig.class)` so the
  test runs against the production rules. Never fix it with `addFilters = false` or a relaxed test config.
- The 401 contract (`12-unauthenticated-is-401`) must still return status 401 and an empty body.

### Trailing-slash matching

Spring Framework 6 turned trailing-slash matching off by default, so `GET /x/` no longer matches
`GET /x`. Framework 7 removed the option (`setUseTrailingSlashMatch`, `matchOptionalTrailingSeparator`),
so the old global switch does not exist in Boot 4.

- **Contract behavior wins.** For every golden request whose path ends in `/`, the controller must
  answer it. Today that is `GET /api/payments/` (see `contracts/payments-service/`). Re-check by listing
  all `*.request.json` paths with a trailing slash before you decide there are none.
- Keep the old URL working with an explicit mapping on that handler, for example
  `@GetMapping({"", "/"})` on the class-level `/api/payments` list endpoint. Do not add a global filter,
  a rewrite or `setUseTrailingSlashMatch`, and do not add slash variants to endpoints the contracts do not
  call.
- Every other trailing-slash URL that used to work on 2.7 now returns 404. That is a behavior change:
  list it in the notes and in the merge request.
- Merge request note, always when a mapping was added: "Spring Framework 6 disabled trailing-slash
  matching; `GET /api/payments/` is a contract call, so it is mapped explicitly. Other `...//` URLs that
  matched on Boot 2.7 now return 404."
- `spring.mvc.pathmatch.matching-strategy` is deprecated in 4.2 with no replacement. Remove it (see
  springdoc below).

### springfox to springdoc-openapi (account-service)

springfox has no Boot 3+ support. Remove it and its workarounds:

- Remove `springfox-boot-starter`, every `springfox.*` import, the `Docket` bean, and the
  `BeanPostProcessor` that hides handler mappings (AGENTS.md says to drop it when springfox goes).
- Remove `spring.mvc.pathmatch.matching-strategy: ant_path_matcher`; it existed only for springfox.
- Add `org.springdoc:springdoc-openapi-starter-webmvc-ui`. Use the latest 2.x release for the Boot 3.5 hop
  (documented at springdoc.org/v2) and 3.2.1 for Boot 4.2 (springdoc 3.x targets Boot 4; check the
  compatibility table on springdoc.org if the Boot patch changed). Replace the `Docket` info with an `OpenAPI` bean (`io.swagger.v3.oas.models`),
  same title, description and version, and swap swagger-2 annotations for `io.swagger.v3.oas.annotations`.
- Keep the security paths exactly as they are. springdoc serves `/v3/api-docs` and `/swagger-ui/...`,
  which the current rules already permit. Do not add paths to make a doc URL work; if a documented URL
  changed, say so in the notes.
- API docs are not part of the contracts, but the docs and Swagger UI must still load for a person with
  the same access as before.

### @ConstructorBinding (payments-service)

Boot 3.0 moved the annotation to `org.springframework.boot.context.properties.bind.ConstructorBinding`
and it is no longer allowed on a type (its targets are constructors and annotations).

- A `@ConfigurationProperties` class with a single constructor binds by constructor automatically. Delete
  the class-level `@ConstructorBinding` and its old import (`AccountServiceProperties` and
  `PaymentLimitProperties`).
- If a class has several constructors, put `@ConstructorBinding` on the one to bind, using the `bind`
  package import. If a constructor must be autowired instead, annotate it `@Autowired`.
- `@DefaultValue` stays in `org.springframework.boot.context.properties.bind`. Defaults such as
  `connect-timeout: 2s` must behave the same.
- Keep the guard that rejects an unresolved `${...}` password: binding does not fail on it.

### Jackson 2 to Jackson 3 (Boot 4 hop)

Boot 4 uses Jackson 3: group id and package `com.fasterxml.jackson` become `tools.jackson`, except
`jackson-annotations` (`com.fasterxml.jackson.annotation`, for example `@JsonProperty`, `@JsonFormat`,
`@JsonInclude`, `@JsonPropertyOrder`), which stays.

- **Silent trap:** annotations that live in `jackson-databind` (`@JsonSerialize`, `@JsonDeserialize`,
  `@JsonNaming`, `@JsonPOJOBuilder`) move to `tools.jackson.databind.annotation`. With the old import and
  Jackson 2 still on the classpath the code still compiles, but Jackson 3 ignores it with no warning. In
  loan-service that makes money serialize as a number instead of a two-decimal string. Search for
  `com.fasterxml.jackson.databind` and check `mvnw dependency:tree` for `com.fasterxml.jackson.core:jackson-databind`.
  Both must be gone from the sources and the runtime classpath.
- Renames: `JsonSerializer` to `ValueSerializer`, `JsonDeserializer` to `ValueDeserializer`,
  `SerializerProvider` to `SerializationContext`, `JsonProcessingException` to `JacksonException`,
  `JsonMappingException` to `DatabindException`. Jackson exceptions are now unchecked (drop `throws
  IOException` that only existed for Jackson). In Boot: `@JsonComponent` to `@JacksonComponent`,
  `Jackson2ObjectMapperBuilderCustomizer` to `JsonMapperBuilderCustomizer`.
- Custom serializer, for example loan-service `MoneySerializer`:

```java
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

public class MoneySerializer extends ValueSerializer<BigDecimal> {
    @Override
    public void serialize(BigDecimal value, JsonGenerator gen, SerializationContext ctxt) {
        gen.writeString(value.setScale(2, RoundingMode.HALF_EVEN).toPlainString());
    }
}
```

  Keep the logic byte for byte: two decimals, `HALF_EVEN`, `toPlainString()`, written as a JSON string.
- The mapper is immutable and built, not mutated. To replace Boot's mapper, declare a `JsonMapper` bean
  (an `ObjectMapper` bean no longer replaces it). Configure through `JsonMapperBuilderCustomizer` or the
  `spring.jackson.*` properties, not `setXxx` calls. Jackson 3 built in the Java 8 modules, so drop any
  `jackson-datatype-jsr310` or `jdk8` dependency or module registration.
- Jackson 3 changed defaults that reach the wire. Pin the ones the contracts depend on explicitly, then
  confirm with the contract check:

| Jackson 3 default | Risk | What to do |
| --- | --- | --- |
| `WRITE_DATES_AS_TIMESTAMPS` is off (moved to `DateTimeFeature`) | The old `spring.jackson.serialization.write-dates-as-timestamps` property may have moved | Find the new name with the properties migrator and the 4.2 config metadata. Dates must stay ISO-8601 strings: `LocalDate` as `2024-05-01`, `Instant` as `...Z`, `LocalDateTime` without an offset |
| Time zone is UTC, not the JVM's | Only matters for `java.util.Date` | Set the zone explicitly if a `Date` is serialized |
| `SORT_PROPERTIES_ALPHABETICALLY` is on | Field order changes | Keep the golden field order with `@JsonPropertyOrder`, or disable the feature, see below |
| `WRITE_ENUMS_USING_TO_STRING` and `READ_ENUMS_USING_TO_STRING` are on | An enum that overrides `toString()` changes its wire value | Check every enum in a request or response; pin the old behavior if needed |
| `FAIL_ON_NULL_FOR_PRIMITIVES` is on | `null` for a primitive field now fails with 400 | Check the invalid-request contracts |
| `FAIL_ON_TRAILING_TOKENS` is on | A body with trailing garbage now fails | Check the malformed-request contracts |

  `spring.jackson.use-jackson2-defaults=true` is a diagnostic: use it to find which default causes a diff,
  then replace it with explicit settings. Do not ship it, and do not add the deprecated
  `spring-boot-jackson2` module, without approval (see "When to stop").
- Error messages that embed Jackson text, such as "Malformed request", must still match the golden body.
  If the handler used `com.fasterxml.jackson` exception types or `HttpMessageNotReadableException`
  messages, make it produce the golden message from the exception type, not from Jackson's wording.
- **Byte compatibility.** `scripts/contract-check.sh` ignores field order, but the responses must keep
  the golden file's field order, number formatting and string formats. After the contract passes, start the
  service (`make run SERVICE=<service>`), replay one request per endpoint, and compare key order with
  `jq -c '[.body | paths]'` on the golden file and `jq -c '[paths]'` on the live response body (jq lists
  keys in document order). Fix any order difference in the code, and list it in the notes if it could not be avoided.

### Tests

- `@MockBean` and `@SpyBean` are deprecated in Boot 3.4 and removed in Boot 4. Replace them with
  `@MockitoBean` and `@MockitoSpyBean` (`org.springframework.test.context.bean.override.mockito`) and keep
  every stub and verification unchanged. They work on test class fields only, not in `@Configuration`
  classes: declare shared mocks on the test class or in a custom annotation instead.
- Do this in the 3.5 hop (both annotations exist there), so the 4.2 hop has one less thing to debug.
- `@Mock` and `@Captor` fields need Mockito's own `MockitoExtension`; the Boot listener is gone.
- `TestRestTemplate` is deprecated in Boot 4.2. If a test uses it and still compiles, leave it; if it
  breaks, prefer `RestTestClient` with `@AutoConfigureRestTestClient`, with the same assertions.
- WireMock in payments-service: keep the stub and every verification. If the standalone jar clashes with
  Boot 4, move to the matching WireMock release without changing what the tests assert.
- Never replace a failing test with a weaker one. If a test fails after the upgrade, the code or the
  test's use of the framework is wrong; find which.

### RestTemplate (payments-service)

- `RestTemplate` stays allowed. Do not rewrite `AccountClient` or switch to `RestClient` unless the client
  breaks. Keep the Basic auth, the connect and read timeouts, the `${...}` password guard and the
  `AccountServiceUnavailableException` mapping (503) exactly as they are.
- Boot 3.4 deprecated `RestTemplateBuilder#setConnectTimeout` and `#setReadTimeout`; use `connectTimeout`
  and `readTimeout`. That is a mechanical change on the 3.5 hop.
- On Boot 4 the builder is `org.springframework.boot.restclient.RestTemplateBuilder`, in
  `spring-boot-starter-restclient`.
- On Boot 4.2, `RestTemplate` (Spring Framework 7.1) and Boot's `RestTemplateBuilder` support are
  deprecated for removal. The resulting **compile-time** deprecation and removal warnings are the one
  accepted exception. They are not startup warnings. Do not suppress them or hide them. List them in
  the service notes under "Known follow-ups" with the move to `RestClient` as the follow-up.
- Any other deprecation warning from Spring is not accepted: fix it.

### Behavior changes that alter responses

These Spring Framework 6/7 changes commonly change error bodies. Read the diff before changing code:

- Controller method validation (`@Validated`, constraints on `@RequestParam`) can raise
  `HandlerMethodValidationException` instead of `ConstraintViolationException`. Map it to the golden
  `{status, error, message, timestamp, fieldErrors}` body (for example `fieldErrors.holder`).
- A request for an unmapped path raises `NoResourceFoundException` (404). A catch-all
  `@ExceptionHandler(Exception.class)` that turns it into 500 must be fixed to keep the 404 shape.
- Error bodies keep the shape `{status, error, message, timestamp, fieldErrors?}` (AGENTS.md).
- Liveness and readiness probes are on by default in Boot 4, and the services already enable them.
  Actuator stays out of `contracts/`. account-service keeps `/actuator/health` public and `/actuator/metrics`
  behind Basic auth.
- Do not set any other Spring Boot 4 default (forwarded headers, Tomcat redirects) unless a test or
  contract needs it, and note it if you do.

## Reading a contract diff

| Diff shows | Look at |
| --- | --- |
| `"amount": "150.00"` became `150.00` or `150.0` | A databind annotation (`@JsonSerialize`) still imported from `com.fasterxml.jackson.databind`, or a serializer not ported |
| A date became an array, a number, or lost its `Z` | `DateTimeFeature` / `write-dates-as-timestamps` setting, java.time module registration |
| An enum value changed | `WRITE_ENUMS_USING_TO_STRING` default |
| `GET /api/payments/` is 404 | Missing explicit trailing-slash mapping |
| 401/403 where 200 expected, or the 401 case now has a body | Security chain, `@Import(SecurityConfig.class)` in a test slice, dispatch types |
| `"Malformed request"` or a validation message changed | Exception handler relying on Jackson or Hibernate Validator wording; `HandlerMethodValidationException` |
| An extra or missing field | Entity or DTO serialization defaults, `@JsonInclude`, property inclusion |
| Field order changed (only visible with the `jq` order check) | `SORT_PROPERTIES_ALPHABETICALLY` |

## Migration notes (required)

Each migrated service gets its own `MIGRATION_NOTES.md` in the service directory, next to its `pom.xml`.
This is separate from the repo-level `MIGRATION_NOTES.md` log: add a one-line entry there as well, pointing
to the service notes (the PR template checks the repo-level file).

The service notes list every change that is relevant to behavior, in this order:

1. **Versions**: Boot, Java, Spring Framework, Security, Hibernate, Jackson, springdoc, and each pom
   dependency that was added, removed or replaced.
2. **Behavior changes**: anything a caller or operator could notice, even if the contracts still pass. For
   example other trailing-slash URLs that now return 404, a changed docs URL, a different default.
3. **Configuration**: every `application.yml` property renamed, removed or added, and every default you
   pinned to keep the old behavior (Jackson features, time zone).
4. **Code and test changes that are not mechanical**: for each one say why. Import-only changes can be
   summarized as one line.
5. **Security**: the old rules and the new rules side by side, and the statement "no rule widened".
6. **Known follow-ups**: for example the RestTemplate deprecation warnings.
7. **Evidence**: the commands you ran and their result (test counts, coverage against the gate, contract
   `N/N matched`, `git diff --stat -- contracts/` empty).

## Definition of done (one service)

All of these, with the output to show for each:

1. **Builds on Java 21.** The pom says Boot 4.2.x and `<java.version>21</java.version>`, and
   `make build SERVICE=<service>` succeeds.
2. **`make test SERVICE=<service>` passes** with no skipped or deleted tests, and the JaCoCo gate in the pom
   is unchanged and met. `make lint SERVICE=<service>` passes.
3. **`make contract SERVICE=<service>` passes** with every contract matched, and
   `git diff --stat -- contracts/` prints nothing.
4. **No deprecation warnings from Spring at startup.** Start the built jar and read the log:

```sh
make build SERVICE=<service>
set -a; . ./.env; set +a
./scripts/with-jdk.sh 21 java -jar <service>/target/<service>.jar --server.port=18099 > /tmp/<service>-startup.log 2>&1 &
pid=$!; sleep 30; curl -s localhost:18099/actuator/health; kill $pid
grep -inE "deprecat|WARN" /tmp/<service>-startup.log
```

   `/actuator/health` must report UP, and the grep must find no Spring deprecation or property-migration
   warning (grep exit code 1, no lines) (`spring-boot-properties-migrator` is removed). For payments-service start account-service first.
   Compile-time warnings follow the RestTemplate exception above and nothing else.
5. **The service-level `MIGRATION_NOTES.md` exists** and covers every behavior-relevant change.
6. `spring-boot-starter-classic`, the properties migrator, `use-jackson2-defaults`, and
   `spring-boot-jackson2` are not in the final pom and config.
7. AGENTS.md's service table and CI show the new Boot and JDK for this service.
8. `git diff --stat main -- contracts/` is empty, and no test, gate or rule was lowered.

## Merge request

Title: `migrate <service> to Spring Boot 4.2 on Java 21`. The description includes:

- the path taken (hops) and the commands you ran with their results,
- the notes file (link), and the list of behavior changes,
- the trailing-slash note when a mapping was added,
- the RestTemplate deprecation follow-up when it applies,
- the statements "contracts untouched", "no tests deleted or skipped", "no security rule widened".

## When to stop

Stop, leave the tree as it is, and report what you found (with the failing output) instead of working
around it, when:

- passing needs a change under `contracts/`, or a response that cannot stay the same,
- passing needs a looser security rule, a lower coverage gate, a looser Checkstyle rule or a skipped test,
- you would need the deprecated `spring-boot-jackson2` module or `use-jackson2-defaults` to ship,
- a required library has no release for Boot 4.2 (name it and the versions you checked),
- the base commit does not pass `make test` or `make contract`, or another service's contract breaks
  yours (payments-service depends on account-service).

## Sources

Read these before a hop if something here does not match what you see. The links are the guides this
skill is built on.

- Spring Boot 3.0 migration guide: https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-3.0-Migration-Guide
- Spring Boot 4.0 migration guide: https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
- Spring Boot 4.1 and 4.2 release notes: https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.1-Release-Notes and https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes
- Spring Framework 7.0 release notes: https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-7.0-Release-Notes
- Spring Security 7.0 migration: https://docs.spring.io/spring-security/reference/7.0/migration/index.html
- Jackson 3 migration guide: https://github.com/FasterXML/jackson/blob/main/jackson3/MIGRATING_TO_JACKSON_3.md
- springdoc-openapi (migrating from springfox, compatibility table): https://springdoc.org/
