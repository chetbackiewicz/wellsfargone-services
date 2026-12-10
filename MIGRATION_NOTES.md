# Migration notes

Running log of the Spring Boot 3 / Java 21 migration. Every PR that changes behavior, dependencies or
configuration adds an entry here (the PR template checks for it). Newest entries first.

Gates for every step: `make all` passes, nothing under `contracts/` changes, and no coverage gate or
Checkstyle rule is lowered.

## Baseline before the migration

| Service | Boot | JDK | Line coverage gate |
| --- | --- | --- | --- |
| account-service | 2.7.18 | 11 | 0.80 |
| payments-service | 2.7.18 | 11 | 0.85 |
| loan-service | 3.5.16 | 17 | 0.90 |

Known migration work: `javax.*` to `jakarta.*` (account, payments), springfox 3.0.0 to springdoc
(account, then remove the springfox workaround in `SwaggerConfig`), `WebSecurityConfigurerAdapter` to a
`SecurityFilterChain` bean (account), `@ConstructorBinding` placement (payments), and JDK 21 for all
three (`scripts/with-jdk.sh 21` already resolves it).

## Entries

### 2026-12-10 payments-service: Spring Boot 2.7.18 to 3.5.16 to 4.2.0 on Java 21
Two hops on Java 21: `jakarta.*`, type-level `@ConstructorBinding` removed, `RestTemplateBuilder` timeout
methods, explicit `GET /api/payments/` mapping (other trailing-slash URLs no longer match), `@MockitoBean`,
error-body field order and microsecond timestamps kept, outbound client to account-service kept on
`HttpURLConnection` (Boot would pick the JDK `HttpClient`), Boot 4 starters, Jackson 3 defaults pinned to the old
wire format. No contract change. Off-contract: `TRACE` no longer echoes headers, a CORS pre-flight gets 200 instead
of 403 (still no origin allowed), and some headers changed (`Allow` order, `Accept` on 406, `Vary`, `Accept-Query`,
`Content-Length`). Details: [payments-service/MIGRATION_NOTES.md](payments-service/MIGRATION_NOTES.md).

### 2026-12-10 account-service: Boot 2.7.18 to 3.5.16 to 4.2.0 on Java 21
Two hops on Java 21: `jakarta.*`, `WebSecurityConfigurerAdapter` to a `SecurityFilterChain` bean (no rule
widened), springfox to springdoc, then Boot 4.2 with Jackson 3 defaults pinned (field order, including
Actuator's, the error-body timestamp format and trailing tokens), the API kept JSON only (springdoc's YAML
converter removed) and the Basic challenge header kept. Not restored: CORS pre-flights that reach the application (with
credentials, or anonymous to the public docs paths) get 200 instead of 403 (no CORS access granted), Boot-handled
responses lose their `Vary` headers, and plain `OPTIONS` to a mapped path adds an empty `Accept-Query` header
(Spring Framework 7). Mapped API endpoints unchanged; contracts unchanged.
Details, behavior changes, side-by-side security rules and evidence: [account-service/MIGRATION_NOTES.md](account-service/MIGRATION_NOTES.md).

### 2026-12-10 loan-service: Spring Boot 4.2.0 on Java 21
Boot 3.5.16 / JDK 17 to Boot 4.2.0 / JDK 21 (JDK-only commit first, then one hop). Jackson 3 port of
`MoneySerializer`, Jackson 3 defaults pinned (field order including Actuator's, trailing tokens, the
`+00:00` timestamp in Boot's own error body), the 422 reason phrase kept, `@MockitoBean`. Not restored:
CORS pre-flights get 200 instead of 403 (no CORS access granted), Boot-handled responses lose their
`Vary` headers, a plain `OPTIONS` to a mapped path adds an empty `Accept-Query` header (Spring Framework 7.1), and
`TRACE` gets its 405 with Spring Boot's JSON error body instead of an empty body. Mapped API endpoints unchanged; contracts unchanged. Details:
[loan-service/MIGRATION_NOTES.md](loan-service/MIGRATION_NOTES.md).

<!-- ### YYYY-MM-DD service: change
What changed, why, and any behavior difference the contracts or tests caught. -->
