package com.wellsfargone.loans.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wellsfargone.loans.domain.Loan;
import com.wellsfargone.loans.domain.LoanStatus;
import com.wellsfargone.loans.web.CreateLoanRequest;
import com.wellsfargone.loans.web.RepaymentRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
class LoanServiceTest {

    @Autowired private LoanService loanService;

    @MockitoBean private CreditPolicy creditPolicy;

    private CreateLoanRequest application(long accountId, String principal) {
        CreateLoanRequest request = new CreateLoanRequest();
        request.setAccountId(accountId);
        request.setPrincipal(new BigDecimal(principal));
        request.setAnnualRatePercent(new BigDecimal("7.25"));
        request.setTermMonths(36);
        return request;
    }

    private RepaymentRequest repayment(String amount) {
        RepaymentRequest request = new RepaymentRequest();
        request.setAmount(new BigDecimal(amount));
        request.setPaidOn(LocalDate.of(2024, 7, 1));
        return request;
    }

    @Test
    void creditPolicyDecisionDrivesInitialStatus() {
        when(creditPolicy.decide(eq(50L), any())).thenReturn(LoanStatus.REJECTED);

        Loan loan = loanService.apply(application(50L, "5000.00"));

        assertEquals(LoanStatus.REJECTED, loan.getStatus());
        verify(creditPolicy).decide(50L, new BigDecimal("5000.00"));
    }

    @Test
    void rejectedLoanDoesNotAcceptRepayments() {
        when(creditPolicy.decide(any(), any())).thenReturn(LoanStatus.REJECTED);
        Loan loan = loanService.apply(application(51L, "5000.00"));

        assertThrows(
                InvalidLoanStateException.class,
                () -> loanService.recordRepayment(loan.getId(), repayment("100.00")));
    }

    @Test
    void repaymentLargerThanBalanceIsRejected() {
        when(creditPolicy.decide(any(), any())).thenReturn(LoanStatus.APPROVED);
        Loan loan = loanService.apply(application(53L, "1000.00"));

        assertThrows(
                RepaymentRejectedException.class,
                () -> loanService.recordRepayment(loan.getId(), repayment("1000.01")));
    }

    @Test
    void finalRepaymentPaysTheLoanOff() {
        when(creditPolicy.decide(any(), any())).thenReturn(LoanStatus.APPROVED);
        Loan loan = loanService.apply(application(52L, "1000.00"));

        loanService.recordRepayment(loan.getId(), repayment("400.00"));
        loanService.recordRepayment(loan.getId(), repayment("600.00"));

        Loan reloaded = loanService.get(loan.getId());
        assertEquals(LoanStatus.PAID_OFF, reloaded.getStatus());
        assertEquals(0, reloaded.getOutstandingBalance().signum());
        assertThrows(
                InvalidLoanStateException.class,
                () -> loanService.recordRepayment(loan.getId(), repayment("0.01")));
    }
}
