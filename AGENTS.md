# AGENTS.md

Guidance for humans and coding agents working in this repo.

## Services

Each service is its own Maven project (own `pom.xml`, no parent or multi-module build) and its own
Spring Boot app with an in-memory H2 database seeded from `src/main/resources/data.sql`.

| Service | Boot | JDK | What it does |
| --- | --- | --- | --- |
| `account-service` | 3.5.16 | **21** | Open, list, look up, search (by holder) and change status (ACTIVE, FROZEN, CLOSED) of deposit accounts. HTTP Basic via a `SecurityFilterChain` bean, OpenAPI docs from springdoc-openapi (`/v3/api-docs`, `/swagger-ui/index.html`), `jakarta.*`. About 20 seeded accounts. |
| `payments-service` | 2.7.18 | **11** | Create, get, list, release and hold payments. Checks the account is ACTIVE by calling account-service with `RestTemplate`. Config is `@ConstructorBinding` `@ConfigurationProperties`. `javax.*`. About 30 seeded payments. `GET /api/payments/` (trailing slash) is a supported call, because the UI client uses it. |
| `loan-service` | 4.2.0 | **21** | Create loan applications, get and list loans, record repayments. `jakarta.*`, a custom Jackson 3 `MoneySerializer` (money as a two-decimal string), ISO-8601 dates. Tests use `@MockitoBean`. |

The JDK is declared by `<java.version>` in each `pom.xml`. The Makefile and
`scripts/contract-check.sh` read it from there. Do not run a service under a different JDK.

`scripts/with-jdk.sh <11|17|21> <cmd>` runs `<cmd>` under that JDK. It looks in this order and
uses the first match:

1. `JAVA_HOME_<version>`, if set. It must point at a JDK of that version, or the script fails.
2. `/usr/libexec/java_home -v <version>` (macOS-registered JDKs).
3. `$(brew --prefix)/opt/openjdk@<version>` (Homebrew kegs, which `java_home` does not see).

If none matches, it exits 127 with a message naming the missing version. Other versions are
rejected. CI exports `JAVA_HOME_11`, `JAVA_HOME_17` and `JAVA_HOME_21` from `actions/setup-java`.
On a machine without Homebrew, export `JAVA_HOME_<version>=/path/to/jdk`.

## Build and test

```sh
make build                          # package every service (tests skipped)
make test                           # unit and integration tests for every service
make contract SERVICE=<service>     # replay the contracts against a freshly started service
make all                            # build, test, then contract-check every service
make run SERVICE=<service>          # build one service and run it on its port until Ctrl-C
```

`build`, `test` and `all` take an optional `SERVICE=<name>`. `make contract` and `make run` require it.
Without make: `./scripts/with-jdk.sh <jdk> <service>/mvnw -f <service>/pom.xml test`.

Each service commits a Maven wrapper (`mvnw`, `.mvn/wrapper/maven-wrapper.properties`) pinned to
Maven 3.9.16 with a SHA-256 checksum. The Makefile, `scripts/contract-check.sh`, the pre-commit hook
and CI all use it, so no system Maven is needed. Do not call a system `mvn`.

Service-level test depth differs on purpose: account-service has MockMvc controller tests
(including 401 and validation errors), `@DataJpaTest` repository tests and a unit test,
payments-service has MockMvc tests plus a WireMock stub of account-service, and loan-service has
`@MockitoBean` tests.

### Run a service for development

From a fresh clone (with JDK 11, 17 and 21 installed, see above), `make run SERVICE=<service>` builds
the service (tests skipped) and runs it in the foreground on its usual port until Ctrl-C. Each start gets
a fresh H2 database seeded from `data.sql`. `make` creates `.env` first if it is missing, and the
service reads `ACCOUNT_SERVICE_PASSWORD` from it. Extra Spring arguments go in `ARGS`, for example
`make run SERVICE=loan-service ARGS=--server.port=9093`.

