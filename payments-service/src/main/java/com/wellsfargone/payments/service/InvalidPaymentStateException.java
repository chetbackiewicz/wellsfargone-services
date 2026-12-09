package com.wellsfargone.payments.service;

import com.wellsfargone.payments.domain.PaymentStatus;

public class InvalidPaymentStateException extends RuntimeException {

    public InvalidPaymentStateException(Long id, PaymentStatus current, String action) {
        super("Payment " + id + " is " + current + " and cannot be " + action);
    }
}
