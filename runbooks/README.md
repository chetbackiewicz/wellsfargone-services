# Runbooks

Step-by-step fixes for the problems these services and their CI run into most often. Each runbook
lists the symptoms, how to confirm the cause, and the fix. Start from the symptom you see.

| Symptom | Runbook |
| --- | --- |
| A service exits at startup, or `make run` or a contract check says it exited during startup | [service-fails-to-start.md](service-fails-to-start.md) |
| payments-service answers 503 `Account lookup is temporarily unavailable` | [payments-account-lookup-503.md](payments-account-lookup-503.md) |
| `make contract` or the CI contract step prints `FAIL` | [contract-check-failure.md](contract-check-failure.md) |
| A GitHub Actions job fails (tests, coverage, style, gitleaks, CodeQL, agents-md) | [ci-failure.md](ci-failure.md) |

The services are not deployed anywhere yet, so these runbooks cover local runs and CI. There are no
production dashboards or alerts to check. When you fix a problem that is likely to happen again, add
a runbook here and link it from this table.
