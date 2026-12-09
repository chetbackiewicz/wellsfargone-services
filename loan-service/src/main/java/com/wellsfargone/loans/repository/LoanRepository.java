package com.wellsfargone.loans.repository;

import com.wellsfargone.loans.domain.Loan;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanRepository extends JpaRepository<Loan, Long> {

    List<Loan> findByAccountIdOrderById(Long accountId);
}
