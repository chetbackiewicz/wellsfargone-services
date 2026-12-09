package com.wellsfargone.loans.service;

public class RepaymentRejectedException extends RuntimeException {

    public RepaymentRejectedException(String message) {
        super(message);
    }
}
