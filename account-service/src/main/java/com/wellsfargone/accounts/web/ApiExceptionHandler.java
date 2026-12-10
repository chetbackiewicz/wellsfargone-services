package com.wellsfargone.accounts.web;

import com.wellsfargone.accounts.service.AccountNotFoundException;
import com.wellsfargone.accounts.service.IllegalStatusTransitionException;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(AccountNotFoundException.class)
    public ResponseEntity<ApiError> notFound(AccountNotFoundException ex) {
        return respond(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    @ExceptionHandler(IllegalStatusTransitionException.class)
    public ResponseEntity<ApiError> conflict(IllegalStatusTransitionException ex) {
        return respond(HttpStatus.CONFLICT, ex.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalidBody(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new TreeMap<>();
        ex.getBindingResult()
                .getFieldErrors()
                .forEach(e -> fields.put(e.getField(), e.getDefaultMessage()));
        return respond(HttpStatus.BAD_REQUEST, "Validation failed", fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> invalidParameter(ConstraintViolationException ex) {
        Map<String, String> fields = new TreeMap<>();
        ex.getConstraintViolations()
                .forEach(
                        v -> {
                            String path = v.getPropertyPath().toString();
                            fields.put(path.substring(path.lastIndexOf('.') + 1), v.getMessage());
                        });
        return respond(HttpStatus.BAD_REQUEST, "Validation failed", fields);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class
    })
    public ResponseEntity<ApiError> malformed(Exception ex) {
        return respond(HttpStatus.BAD_REQUEST, "Malformed request", null);
    }

    private ResponseEntity<ApiError> respond(
            HttpStatus status, String message, Map<String, String> fields) {
        return ResponseEntity.status(status).body(new ApiError(status, message, fields));
    }
}
