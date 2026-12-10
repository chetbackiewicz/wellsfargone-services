package com.wellsfargone.loans.web;

import com.wellsfargone.loans.service.InvalidLoanStateException;
import com.wellsfargone.loans.service.LoanNotFoundException;
import com.wellsfargone.loans.service.RepaymentRejectedException;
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

    /**
     * Spring Framework 7 renamed 422 to "Unprocessable Content" (RFC 9110). The API contract keeps
     * the reason phrase clients already parse.
     */
    private static final String UNPROCESSABLE_ENTITY_PHRASE = "Unprocessable Entity";

    @ExceptionHandler(LoanNotFoundException.class)
    public ResponseEntity<ApiError> notFound(LoanNotFoundException ex) {
        return respond(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    @ExceptionHandler(InvalidLoanStateException.class)
    public ResponseEntity<ApiError> conflict(InvalidLoanStateException ex) {
        return respond(HttpStatus.CONFLICT, ex.getMessage(), null);
    }

    @ExceptionHandler(RepaymentRejectedException.class)
    public ResponseEntity<ApiError> unprocessable(RepaymentRejectedException ex) {
        HttpStatus status = HttpStatus.UNPROCESSABLE_CONTENT;
        return ResponseEntity.status(status)
                .body(new ApiError(status, UNPROCESSABLE_ENTITY_PHRASE, ex.getMessage(), null));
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
