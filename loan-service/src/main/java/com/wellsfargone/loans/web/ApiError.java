package com.wellsfargone.loans.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * Field order is part of the API: Jackson 2 put the parameters of the (then only) constructor first
 * (status, message, fieldErrors). It is pinned here instead of being left to creator detection.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"status", "message", "fieldErrors", "error", "timestamp"})
public class ApiError {

    private final int status;
    private final String error;
    private final String message;
    private final Instant timestamp = Instant.now();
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

    public Instant getTimestamp() {
        return timestamp;
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}
