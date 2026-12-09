package com.wellsfargone.payments.client;

import com.wellsfargone.payments.service.AccountNotFoundException;
import com.wellsfargone.payments.service.AccountServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Component
public class AccountClient {

    private static final Logger log = LoggerFactory.getLogger(AccountClient.class);

    private final RestTemplate restTemplate;

    public AccountClient(RestTemplate accountRestTemplate) {
        this.restTemplate = accountRestTemplate;
    }

    public AccountView getAccount(Long accountId) {
        try {
            AccountView account =
                    restTemplate.getForObject("/api/accounts/{id}", AccountView.class, accountId);
            if (account == null) {
                throw new AccountServiceUnavailableException();
            }
            return account;
        } catch (HttpClientErrorException.NotFound e) {
            throw new AccountNotFoundException(accountId);
        } catch (RestClientException e) {
            log.error("account-service lookup failed for account {}", accountId, e);
            throw new AccountServiceUnavailableException();
        }
    }
}
