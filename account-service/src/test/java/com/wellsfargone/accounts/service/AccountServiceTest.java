package com.wellsfargone.accounts.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.wellsfargone.accounts.domain.Account;
import com.wellsfargone.accounts.domain.AccountStatus;
import com.wellsfargone.accounts.repository.AccountRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock private AccountRepository repository;

    @InjectMocks private AccountService service;

    @Test
    void closedAccountCannotBeReactivated() {
        Account closed = new Account();
        closed.setStatus(AccountStatus.CLOSED);
        when(repository.findById(9L)).thenReturn(Optional.of(closed));

        assertThrows(
                IllegalStatusTransitionException.class,
                () -> service.updateStatus(9L, AccountStatus.ACTIVE));
        assertEquals(AccountStatus.CLOSED, closed.getStatus());
    }
}
