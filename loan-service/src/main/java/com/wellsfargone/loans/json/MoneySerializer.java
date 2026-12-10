package com.wellsfargone.loans.json;

import java.math.BigDecimal;
import java.math.RoundingMode;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/**
 * Money leaves this service as a string with exactly two decimals so downstream consumers
 * (mainframe batch feeds, JavaScript UIs) never see binary-float rounding.
 */
public class MoneySerializer extends ValueSerializer<BigDecimal> {

    @Override
    public void serialize(BigDecimal value, JsonGenerator gen, SerializationContext ctxt) {
        gen.writeString(value.setScale(2, RoundingMode.HALF_EVEN).toPlainString());
    }
}
