package com.wellsfargone.loans.json;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money leaves this service as a string with exactly two decimals so downstream consumers
 * (mainframe batch feeds, JavaScript UIs) never see binary-float rounding.
 */
public class MoneySerializer extends JsonSerializer<BigDecimal> {

    @Override
    public void serialize(BigDecimal value, JsonGenerator gen, SerializerProvider serializers)
            throws IOException {
        gen.writeString(value.setScale(2, RoundingMode.HALF_EVEN).toPlainString());
    }
}
