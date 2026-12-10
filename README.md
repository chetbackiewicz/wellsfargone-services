# Wells Fargone Services

Wells Fargone is a retail bank with 60 production Java services like the three in this repo. They
were built over a decade by teams that have since moved on, they run on Spring Boot and JDK
versions that are past open-source support, and nobody dares touch them without a safety net. This
repo is a small, realistic stand-in for that estate: three independent Maven projects, plus golden
request/response contracts that pin down exactly how each API behaves today.

| Service | Stack | Port | What it does |
| --- | --- | --- | --- |
| `account-service` | Spring Boot 2.7.18, Java 11 | 8081 | Deposit account master (`/api/accounts`), HTTP Basic |
| `payments-service` | Spring Boot 2.7.18, Java 11 | 8082 | Payment initiation, release and fraud hold (`/api/payments`) |
| `loan-service` | Spring Boot 3.5.16, Java 21 | 8083 | Loan applications and repayments (`/api/loans`) |

## Quick start

```sh
make all                              # build, test and contract-check every service
make test SERVICE=loan-service        # one service
make contract SERVICE=payments-service
make setup-hooks                      # once per clone: pre-commit formatting check
make run SERVICE=loan-service         # build and run one service on its port (Ctrl-C to stop)
```

The first `make` run creates a gitignored `.env` from `.env.example` with the local dev password the
services need. Health: `GET /actuator/health` on each port. payments-service needs account-service
running for `POST /api/payments`. Runbooks for common failures are in [runbooks/](runbooks/README.md).

Requirements: GNU make, `curl`, `jq` 1.7+, `python3`, and JDK 11, 17 and 21. Each service ships a Maven
wrapper (`mvnw`, Maven 3.9.16), so Maven itself is downloaded on first use. See
[AGENTS.md](AGENTS.md) for how the JDKs are located and for the contract rules.
