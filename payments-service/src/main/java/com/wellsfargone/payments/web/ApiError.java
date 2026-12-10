package com.wellsfargone.payments.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.springframework.http.HttpStatus;

@JsonInclude(JsonInclude.Include.NON_NULL)
// With -parameters (Boot 3 parent) Jackson treats the constructor as a creator and would write
// its parameters first; the API order is the field order below.
@JsonPropertyOrder({"status", "error", "message", "timestamp", "fieldErrors"})
public class ApiError {

    private final int status;
    private final String error;
    private final String message;
    // JDK 15+ clocks give nanoseconds; the API sends at most microseconds.
    private final LocalDateTime timestamp = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    private final Map<String, String> fieldErrors;

    public ApiError(HttpStatus status, String message, Map<String, String> fieldErrors) {
        this(status, status.getReasonPhrase(), message, fieldErrors);
    }

    public ApiError(
            HttpStatus status, String error, String message, Map<String, String> fieldErrors) {
        this.status = status.value();
        this.error = error;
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
