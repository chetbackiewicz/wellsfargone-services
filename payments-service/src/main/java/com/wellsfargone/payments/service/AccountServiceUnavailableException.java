package com.wellsfargone.payments.service;

public class AccountServiceUnavailableException extends RuntimeException {

    public AccountServiceUnavailableException() {
        super("Account lookup is temporarily unavailable");
    }
}
