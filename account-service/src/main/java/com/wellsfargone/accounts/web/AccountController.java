package com.wellsfargone.accounts.web;

import com.wellsfargone.accounts.domain.Account;
import com.wellsfargone.accounts.service.AccountService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import java.net.URI;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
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
@Api(tags = "Accounts")
public class AccountController {

    @Autowired private AccountService accountService;

    @GetMapping
    @ApiOperation("List all accounts")
    public List<Account> list() {
        return accountService.list();
    }

    @GetMapping("/search")
    @ApiOperation("Search accounts by holder name (case-insensitive, partial match)")
    public List<Account> search(@RequestParam("holder") @NotBlank String holder) {
        return accountService.searchByHolder(holder);
    }

    @GetMapping("/{id}")
    @ApiOperation("Get one account")
    public Account get(@PathVariable Long id) {
        return accountService.get(id);
    }

    @PostMapping
    @ApiOperation("Open a new account")
    public ResponseEntity<Account> open(@Valid @RequestBody OpenAccountRequest request) {
        Account created = accountService.open(request);
        return ResponseEntity.created(URI.create("/api/accounts/" + created.getId())).body(created);
    }

    @PutMapping("/{id}/status")
    @ApiOperation("Set account status to ACTIVE, FROZEN or CLOSED")
    public Account updateStatus(
            @PathVariable Long id, @Valid @RequestBody UpdateStatusRequest request) {
        return accountService.updateStatus(id, request.getStatus());
    }
}