| Service | Port | Try it |
| --- | --- | --- |
| `account-service` | 8081 | `curl -u "wf-service:$ACCOUNT_SERVICE_PASSWORD" localhost:8081/api/accounts/1` |
| `payments-service` | 8082 | `curl localhost:8082/api/payments/1` |
| `loan-service` | 8083 | `curl localhost:8083/api/loans/1` |

`curl localhost:<port>/actuator/health` returns `{"status":"UP",...}` once the service is ready. For
the account-service call, load `.env` into your shell first: `set -a; . ./.env; set +a`.
payments-service calls account-service at `localhost:8081` when it creates a payment, so run
`make run SERVICE=account-service` in another terminal first. Without it, payments-service still
starts, but `POST /api/payments` returns 503 (see `runbooks/payments-account-lookup-503.md`).

### Coverage gates and test reports


`mvn test` (and so `make test`) runs JaCoCo and fails if line coverage drops below the gate in
`<jacoco.line.minimum>` in each `pom.xml`: account-service 0.80, payments-service 0.85,
loan-service 0.90 (the coverage measured when the gate was added, rounded down to 5%). Never lower
a gate to get a build through. Add tests instead. Reports go to `target/site/jacoco/`.

Surefire writes per-test durations to `target/surefire-reports/`. `scripts/test-report.py <service>`
summarizes them (slowest, failed and flaky tests). CI passes
`MVN_FLAGS=-Dsurefire.rerunFailingTestsCount=2`, so a test that only passes on a rerun is reported
as flaky in the job summary, and CI keeps the Surefire and JaCoCo reports as artifacts.

## Health and metrics

Every service includes Spring Boot Actuator. `GET /actuator/health` (plus `/actuator/health/liveness`
and `/actuator/health/readiness`) is public and returns `{"status":"UP",...}` once the app is ready.
Micrometer records JVM, HTTP and datasource metrics in every service:

- account-service also serves `/actuator/metrics`, behind the same Basic auth as the API. Only the
  health endpoints are exempt from auth (`SecurityConfig`).
- payments-service and loan-service have no auth, so they serve health only over HTTP; metrics
  stay in-process.

Actuator endpoints are operational, not API: do not add them to `contracts/`. account-service's API
docs come from springdoc-openapi, which leaves Actuator out of the document by default (the springfox
`BeanPostProcessor` workaround was removed with springfox).

## Style and validation

Each service runs Spotless (google-java-format 1.24.0, AOSP style) and Checkstyle
(`<service>/checkstyle.xml`) in Maven's `validate` phase, so every `make build`, `make test` and
contract check fails on unformatted code or a Checkstyle violation. Tool versions are chosen to run
on JDK 11.

```sh
make format SERVICE=<service>   # rewrite sources with Spotless
make lint SERVICE=<service>     # spotless:check + checkstyle:check only
make setup-hooks                # once per clone: pre-commit hook runs spotless:check on staged services
```

Checkstyle enforces Java naming conventions (camelCase methods and fields, PascalCase types,
UPPER_SNAKE constants, with `log` allowed for loggers), no star or unused imports, method length 60,
file length 500, cyclomatic complexity 10, and `TODO`/`FIXME` comments must name an issue
(`TODO(#12)` or `TODO(WF-123)`). Do not loosen `checkstyle.xml` to get a build through.

## Secrets and environment

Services read secrets from environment variables. `application.yml` has no defaults for them, so a
service with a missing secret refuses to start. Today there is one:

| Variable | Used by | Local value |
| --- | --- | --- |
| `ACCOUNT_SERVICE_PASSWORD` | account-service (accepts it), payments-service (sends it) | `AUTH_PASSWORD` in `contracts/account-service/contract.env` |

- Locally, values live in `.env` (gitignored). `make` creates it from `.env.example` on first use,
  and the Makefile and `scripts/contract-check.sh` load and export it. An exported variable wins.
