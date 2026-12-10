package com.wellsfargone.payments.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ClientConfigTest {

    @Test
    void configuredPasswordIsUsed() {
        assertEquals("test-pass", ClientConfig.requirePassword("test-pass"));
    }

    @Test
    void missingPasswordFailsStartup() {
        assertThrows(IllegalStateException.class, () -> ClientConfig.requirePassword(null));
        assertThrows(IllegalStateException.class, () -> ClientConfig.requirePassword(" "));
        assertThrows(
                IllegalStateException.class,
                () -> ClientConfig.requirePassword("${ACCOUNT_SERVICE_PASSWORD}"));
    }
}
