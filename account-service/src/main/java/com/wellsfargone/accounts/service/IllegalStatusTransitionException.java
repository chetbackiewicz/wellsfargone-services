package com.wellsfargone.accounts.service;

import com.wellsfargone.accounts.domain.AccountStatus;

public class IllegalStatusTransitionException extends RuntimeException {

    public IllegalStatusTransitionException(Long id, AccountStatus from, AccountStatus to) {
        super("Account " + id + " cannot move from " + from + " to " + to);
    }
}
