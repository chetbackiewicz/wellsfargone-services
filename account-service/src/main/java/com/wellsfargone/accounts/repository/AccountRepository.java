package com.wellsfargone.accounts.repository;

import com.wellsfargone.accounts.domain.Account;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findAllByOrderById();

    List<Account> findByHolderNameContainingIgnoreCaseOrderById(String holderName);
}
