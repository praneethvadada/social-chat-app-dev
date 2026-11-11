package com.socialmedia.admin.common;

import com.socialmedia.admin.config.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private static ResponseEntity<Map<String, Object>> body(HttpStatus s, String msg, HttpServletRequest r, Map<String, String> fields) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", msg);
        m.put("requestId", r.getAttribute(RequestIdFilter.ATTR));
        if (fields != null) m.put("fieldErrors", fields);
        return ResponseEntity.status(s).body(m);
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> api(ApiException e, HttpServletRequest r) { return body(e.status(), e.getMessage(), r, null); }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, Object>> denied(HttpServletRequest r) { return body(HttpStatus.FORBIDDEN, "You do not have permission to do that.", r, null); }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e, HttpServletRequest r) {
        Map<String, String> f = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(x -> f.putIfAbsent(x.getField(), x.getDefaultMessage()));
        return body(HttpStatus.BAD_REQUEST, "Validation failed", r, f);
    }

    /** Malformed requests are the client's fault: 4xx with Spring's own status, never a 500. */
    @ExceptionHandler({org.springframework.web.HttpMediaTypeNotSupportedException.class, org.springframework.web.HttpRequestMethodNotSupportedException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, Object>> clientError(Exception e, HttpServletRequest r) {
        HttpStatus s = e instanceof org.springframework.web.ErrorResponse er ? HttpStatus.valueOf(er.getStatusCode().value()) : HttpStatus.BAD_REQUEST;
        return body(s, s == HttpStatus.UNSUPPORTED_MEDIA_TYPE ? "Unsupported content type" : "Invalid request", r, null);
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(HttpServletRequest r) { return body(HttpStatus.BAD_REQUEST, "Malformed request body", r, null); }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> other(Exception e, HttpServletRequest r) {
        log.error("Unhandled error [{}]", r.getAttribute(RequestIdFilter.ATTR), e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error", r, null); // never leak internals
    }
}
