package com.wellsfargone.payments.service;

import com.wellsfargone.payments.client.AccountClient;
import com.wellsfargone.payments.client.AccountView;
import com.wellsfargone.payments.config.PaymentLimitProperties;
import com.wellsfargone.payments.domain.Payment;
import com.wellsfargone.payments.domain.PaymentStatus;
import com.wellsfargone.payments.repository.PaymentRepository;
import com.wellsfargone.payments.web.CreatePaymentRequest;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final AccountClient accountClient;
    private final PaymentLimitProperties limits;

    public PaymentService(
            PaymentRepository payments,
            AccountClient accountClient,
            PaymentLimitProperties limits) {
        this.payments = payments;
        this.accountClient = accountClient;
        this.limits = limits;
    }

    public Payment create(CreatePaymentRequest request) {
        if (request.getAmount().compareTo(limits.getMaxAmount()) > 0) {
            throw new PaymentRejectedException(
                    "Amount exceeds the single payment limit of " + limits.getMaxAmount());
        }
        AccountView account = accountClient.getAccount(request.getAccountId());
        if (!"ACTIVE".equals(account.getStatus())) {
            throw new PaymentRejectedException(
                    "Account "
                            + account.getId()
                            + " is "
                            + account.getStatus()
                            + "; payments require an ACTIVE account");
        }
        Payment payment = new Payment();
        payment.setAccountId(request.getAccountId());
        payment.setAmount(request.getAmount());
        payment.setCurrency(request.getCurrency());
        payment.setPayee(request.getPayee().trim());
        payment.setStatus(PaymentStatus.PENDING);
        return payments.save(payment);
    }

    @Transactional(readOnly = true)
    public Payment get(Long id) {
        return payments.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<Payment> list(Long accountId) {
        return accountId == null
                ? payments.findAllByOrderById()
                : payments.findByAccountIdOrderById(accountId);
    }

    @Transactional
    public Payment release(Long id) {
        Payment payment = get(id);
        if (payment.getStatus() == PaymentStatus.RELEASED) {
            throw new InvalidPaymentStateException(id, payment.getStatus(), "released");
        }
        payment.setStatus(PaymentStatus.RELEASED);
        return payment;
    }

    @Transactional
    public Payment hold(Long id, String reason) {
        Payment payment = get(id);
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new InvalidPaymentStateException(
                    id, payment.getStatus(), "held for fraud review");
        }
        payment.setStatus(PaymentStatus.HELD);
        payment.setHoldReason(reason);
        return payment;
    }
}
