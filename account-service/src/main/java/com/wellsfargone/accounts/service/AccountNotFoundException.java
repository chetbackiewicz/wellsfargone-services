package com.wellsfargone.accounts.service;

public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException(Long id) {
        super("Account " + id + " not found");
    }
}
