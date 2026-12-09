package com.wellsfargone.loans.service;

import com.wellsfargone.loans.domain.LoanStatus;

public class InvalidLoanStateException extends RuntimeException {

    public InvalidLoanStateException(Long id, LoanStatus status) {
        super("Loan " + id + " is " + status + " and does not accept repayments");
    }
}
