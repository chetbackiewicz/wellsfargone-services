package com.wellsfargone.accounts.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wellsfargone.accounts.config.SecurityConfig;
import com.wellsfargone.accounts.domain.Account;
import com.wellsfargone.accounts.domain.AccountStatus;
import com.wellsfargone.accounts.domain.AccountType;
import com.wellsfargone.accounts.service.AccountNotFoundException;
import com.wellsfargone.accounts.service.AccountService;
import com.wellsfargone.accounts.service.IllegalStatusTransitionException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(AccountController.class)
@Import(SecurityConfig.class)
@TestPropertySource(
        properties = {
            "wellsfargone.security.username=test-user",
            "wellsfargone.security.password=test-pass"
        })
class AccountControllerTest {

    private static final String AUTH = basic("test-user", "test-pass");

    @Autowired private MockMvc mockMvc;

    @MockitoBean private AccountService accountService;

    private static String basic(String user, String password) {
        return "Basic "
                + Base64.getEncoder()
                        .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, AUTH);
    }

    private static Account account(long id, String holder, AccountStatus status) {
        Account account = new Account();
        ReflectionTestUtils.setField(account, "id", id);
        account.setAccountNumber(String.format("WF%010d", id));
        account.setHolderName(holder);
        account.setType(AccountType.CHECKING);
        account.setStatus(status);
        account.setBalance(new BigDecimal("100.00"));
        return account;
    }

    @Test
    void requestWithoutCredentialsIs401() throws Exception {
        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(""));
        verifyNoInteractions(accountService);
    }

    @Test
    void requestWithWrongPasswordIs401() throws Exception {
        mockMvc.perform(
                        get("/api/accounts")
                                .header(HttpHeaders.AUTHORIZATION, basic("test-user", "wrong")))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(accountService);
    }

    @Test
    void basicChallengeKeepsTheBoot27Header() throws Exception {
        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(
                        header().stringValues(
                                        HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"Realm\""));
        mockMvc.perform(
                        get("/api/accounts")
                                .header(HttpHeaders.AUTHORIZATION, basic("test-user", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"Realm\""));
        mockMvc.perform(get("/api/accounts").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void writeWithoutCredentialsIs401() throws Exception {
        mockMvc.perform(
                        post("/api/accounts")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"holderName\":\"Grace Hopper\",\"type\":\"SAVINGS\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(accountService);
    }

    @Test
    void listReturnsAllAccounts() throws Exception {
        when(accountService.list())
                .thenReturn(
                        List.of(
                                account(1, "Margaret Smith", AccountStatus.ACTIVE),
                                account(2, "Robert Johnson", AccountStatus.FROZEN)));

        mockMvc.perform(authed(get("/api/accounts")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].accountNumber").value("WF0000000001"))
                .andExpect(jsonPath("$[1].status").value("FROZEN"));
    }

    @Test
    void searchByHolderReturnsMatches() throws Exception {
        when(accountService.searchByHolder("smith"))
                .thenReturn(
                        List.of(
                                account(1, "Margaret Smith", AccountStatus.ACTIVE),
                                account(20, "Daniel Smith", AccountStatus.ACTIVE)));

        mockMvc.perform(authed(get("/api/accounts/search").param("holder", "smith")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].holderName").value("Daniel Smith"));
    }

    @Test
    void searchWithBlankHolderIsValidationError() throws Exception {
        mockMvc.perform(authed(get("/api/accounts/search").param("holder", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.fieldErrors.holder").value("must not be blank"));
        verifyNoInteractions(accountService);
    }

    @Test
    void searchWithoutHolderIsMalformed() throws Exception {
        mockMvc.perform(authed(get("/api/accounts/search")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void getReturnsAccount() throws Exception {
        when(accountService.get(2L)).thenReturn(account(2, "Robert Johnson", AccountStatus.ACTIVE));

        mockMvc.perform(authed(get("/api/accounts/2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.holderName").value("Robert Johnson"))
                .andExpect(jsonPath("$.type").value("CHECKING"))
                .andExpect(jsonPath("$.balance").value(100.00));
    }

    @Test
    void getUnknownAccountIs404() throws Exception {
        when(accountService.get(999L)).thenThrow(new AccountNotFoundException(999L));

        mockMvc.perform(authed(get("/api/accounts/999")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Account 999 not found"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void getWithNonNumericIdIsMalformed() throws Exception {
        mockMvc.perform(authed(get("/api/accounts/abc")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request"));
        verifyNoInteractions(accountService);
    }

    @Test
    void openReturns201WithLocation() throws Exception {
        when(accountService.open(any()))
                .thenReturn(account(21, "Grace Hopper", AccountStatus.ACTIVE));

        mockMvc.perform(
                        authed(post("/api/accounts"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"holderName\":\"Grace Hopper\",\"type\":\"SAVINGS\",\"initialDeposit\":\"2500.00\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/accounts/21"))
                .andExpect(jsonPath("$.accountNumber").value("WF0000000021"));

        ArgumentCaptor<OpenAccountRequest> captor =
                ArgumentCaptor.forClass(OpenAccountRequest.class);
        verify(accountService).open(captor.capture());
        assertEquals("Grace Hopper", captor.getValue().getHolderName());
        assertEquals(AccountType.SAVINGS, captor.getValue().getType());
        assertEquals(new BigDecimal("2500.00"), captor.getValue().getInitialDeposit());
    }

    @Test
    void openWithInvalidBodyListsFieldErrors() throws Exception {
        mockMvc.perform(
                        authed(post("/api/accounts"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"holderName\":\"\",\"initialDeposit\":\"-5.00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.holderName").value("must not be blank"))
                .andExpect(jsonPath("$.fieldErrors.type").value("must not be null"))
                .andExpect(
                        jsonPath("$.fieldErrors.initialDeposit")
                                .value("must be greater than or equal to 0.00"));
        verify(accountService, never()).open(any());
    }

    @Test
    void openWithTooManyDecimalsIsValidationError() throws Exception {
        mockMvc.perform(
                        authed(post("/api/accounts"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"holderName\":\"Grace Hopper\",\"type\":\"SAVINGS\",\"initialDeposit\":\"1.005\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.initialDeposit").exists());
        verify(accountService, never()).open(any());
    }

    @Test
    void openWithMalformedJsonIsMalformed() throws Exception {
        mockMvc.perform(
                        authed(post("/api/accounts"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request"));
        verifyNoInteractions(accountService);
    }

    @Test
    void updateStatusReturnsUpdatedAccount() throws Exception {
        when(accountService.updateStatus(2L, AccountStatus.FROZEN))
                .thenReturn(account(2, "Robert Johnson", AccountStatus.FROZEN));

        mockMvc.perform(
                        authed(put("/api/accounts/2/status"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"FROZEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.status").value("FROZEN"));
    }

    @Test
    void updateStatusWithUnknownValueIsMalformed() throws Exception {
        mockMvc.perform(
                        authed(put("/api/accounts/2/status"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"DORMANT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request"));
        verifyNoInteractions(accountService);
    }

    @Test
    void updateStatusWithoutStatusIsValidationError() throws Exception {
        mockMvc.perform(
                        authed(put("/api/accounts/2/status"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.status").value("must not be null"));
        verifyNoInteractions(accountService);
    }

    @Test
    void reopeningClosedAccountIsConflict() throws Exception {
        when(accountService.updateStatus(9L, AccountStatus.ACTIVE))
                .thenThrow(
                        new IllegalStatusTransitionException(
                                9L, AccountStatus.CLOSED, AccountStatus.ACTIVE));

        mockMvc.perform(
                        authed(put("/api/accounts/9/status"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(
                        jsonPath("$.message").value("Account 9 cannot move from CLOSED to ACTIVE"));
    }

    @Test
    void updateStatusOfUnknownAccountIs404() throws Exception {
        when(accountService.updateStatus(999L, AccountStatus.FROZEN))
                .thenThrow(new AccountNotFoundException(999L));

        mockMvc.perform(
                        authed(put("/api/accounts/999/status"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"FROZEN\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account 999 not found"));
    }
}
