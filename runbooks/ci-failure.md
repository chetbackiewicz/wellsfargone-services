# A CI job fails

Workflows live in `.github/workflows/`. Open the failed run, find the failed step, and use the
matching section below. Reproduce locally before pushing a fix.

## Unit and integration tests

**Step:** `Unit and integration tests` in a `service (<service>)` job.

- The job summary lists failed tests and the slowest ones; the `reports-<service>` artifact has the
  Surefire XML and the JaCoCo report.
- Reproduce: `make test SERVICE=<service>`, or one class with
  `./scripts/with-jdk.sh <jdk> <service>/mvnw -f <service>/pom.xml -Dtest=<TestClass> test`.
- Summarize local results with `scripts/test-report.py <service>`.

## Coverage gate

**Message:** `Rule violated for bundle <service>: lines covered ratio is 0.78, but expected minimum is 0.80`.

Add tests for the code you added or changed. Never lower `<jacoco.line.minimum>` in the `pom.xml`.
The HTML report is in `<service>/target/site/jacoco/index.html` after `make test`.

## Flaky tests

CI reruns a failing test up to twice. A test that passes on a rerun is listed under **Flaky** in the
job summary and does not fail the job. Fix the test (shared state, ordering, timing, ports) instead of
raising the rerun count.

## Formatting or Checkstyle

**Messages:** `The following files had format violations` (Spotless) or `You have N Checkstyle
violations` (Checkstyle), in any step that builds.

- Formatting: `make format SERVICE=<service>`, then commit the result.
- Checkstyle: `make lint SERVICE=<service>` lists each violation with file and line. Fix the code.
  Never loosen `<service>/checkstyle.xml` to get a build through.
- Run `make setup-hooks` once per clone so the pre-commit hook catches formatting before you push.

## Contract check

**Step:** `Contract check`. See [contract-check-failure.md](contract-check-failure.md).

## Missing secret

**Message:** `<service> needs ACCOUNT_SERVICE_PASSWORD` or a startup failure about the password in
account-service or payments-service jobs. Add the repository secret, see
[service-fails-to-start.md](service-fails-to-start.md#missing-account_service_password).

## gitleaks

**Workflow:** `gitleaks`. The `gitleaks-report` artifact (SARIF) names the file, commit and rule.

- A real secret: rotate it first, then remove it from the code and read it from the environment
  instead (see the secrets section of `AGENTS.md`). Removing it from history needs a coordinated
  history rewrite; rotation is what makes it safe.
- A false positive: add its fingerprint to `.gitleaksignore` with a comment explaining why it is not
  a secret.

## CodeQL

**Workflow:** `codeql`. Alerts appear under the repository's Security tab, Code scanning. Fix the
code, or dismiss the alert there with a reason if it is a false positive.

## agents-md

**Job:** `agents-md`. It runs `python3 scripts/check-agents-md.py --run`.

- `broken link` or `missing path`: a doc points at a file that moved or was deleted. Fix the link or
  restore the file.
- `is not a valid make command` or a command `exited with`: `AGENTS.md` documents a command that no
  longer works. Fix the Makefile or update `AGENTS.md` in the same change.
- Reproduce the fast part locally with `make check-docs`.
