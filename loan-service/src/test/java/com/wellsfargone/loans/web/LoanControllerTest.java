package com.wellsfargone.loans.web;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wellsfargone.loans.domain.Loan;
import com.wellsfargone.loans.domain.LoanStatus;
import com.wellsfargone.loans.domain.Repayment;
import com.wellsfargone.loans.service.InvalidLoanStateException;
import com.wellsfargone.loans.service.LoanNotFoundException;
import com.wellsfargone.loans.service.LoanService;
import com.wellsfargone.loans.service.RepaymentRejectedException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(LoanController.class)
class LoanControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private LoanService loanService;

    private Loan loan() {
        Loan loan = new Loan();
        ReflectionTestUtils.setField(loan, "id", 6L);
        ReflectionTestUtils.setField(loan, "createdAt", Instant.parse("2024-06-01T10:15:30Z"));
        loan.setAccountId(1L);
        loan.setPrincipal(new BigDecimal("15000"));
        loan.setAnnualRatePercent(new BigDecimal("6.50"));
        loan.setTermMonths(48);
        loan.setStatus(LoanStatus.APPROVED);
        loan.setOutstandingBalance(new BigDecimal("14999.5"));
        return loan;
    }

    @Test
    void moneyIsWrittenAsTwoDecimalStringsAndDatesAsIso8601() throws Exception {
        when(loanService.get(6L)).thenReturn(loan());

        mockMvc.perform(get("/api/loans/6"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.principal").value("15000.00"))
                .andExpect(jsonPath("$.outstandingBalance").value("14999.50"))
                .andExpect(jsonPath("$.createdAt").value("2024-06-01T10:15:30Z"));
    }

    @Test
    void applyReturns201WithLocation() throws Exception {
        when(loanService.apply(any())).thenReturn(loan());

        mockMvc.perform(
                        post("/api/loans")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"accountId\":1,\"principal\":\"15000.00\",\"annualRatePercent\":6.5,\"termMonths\":48}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/loans/6"));
    }

    @Test
    void applyRejectsInvalidBody() throws Exception {
        mockMvc.perform(
                        post("/api/loans")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"accountId\":1,\"principal\":\"100.00\",\"annualRatePercent\":6.5,\"termMonths\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.principal").exists())
                .andExpect(jsonPath("$.fieldErrors.termMonths").exists());
    }

    @Test
    void unknownLoanIs404() throws Exception {
        when(loanService.get(99L)).thenThrow(new LoanNotFoundException(99L));

        mockMvc.perform(get("/api/loans/99")).andExpect(status().isNotFound());
    }

    @Test
    void listRequiresAccountId() throws Exception {
        mockMvc.perform(get("/api/loans")).andExpect(status().isBadRequest());

        when(loanService.listByAccount(1L)).thenReturn(List.of(loan()));
        mockMvc.perform(get("/api/loans").param("accountId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(6));
    }

    @Test
    void repaymentUsesIsoDateAndMoneyString() throws Exception {
        Repayment repayment = new Repayment();
        ReflectionTestUtils.setField(repayment, "id", 5L);
        repayment.setLoanId(6L);
        repayment.setAmount(new BigDecimal("500"));
        repayment.setPaidOn(LocalDate.of(2024, 6, 15));
        repayment.setBalanceAfter(new BigDecimal("14499.5"));
        when(loanService.recordRepayment(any(), any())).thenReturn(repayment);

        mockMvc.perform(
                        post("/api/loans/6/repayments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amount\":\"500.00\",\"paidOn\":\"2024-06-15\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("500.00"))
                .andExpect(jsonPath("$.paidOn").value("2024-06-15"))
                .andExpect(jsonPath("$.balanceAfter").value("14499.50"));
    }

    @Test
    void repaymentOverBalanceIs422WithContractReasonPhraseAndFieldOrder() throws Exception {
        when(loanService.recordRepayment(any(), any()))
                .thenThrow(new RepaymentRejectedException("Repayment exceeds outstanding balance"));

        mockMvc.perform(
                        post("/api/loans/1/repayments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amount\":\"500.00\",\"paidOn\":\"2024-06-15\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("Unprocessable Entity"))
                .andExpect(
                        content()
                                .string(
                                        startsWith(
                                                "{\"status\":422,\"message\":\"Repayment exceeds outstanding balance\",\"error\":")));
    }

    @Test
    void repaymentOnUnapprovedLoanIsConflict() throws Exception {
        when(loanService.recordRepayment(any(), any()))
                .thenThrow(new InvalidLoanStateException(4L, LoanStatus.PENDING_REVIEW));

        mockMvc.perform(
                        post("/api/loans/4/repayments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amount\":\"500.00\",\"paidOn\":\"2024-06-15\"}"))
                .andExpect(status().isConflict());
    }
}
