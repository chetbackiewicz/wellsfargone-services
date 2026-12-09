package com.wellsfargone.accounts.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wellsfargone.accounts.domain.Account;
import com.wellsfargone.accounts.domain.AccountStatus;
import com.wellsfargone.accounts.domain.AccountType;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

@DataJpaTest
class AccountRepositoryTest {

    @Autowired
    private AccountRepository repository;

    private static List<String> holders(List<Account> accounts) {
        return accounts.stream().map(Account::getHolderName).collect(Collectors.toList());
    }

    @Test
    void seededAccountsAreListedInIdOrder() {
        List<Account> accounts = repository.findAllByOrderById();

        assertEquals(20, accounts.size());
        assertEquals("WF0000000001", accounts.get(0).getAccountNumber());
        assertEquals("WF0000000020", accounts.get(19).getAccountNumber());
        for (int i = 1; i < accounts.size(); i++) {
            assertTrue(accounts.get(i - 1).getId() < accounts.get(i).getId());
        }
    }

    @Test
    void holderSearchIsCaseInsensitivePartialMatchInIdOrder() {
        List<Account> matches = repository.findByHolderNameContainingIgnoreCaseOrderById("SMI");

        assertEquals(List.of("Margaret Smith", "Daniel Smith"), holders(matches));
    }

    @Test
    void holderSearchWithoutMatchIsEmpty() {
        assertTrue(repository.findByHolderNameContainingIgnoreCaseOrderById("Nobody").isEmpty());
    }

    @Test
    void seededStatusesAndBalancesAreLoaded() {
        Account frozen = repository.findById(7L).orElseThrow();

        assertEquals("Barbara Wilson", frozen.getHolderName());
        assertEquals(AccountStatus.FROZEN, frozen.getStatus());
        assertEquals(AccountType.CHECKING, frozen.getType());
        assertEquals(0, new BigDecimal("2310.60").compareTo(frozen.getBalance()));
        assertNotNull(frozen.getCreatedAt());
    }

    @Test
    void savingAssignsNextIdAndCreatedAt() {
        Account account = new Account();
        account.setHolderName("Grace Hopper");
        account.setType(AccountType.SAVINGS);
        account.setStatus(AccountStatus.ACTIVE);
        account.setBalance(new BigDecimal("2500.00"));

        Account saved = repository.saveAndFlush(account);

        assertEquals(21L, saved.getId());
        assertNotNull(saved.getCreatedAt());
        assertEquals(21, repository.findAllByOrderById().size());
    }
}
