package com.wellsfargone.accounts.web;

import com.wellsfargone.accounts.domain.Account;
import com.wellsfargone.accounts.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts")
@Validated
@Tag(name = "Accounts", description = "Account Controller")
public class AccountController {

    @Autowired private AccountService accountService;

    @GetMapping
    @Operation(summary = "List all accounts")
    public List<Account> list() {
        return accountService.list();
    }

    @GetMapping("/search")
    @Operation(summary = "Search accounts by holder name (case-insensitive, partial match)")
    public List<Account> search(@RequestParam("holder") @NotBlank String holder) {
        return accountService.searchByHolder(holder);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one account")
    public Account get(@PathVariable Long id) {
        return accountService.get(id);
    }

    @PostMapping
    @Operation(summary = "Open a new account")
    public ResponseEntity<Account> open(@Valid @RequestBody OpenAccountRequest request) {
        Account created = accountService.open(request);
        return ResponseEntity.created(URI.create("/api/accounts/" + created.getId())).body(created);
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Set account status to ACTIVE, FROZEN or CLOSED")
    public Account updateStatus(
            @PathVariable Long id, @Valid @RequestBody UpdateStatusRequest request) {
        return accountService.updateStatus(id, request.getStatus());
    }
}
