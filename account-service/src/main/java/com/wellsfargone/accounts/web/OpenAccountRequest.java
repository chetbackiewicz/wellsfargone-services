package com.wellsfargone.accounts.web;

import com.wellsfargone.accounts.domain.AccountType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public class OpenAccountRequest {

    @NotBlank
    @Size(max = 100)
    private String holderName;

    @NotNull private AccountType type;

    @DecimalMin("0.00")
    @Digits(integer = 15, fraction = 2)
    private BigDecimal initialDeposit = BigDecimal.ZERO;

    public String getHolderName() {
        return holderName;
    }

    public void setHolderName(String holderName) {
        this.holderName = holderName;
    }

    public AccountType getType() {
        return type;
    }

    public void setType(AccountType type) {
        this.type = type;
    }

    public BigDecimal getInitialDeposit() {
        return initialDeposit;
    }

    public void setInitialDeposit(BigDecimal initialDeposit) {
        this.initialDeposit = initialDeposit;
    }
}
