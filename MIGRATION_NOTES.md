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

<!-- ### YYYY-MM-DD service: change
What changed, why, and any behavior difference the contracts or tests caught. -->
