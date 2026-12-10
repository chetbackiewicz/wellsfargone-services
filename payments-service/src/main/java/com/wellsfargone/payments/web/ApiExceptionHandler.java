package com.wellsfargone.payments.web;

import com.wellsfargone.payments.service.AccountNotFoundException;
import com.wellsfargone.payments.service.AccountServiceUnavailableException;
import com.wellsfargone.payments.service.InvalidPaymentStateException;
import com.wellsfargone.payments.service.PaymentNotFoundException;
import com.wellsfargone.payments.service.PaymentRejectedException;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler({PaymentNotFoundException.class, AccountNotFoundException.class})
    public ResponseEntity<ApiError> notFound(RuntimeException ex) {
        return respond(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    // Spring Framework 7 names 422 UNPROCESSABLE_CONTENT ("Unprocessable Content"); the API keeps
    // the reason phrase clients already parse.
    private static final String UNPROCESSABLE_ENTITY_PHRASE = "Unprocessable Entity";

    @ExceptionHandler(PaymentRejectedException.class)
    public ResponseEntity<ApiError> rejected(PaymentRejectedException ex) {
        HttpStatus status = HttpStatus.UNPROCESSABLE_CONTENT;
        return ResponseEntity.status(status)
                .body(new ApiError(status, UNPROCESSABLE_ENTITY_PHRASE, ex.getMessage(), null));
    }

    @ExceptionHandler(InvalidPaymentStateException.class)
    public ResponseEntity<ApiError> conflict(InvalidPaymentStateException ex) {
        return respond(HttpStatus.CONFLICT, ex.getMessage(), null);
    }

    @ExceptionHandler(AccountServiceUnavailableException.class)
    public ResponseEntity<ApiError> unavailable(AccountServiceUnavailableException ex) {
        return respond(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalidBody(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new TreeMap<>();
        ex.getBindingResult()
                .getFieldErrors()
                .forEach(e -> fields.put(e.getField(), e.getDefaultMessage()));
        return respond(HttpStatus.BAD_REQUEST, "Validation failed", fields);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ApiError> malformed(Exception ex) {
        return respond(HttpStatus.BAD_REQUEST, "Malformed request", null);
    }

    private ResponseEntity<ApiError> respond(
            HttpStatus status, String message, Map<String, String> fields) {
        return ResponseEntity.status(status).body(new ApiError(status, message, fields));
    }
}
