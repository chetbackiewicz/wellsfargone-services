package com.wellsfargone.accounts.web;

import com.wellsfargone.accounts.service.AccountNotFoundException;
import com.wellsfargone.accounts.service.IllegalStatusTransitionException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;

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

    /**
     * A 406 as on Boot 2.7. Spring Framework 6+ adds an Accept header listing the supported media
     * types, and Boot rendered the 406 through the error controller, which wrote its Whitelabel
     * page to clients that accept HTML (any type compatible with text/html, whatever its quality)
     * and nothing to the others. Handling the 406 here instead of in the ERROR dispatch, which
     * Spring Security 6+ authorizes, also keeps anonymous requests to public paths at 406 instead
     * of 401.
     */
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ModelAndView notAcceptable(HttpServletRequest request, HttpServletResponse response) {
        if (acceptsHtml(request)) {
            Map<String, Object> model = new LinkedHashMap<>();
            model.put("timestamp", new Date());
            model.put("status", HttpStatus.NOT_ACCEPTABLE.value());
            model.put("error", HttpStatus.NOT_ACCEPTABLE.getReasonPhrase());
            model.put("path", request.getRequestURI());
            return new ModelAndView("error", model, HttpStatus.NOT_ACCEPTABLE);
        }
        response.setStatus(HttpStatus.NOT_ACCEPTABLE.value());
        return null;
    }

    private static boolean acceptsHtml(HttpServletRequest request) {
        try {
            return MediaType.parseMediaTypes(
                            Collections.list(request.getHeaders(HttpHeaders.ACCEPT)))
                    .stream()
                    .anyMatch(MediaType.TEXT_HTML::isCompatibleWith);
        } catch (InvalidMediaTypeException ex) {
            return false;
        }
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
