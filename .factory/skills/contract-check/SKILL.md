---
name: contract-check
description: Verify that a service still matches its golden API contracts in contracts/<service>/, and handle a failing contract check without editing golden files. Use after any change to account-service, payments-service or loan-service, before committing, or when `make contract` or the CI contract step prints FAIL.
---

# Contract check

The golden request/response pairs under `contracts/<service>/` define each service's API behavior.
A change is only done when the contract check for every touched service passes. Never edit or
re-record a golden file to make a check pass.

## 1. Run the check

From the repo root, for each service you changed:

```sh
make contract SERVICE=account-service
make contract SERVICE=payments-service   # also builds and starts a real account-service
make contract SERVICE=loan-service
```

The script (`scripts/contract-check.sh`) builds the service with tests skipped, starts it on a free
port with a fresh H2 database, replays `NN-*.request.json` in filename order and diffs each response
against `NN-*.response.json`. It needs `jq` 1.7+, `curl`, `python3` and the JDK from the service's
`pom.xml` (resolved by `scripts/with-jdk.sh`). It loads `ACCOUNT_SERVICE_PASSWORD` from `.env`, which
`make` creates from `.env.example` on first use.

A clean run ends with `==> <service>: N/N contracts matched` and exit code 0.

## 2. Read a failure

Each failing pair prints `FAIL NN-name` and a unified diff:

- lines starting with `-` are the golden file (expected),
- lines starting with `+` are what the service returned (actual).

Both sides are normalized first (`scripts/normalize.jq`): numeric `id` values and ISO-8601
`timestamp`, `createdAt` and `updatedAt` strings are ignored, and field order does not matter.
Everything else must match exactly.

If the service never started, the script prints `<service> exited during startup` with the log
tail. Follow `runbooks/service-fails-to-start.md` instead.

## 3. Fix the code, not the contract

Find what changed in the response and trace it to the code. Common causes:

| Diff shows | Usual cause |
| --- | --- |
| `"amount": "150.00"` became `150.0` or `150` | Jackson config or the loan-service `MoneySerializer` changed |
| Date became an array or epoch number | `write-dates-as-timestamps` or a Jackson module changed |
| New or missing field | Entity or DTO changed, `@JsonInclude` changed, or a Spring/Jackson upgrade |
| Error body shape changed | `ApiExceptionHandler` or `ApiError` changed, or Spring's default error page took over |
| `status` 401/403 instead of 200 | account-service security config changed, or the password in `.env` does not match `AUTH_PASSWORD` in `contracts/account-service/contract.env` |
| 404 on `GET /api/payments/` | Trailing-slash matching was lost (Boot 3 default); it is a supported call |
| 503 in payments-service | account-service unreachable, see `runbooks/payments-account-lookup-503.md` |

After the fix, rerun the check for that service, then run `make all` before committing.

## 4. Intentional API changes only

Re-recording is allowed only when the API change is intentional and reviewed:

1. Change the code. Add a new `NN-name.request.json` if the change adds a call.
2. Run `RECORD=1 scripts/contract-check.sh <service>`. It rewrites every golden file for that
   service from the live responses.
3. Run `git diff contracts/` and read every changed line. Only the intended changes may appear.
   Revert anything else with `git checkout -- contracts/<service>/<file>`.
4. State the reason for each golden-file change in the commit message and in `MIGRATION_NOTES.md`.

Never add Actuator endpoints to the contracts. They are operational, not API.
