package com.wellsfargone.accounts.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * Field order is pinned because the class is compiled with -parameters, so Jackson treats the
 * constructor as a creator and would otherwise write its parameters (status, message, fieldErrors)
 * first.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"status", "error", "message", "timestamp", "fieldErrors"})
public class ApiError {

    private final int status;
    private final String error;
    private final String message;
    // Java 15+ clocks have nanosecond precision on Linux; keep the microsecond format of Java 11.
    private final LocalDateTime timestamp = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    private final Map<String, String> fieldErrors;

    public ApiError(HttpStatus status, String message, Map<String, String> fieldErrors) {
        this.status = status.value();
        this.error = status.getReasonPhrase();
        this.message = message;
        this.fieldErrors = fieldErrors;
    }

    public int getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}
