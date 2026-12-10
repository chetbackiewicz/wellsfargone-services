# payments-service returns 503 on account lookups

**Symptoms:** `POST /api/payments` answers HTTP 503 with
`"message": "Account lookup is temporarily unavailable"`, and the payments-service log shows
`account-service lookup failed for account <id>` followed by a stack trace.

Creating a payment is the only call that checks the account in account-service, so get, list,
hold and release keep working while this happens. payments-service has no circuit breaker or
retry: every create calls account-service again, so nothing needs resetting once account-service
is back.

## Causes

`AccountClient` turns any error from account-service other than 404 into this 503. A 404 from
account-service becomes a 404 `Account ... not found` instead.

1. account-service is not running, or not ready yet.
2. payments-service points at the wrong address. `wellsfargone.accounts.base-url` defaults to
   `http://localhost:8081`.
3. The two services use different `ACCOUNT_SERVICE_PASSWORD` values, so account-service answers 401.
4. account-service is too slow: the connect timeout is 2s and the read timeout is 5s
   (`payments-service/src/main/resources/application.yml`).

## Diagnose

```sh
curl -s localhost:8081/actuator/health          # expect {"status":"UP",...}
set -a; . ./.env; set +a
curl -s -o /dev/null -w '%{http_code}\n' -u "wf-service:$ACCOUNT_SERVICE_PASSWORD" localhost:8081/api/accounts/1
```

- Health fails or the connection is refused: cause 1 or 2.
- The second call prints `401`: cause 3. Both services must be started with the same value.
- The second call prints `200`: check the `base-url` payments-service was started with (for
  example an `ARGS=--wellsfargone.accounts.base-url=...` override) and the log for a timeout.

## Fix

- Start account-service: `make run SERVICE=account-service` in another terminal, wait for health UP.
- Align the password: both services read `ACCOUNT_SERVICE_PASSWORD` from `.env` (or the exported
  variable). Fix the value, then restart both services.
- In the contract check this cannot happen through a wrong address: the script starts its own
  account-service and passes its URL to payments-service.
