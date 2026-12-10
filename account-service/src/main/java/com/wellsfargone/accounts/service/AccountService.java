package com.wellsfargone.accounts.service;

import com.wellsfargone.accounts.domain.Account;
import com.wellsfargone.accounts.domain.AccountStatus;
import com.wellsfargone.accounts.repository.AccountRepository;
import com.wellsfargone.accounts.web.OpenAccountRequest;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AccountService {

    private final AccountRepository accounts;

    public AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public List<Account> list() {
        return accounts.findAllByOrderById();
    }

    public Account get(Long id) {
        return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
    }

    public List<Account> searchByHolder(String holder) {
        return accounts.findByHolderNameContainingIgnoreCaseOrderById(holder.trim());
    }

    @Transactional
    public Account open(OpenAccountRequest request) {
        Account account = new Account();
        account.setHolderName(request.getHolderName().trim());
        account.setType(request.getType());
        account.setStatus(AccountStatus.ACTIVE);
        account.setBalance(
                request.getInitialDeposit() != null
                        ? request.getInitialDeposit()
                        : BigDecimal.ZERO);
        Account saved = accounts.save(account);
        saved.setAccountNumber(String.format("WF%010d", saved.getId()));
        return saved;
    }

    @Transactional
    public Account updateStatus(Long id, AccountStatus target) {
        Account account = get(id);
        if (account.getStatus() == AccountStatus.CLOSED && target != AccountStatus.CLOSED) {
            throw new IllegalStatusTransitionException(id, account.getStatus(), target);
        }
        account.setStatus(target);
        return account;
    }
}
