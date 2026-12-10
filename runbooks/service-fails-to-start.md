# A service fails to start

**Symptoms:** `make run SERVICE=<service>` exits right away, `java -jar` stops with
`APPLICATION FAILED TO START`, or `scripts/contract-check.sh` prints `<service> exited during startup`
with the log tail.

Check the first error in the log, then find it below. A healthy service answers
`curl -s localhost:<port>/actuator/health` with `{"status":"UP",...}` (ports: account 8081,
payments 8082, loan 8083).

## Missing ACCOUNT_SERVICE_PASSWORD

account-service and payments-service have no default password on purpose.

| Log or message | Where |
| --- | --- |
| `Could not resolve placeholder 'ACCOUNT_SERVICE_PASSWORD'` | account-service |
| `wellsfargone.accounts.password is not set: export ACCOUNT_SERVICE_PASSWORD (see .env.example)` | payments-service |
| `<service> needs ACCOUNT_SERVICE_PASSWORD: run 'make .env' or export it (see .env.example)` | contract check, before starting anything |

**Fix locally:** run `make .env` (creates `.env` from `.env.example` with the local dev value), or
export the variable. `make` and the contract check load `.env`; for `java -jar` by hand, run
`set -a; . ./.env; set +a` first.

**Fix in CI:** add the repository secret `ACCOUNT_SERVICE_PASSWORD` (Settings, Secrets and
variables, Actions) with the value of `AUTH_PASSWORD` in `contracts/account-service/contract.env`.

## Wrong or missing JDK

| Message | Cause |
| --- | --- |
| `with-jdk.sh: no JDK 17 found (checked JAVA_HOME_17, ...)`, exit code 127 | The JDK from the service's `pom.xml` is not installed or not found |
| `with-jdk.sh: JAVA_HOME_11=... is not a JDK 11` | `JAVA_HOME_11` points at the wrong JDK |
| `UnsupportedClassVersionError` | The jar was started with a plain `java` of the wrong version |

**Confirm:** `./scripts/with-jdk.sh 17 java -version`.
**Fix:** `brew install openjdk@17` (or `@11`), or `export JAVA_HOME_17=/path/to/jdk-17`. Always
start services through `make run` or `scripts/with-jdk.sh`, never a bare `java`.

## Port already in use

**Message:** `Web server failed to start. Port 8081 was already in use.`

**Confirm:** `lsof -nP -iTCP:8081 -sTCP:LISTEN` shows the process holding the port, often an
earlier `make run` still running in another terminal.
**Fix:** stop that process, or pick another port:
`make run SERVICE=account-service ARGS=--server.port=9081`. Contract checks are not affected; they
pick free ports themselves.

## Build fails before the service starts

`make run`, `make build` and the contract check package the service first, and Spotless and
Checkstyle run in Maven's `validate` phase. Messages such as `The following files had format
violations` or `You have N Checkstyle violations` mean the code needs fixing before it can run:
see [ci-failure.md](ci-failure.md#formatting-or-checkstyle).
