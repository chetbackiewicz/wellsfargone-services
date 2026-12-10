# Spring Boot 4.2 migration report

All three services now run **Spring Boot 4.2.0 on Java 21**, match all 38 API contracts (also when running together), and keep every test and coverage gate. Independent validators re-checked each one until it passed. Details are in each service's `MIGRATION_NOTES.md`.

| Service | Boot / Java | Files | Tests | Contracts | What validators caught (all fixed) | Review |
| --- | --- | --- | --- | --- | --- | --- |
| loan-service | 3.5.16 / 17 → 4.2.0 / 21 | 17 | 13 → 17 | 13/13 | Health JSON fields reordered; error timestamps changed format | 0.8-1.5 h |
| account-service | 2.7.18 / 11 → 4.2.0 / 21 | 20 | 29 → 35 | 12/12 | API began serving YAML; auth challenge header changed; HTML error page lost | 1.75-3.5 h |
| payments-service | 2.7.18 / 11 → 4.2.0 / 21 | 19 | 19 → 21 | 13/13 | Calls to account-service switched HTTP client; notes missed off-contract changes | 0.8-1.5 h |

**Review** is the estimated engineer review time per PR, from the lines changed in its own commits (file and line counts exclude this report): code, config and tests (loan 186, account 522, payments 160) at 200-400 lines per hour, and prose in the notes, skill and docs (336, 450, 412) at 600-1,000 lines per hour.

## Three changes likely to recur in the other 57 services

1. **Jackson 3 silently changes JSON output** (field order, date formats, trailing input, Actuator's own mapper) in all three services; the contract check misses field order. The [skill](.factory/skills/spring-boot-4-migration/SKILL.md) pins each setting and compares contract and health bodies byte for byte.
2. **Spring Framework 6/7 changes HTTP behavior**: trailing-slash URLs stop matching, CORS pre-flights return 200, errors on public paths return 401 under Security, and the 422 phrase changed. The skill maps only contracted URLs, documents the rest, and lists requests to compare against `main`.
3. **Boot 3.4+ silently moves `RestTemplate` to the JDK `HttpClient`** in any service that calls another, changing request headers and error logs. The skill pins `ClientHttpRequestFactoryBuilder.simple()` with a test.

## Manual follow-ups

- **Push the branches and open the PRs** (the workstream token cannot push; the credential needs the `workflow` scope). **Merge loan, then account, then payments**, without squashing.
- **Fix CI separately**: `actions/checkout` cannot fetch this SHA-256 repository, so checks fail and branch protection may block merging.
- **Tell callers about off-contract changes**, notably `POST /api/payments/` (201 → 405) and other trailing-slash URLs (now 404).
- **Install JDK 21 on runtime hosts.** Later, move payments-service to `RestClient` (5 deprecation warnings).
