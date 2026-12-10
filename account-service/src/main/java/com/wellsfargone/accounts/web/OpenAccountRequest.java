package com.wellsfargone.accounts.web;

import com.wellsfargone.accounts.domain.AccountType;
import java.math.BigDecimal;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Digits;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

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
