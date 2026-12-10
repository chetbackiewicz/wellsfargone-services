package com.wellsfargone.loans.service;

import com.wellsfargone.loans.domain.Loan;
import com.wellsfargone.loans.domain.LoanStatus;
import com.wellsfargone.loans.domain.Repayment;
import com.wellsfargone.loans.repository.LoanRepository;
import com.wellsfargone.loans.repository.RepaymentRepository;
import com.wellsfargone.loans.web.CreateLoanRequest;
import com.wellsfargone.loans.web.RepaymentRequest;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class LoanService {

    private final LoanRepository loans;
    private final RepaymentRepository repayments;
    private final CreditPolicy creditPolicy;

    public LoanService(
            LoanRepository loans, RepaymentRepository repayments, CreditPolicy creditPolicy) {
        this.loans = loans;
        this.repayments = repayments;
        this.creditPolicy = creditPolicy;
    }

    @Transactional
    public Loan apply(CreateLoanRequest request) {
        Loan loan = new Loan();
        loan.setAccountId(request.getAccountId());
        loan.setPrincipal(request.getPrincipal());
        loan.setAnnualRatePercent(request.getAnnualRatePercent());
        loan.setTermMonths(request.getTermMonths());
        loan.setOutstandingBalance(request.getPrincipal());
        loan.setStatus(creditPolicy.decide(request.getAccountId(), request.getPrincipal()));
        return loans.save(loan);
    }

    public Loan get(Long id) {
        return loans.findById(id).orElseThrow(() -> new LoanNotFoundException(id));
    }

    public List<Loan> listByAccount(Long accountId) {
        return loans.findByAccountIdOrderById(accountId);
    }

    @Transactional
    public Repayment recordRepayment(Long loanId, RepaymentRequest request) {
        Loan loan = get(loanId);
        if (loan.getStatus() != LoanStatus.APPROVED) {
            throw new InvalidLoanStateException(loanId, loan.getStatus());
        }
        if (request.getAmount().compareTo(loan.getOutstandingBalance()) > 0) {
            throw new RepaymentRejectedException(
                    "Repayment exceeds outstanding balance of "
                            + loan.getOutstandingBalance().toPlainString());
        }
        BigDecimal remaining = loan.getOutstandingBalance().subtract(request.getAmount());
        loan.setOutstandingBalance(remaining);
        if (remaining.signum() == 0) {
            loan.setStatus(LoanStatus.PAID_OFF);
        }
        Repayment repayment = new Repayment();
        repayment.setLoanId(loanId);
        repayment.setAmount(request.getAmount());
        repayment.setPaidOn(request.getPaidOn());
        repayment.setBalanceAfter(remaining);
        return repayments.save(repayment);
    }
}
