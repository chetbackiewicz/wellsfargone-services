package com.wellsfargone.payments.web;

import com.wellsfargone.payments.domain.Payment;
import com.wellsfargone.payments.service.PaymentService;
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
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping({"", "/"})
    public List<Payment> list(@RequestParam(required = false) Long accountId) {
        return paymentService.list(accountId);
    }

    @GetMapping("/{id}")
    public Payment get(@PathVariable Long id) {
        return paymentService.get(id);
    }

    @PostMapping
    public ResponseEntity<Payment> create(@Valid @RequestBody CreatePaymentRequest request) {
        Payment created = paymentService.create(request);
        return ResponseEntity.created(URI.create("/api/payments/" + created.getId())).body(created);
    }

    @PostMapping("/{id}/release")
    public Payment release(@PathVariable Long id) {
        return paymentService.release(id);
    }

    @PostMapping("/{id}/hold")
    public Payment hold(@PathVariable Long id, @Valid @RequestBody HoldRequest request) {
        return paymentService.hold(id, request.getReason());
    }
}
