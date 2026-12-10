package com.wellsfargone.payments.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wellsfargone.payments.domain.Payment;
import com.wellsfargone.payments.domain.PaymentStatus;
import com.wellsfargone.payments.service.AccountNotFoundException;
import com.wellsfargone.payments.service.InvalidPaymentStateException;
import com.wellsfargone.payments.service.PaymentNotFoundException;
import com.wellsfargone.payments.service.PaymentService;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PaymentController.class)
class PaymentControllerTest {

    private static final String VALID_BODY =
            "{\"accountId\":1,\"amount\":250.00,\"currency\":\"USD\",\"payee\":\"Con Edison\"}";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private PaymentService paymentService;

    private Payment payment(long id, PaymentStatus status) {
        Payment p = new Payment();
        ReflectionTestUtils.setField(p, "id", id);
        p.setAccountId(1L);
        p.setAmount(new BigDecimal("250.00"));
        p.setCurrency("USD");
        p.setPayee("Con Edison");
        p.setStatus(status);
        return p;
    }

    @Test
    void listWithTrailingSlashIsServed() throws Exception {
        when(paymentService.list(null)).thenReturn(List.of(payment(1, PaymentStatus.RELEASED)));

        mockMvc.perform(get("/api/payments/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    void listWithoutTrailingSlashFiltersByAccount() throws Exception {
        when(paymentService.list(7L)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/payments").param("accountId", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void getReturnsPayment() throws Exception {
        when(paymentService.get(3L)).thenReturn(payment(3, PaymentStatus.PENDING));

        mockMvc.perform(get("/api/payments/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(250.00));
    }

    @Test
    void getUnknownPaymentIs404() throws Exception {
        when(paymentService.get(99L)).thenThrow(new PaymentNotFoundException(99L));

        mockMvc.perform(get("/api/payments/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Payment 99 not found"));
    }

    @Test
    void createReturns201WithLocation() throws Exception {
        when(paymentService.create(any())).thenReturn(payment(31, PaymentStatus.PENDING));

        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/payments/31"));
    }

    @Test
    void createRejectsInvalidBody() throws Exception {
        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"accountId\":1,\"amount\":-5,\"currency\":\"usd\",\"payee\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.amount").exists())
                .andExpect(jsonPath("$.fieldErrors.currency").exists())
                .andExpect(jsonPath("$.fieldErrors.payee").exists());
    }

    @Test
    void createForUnknownAccountIs404() throws Exception {
        when(paymentService.create(any())).thenThrow(new AccountNotFoundException(1L));

        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(VALID_BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void holdRequiresReason() throws Exception {
        mockMvc.perform(
                        post("/api/payments/2/hold")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void holdAndReleaseReturnUpdatedPayment() throws Exception {
        when(paymentService.hold(eq(2L), eq("velocity check")))
                .thenReturn(payment(2, PaymentStatus.HELD));
        when(paymentService.release(2L)).thenReturn(payment(2, PaymentStatus.RELEASED));

        mockMvc.perform(
                        post("/api/payments/2/hold")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"velocity check\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HELD"));
        mockMvc.perform(post("/api/payments/2/release"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));
    }

    @Test
    void releasingTwiceIsAConflict() throws Exception {
        when(paymentService.release(1L))
                .thenThrow(
                        new InvalidPaymentStateException(1L, PaymentStatus.RELEASED, "released"));

        mockMvc.perform(post("/api/payments/1/release")).andExpect(status().isConflict());
    }
}