- `make run` loads `.env` itself. To run a built jar by hand instead: `set -a; . ./.env; set +a`,
  then `./scripts/with-jdk.sh 21 java -jar account-service/target/account-service.jar`.
- CI reads `ACCOUNT_SERVICE_PASSWORD` from a GitHub Actions repository secret and never creates `.env`.
- Tests set their own credentials with `@SpringBootTest(properties = ...)` or `@TestPropertySource`.
  Never add a real or default password to `application.yml`, tests or docs.
- New secrets go in `.env.example` with an empty value, and in this table.
## Contracts are the source of truth

`contracts/<service>/NN-name.request.json` and `NN-name.response.json` are golden pairs that cover
every endpoint, including the trailing-slash call to payments-service and an unauthenticated call to
account-service that must return 401.

- The golden files define the API behavior. If code and a golden file disagree, the code is wrong,
  unless the API change is intentional and reviewed.
- Never edit a golden file to make a failing check pass. Never re-record (`RECORD=1`) without
  reading the diff line by line. Any change to a golden file needs a stated reason in the commit.
- `scripts/contract-check.sh <service>` builds the service, starts it on a free port, replays the
  requests in filename order against a fresh database, and diffs status and body.
  It ignores `id` (numbers), and `timestamp`, `createdAt` and `updatedAt` (only when they are
  ISO-8601 strings), see `scripts/normalize.jq`. Everything else must match exactly: field order is
  ignored, but number formatting, string formats and extra or missing fields are not.
- `contracts/account-service/contract.env` holds the Basic auth credentials the requests use, and
  `contracts/payments-service/contract.env` declares that payments-service depends on
  account-service, so the script starts a real account-service first. loan-service needs neither.
- The check runs headless and needs no ports other than free ones it picks itself.

Request file format: `{"method": "POST", "path": "/api/x", "auth": true, "body": {...}}`.
`auth` defaults to true (uses `contract.env` credentials) and `body` is optional.
Response file format: `{"status": 200, "body": {...}}`. `body` is `null` when the response is empty.

## Runbooks and skills

- [runbooks/](runbooks/README.md): symptoms, diagnosis and fixes for a service that will not start,
  payments-service answering 503 on account lookups, a failing contract check, and CI failures.
- [.factory/skills/contract-check](.factory/skills/contract-check/SKILL.md): the step-by-step
  workflow for running contract checks and handling a failing one without touching golden files.

## Keeping this file accurate

`scripts/check-agents-md.py` checks that every link and repo path in AGENTS.md, README.md, the
runbooks and the skills exists, and that every `make` command in this file's `sh` blocks is a real
target. `make check-docs` runs these static checks. The `agents-md` job in CI also runs every
command in those `sh` blocks for loan-service (`--run`), including `make run` until
`/actuator/health` reports UP. When you add, rename or remove a command, target or file, update this
file in the same change.

## Conventions

- Keep the three projects independent. Do not add a parent POM or share code between them.
- API error bodies look like `{status, error, message, timestamp, fieldErrors?}`.
- CI (`.github/workflows/ci.yml`) runs `make test` and `make contract` for each service, and the
  `agents-md` job validates this file.
  `gitleaks.yml` scans the full git history with `.gitleaks.toml` (default rules plus repo rules for
  Spring `${VAR:fallback}` defaults and filled-in env files). `.gitleaksignore` lists accepted
  findings by fingerprint, each with a reason. `codeql.yml` runs CodeQL (Java, security-and-quality).
- Dependabot (`.github/dependabot.yml`) proposes Maven and GitHub Actions updates weekly, but only
  for releases at least 7 days old (30 for majors). Spring Boot major upgrades are left to the migration.
- PRs follow `.github/pull_request_template.md`: contracts untouched, tests not weakened,
  `MIGRATION_NOTES.md` updated. `.github/CODEOWNERS` assigns reviewers.
