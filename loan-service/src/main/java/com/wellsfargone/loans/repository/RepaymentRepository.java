package com.wellsfargone.loans.repository;

import com.wellsfargone.loans.domain.Repayment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RepaymentRepository extends JpaRepository<Repayment, Long> {
}
