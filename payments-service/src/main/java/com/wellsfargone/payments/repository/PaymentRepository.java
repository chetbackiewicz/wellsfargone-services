package com.wellsfargone.payments.repository;

import com.wellsfargone.payments.domain.Payment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findAllByOrderById();

    List<Payment> findByAccountIdOrderById(Long accountId);
}
