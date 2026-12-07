package com.socialmedia.social.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Turns the service layer's plain RuntimeExceptions into the right HTTP status instead of a blanket 500:
 * "... not found" -> 404, "Unauthorized ..." / "Cannot ..." (ownership or block rules) -> 403,
 * "already ..." -> 409. Anything else stays a 500 with a generic body. Controller-local handlers still win.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("message", e.getMessage() == null ? "Invalid request" : e.getMessage()));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, String>> handle(RuntimeException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        String lower = msg.toLowerCase();
        HttpStatus status;
        if (lower.endsWith("not found") || lower.contains("not found for")) status = HttpStatus.NOT_FOUND;
        else if (lower.startsWith("unauthorized") || lower.startsWith("cannot ")) status = HttpStatus.FORBIDDEN;
        else if (lower.contains("already")) status = HttpStatus.CONFLICT;
        else status = HttpStatus.INTERNAL_SERVER_ERROR;
        String body = status == HttpStatus.INTERNAL_SERVER_ERROR ? "Something went wrong" : msg;
        return ResponseEntity.status(status).body(Map.of("message", body));
    }
}
