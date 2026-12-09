package com.wellsfargone.loans.web;

import com.wellsfargone.loans.domain.Loan;
import com.wellsfargone.loans.domain.Repayment;
import com.wellsfargone.loans.service.LoanService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/loans")
public class LoanController {

    private final LoanService loanService;

    public LoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @PostMapping
    public ResponseEntity<Loan> apply(@Valid @RequestBody CreateLoanRequest request) {
        Loan loan = loanService.apply(request);
        return ResponseEntity.created(URI.create("/api/loans/" + loan.getId())).body(loan);
    }

    @GetMapping("/{id}")
    public Loan get(@PathVariable Long id) {
        return loanService.get(id);
    }

    @GetMapping
    public List<Loan> listByAccount(@RequestParam Long accountId) {
        return loanService.listByAccount(accountId);
    }

    @PostMapping("/{id}/repayments")
    public ResponseEntity<Repayment> recordRepayment(
            @PathVariable Long id, @Valid @RequestBody RepaymentRequest request) {
        Repayment repayment = loanService.recordRepayment(id, request);
        return ResponseEntity.created(
                        URI.create("/api/loans/" + id + "/repayments/" + repayment.getId()))
                .body(repayment);
    }
}
