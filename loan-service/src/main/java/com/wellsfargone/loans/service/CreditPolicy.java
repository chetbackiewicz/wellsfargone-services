package com.wellsfargone.loans.service;

import com.wellsfargone.loans.domain.LoanStatus;
import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CreditPolicy {

    private final BigDecimal autoApproveLimit;
    private final BigDecimal manualReviewLimit;

    public CreditPolicy(
            @Value("${wellsfargone.loans.auto-approve-limit}") BigDecimal autoApproveLimit,
            @Value("${wellsfargone.loans.manual-review-limit}") BigDecimal manualReviewLimit) {
        this.autoApproveLimit = autoApproveLimit;
        this.manualReviewLimit = manualReviewLimit;
    }

    public LoanStatus decide(Long accountId, BigDecimal principal) {
        if (principal.compareTo(autoApproveLimit) <= 0) {
            return LoanStatus.APPROVED;
        }
        return principal.compareTo(manualReviewLimit) <= 0
                ? LoanStatus.PENDING_REVIEW
                : LoanStatus.REJECTED;
    }
}
