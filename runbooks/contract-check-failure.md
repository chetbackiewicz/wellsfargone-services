# A contract check fails

**Symptoms:** `make contract SERVICE=<service>`, `make all` or the CI `Contract check` step prints
`FAIL NN-name` with a diff, or exits before replaying any request.

The full workflow, including how to read the diff and when re-recording is allowed, is in the
[contract-check skill](../.factory/skills/contract-check/SKILL.md). The short version:

1. **The script stops before replaying.**
   - `jq >= 1.7 is required` or `jq is required`: install jq 1.7 or newer (`brew install jq`).
   - `needs ACCOUNT_SERVICE_PASSWORD` or `exited during startup`: see
     [service-fails-to-start.md](service-fails-to-start.md).
   - `no contracts for '<service>'`: the service name is wrong; use the directory name under `contracts/`.
2. **`FAIL NN-name` with a diff.** `-` lines are the golden file, `+` lines are the live response.
   The code is wrong, not the contract. Find the change that altered the response (status, field,
   number or date format, error body) and fix it.
3. **Only payments-service fails, with 503s.** account-service failed inside the check. Read the
   account-service lines above the failure and see
   [payments-account-lookup-503.md](payments-account-lookup-503.md).
4. **Passes locally, fails in CI.** Compare JDKs (`pom.xml` `<java.version>`, CI uses Temurin) and
   check that the `ACCOUNT_SERVICE_PASSWORD` secret exists in the repository settings.

Never edit a golden file or run `RECORD=1` to make a check pass. Golden files change only for a
reviewed, intentional API change, with the reason in the commit message.
