package com.wellsfargone.payments.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "wellsfargone.payments")
public class PaymentLimitProperties {

    private final BigDecimal maxAmount;

    public PaymentLimitProperties(@DefaultValue("50000.00") BigDecimal maxAmount) {
        this.maxAmount = maxAmount;
    }

    public BigDecimal getMaxAmount() {
        return maxAmount;
    }
}
