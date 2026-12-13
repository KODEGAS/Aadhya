package com.adhya.demo;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

final class ApiProblem extends RuntimeException {
    final HttpStatus status;
    ApiProblem(HttpStatus status, String message) { super(message); this.status = status; }
    static ApiProblem bad(String message) { return new ApiProblem(HttpStatus.BAD_REQUEST, message); }
    static ApiProblem absent() { return new ApiProblem(HttpStatus.NOT_FOUND, "Record unavailable."); }
    static ApiProblem forbidden() { return new ApiProblem(HttpStatus.FORBIDDEN, "This account cannot access that record."); }
    static ApiProblem conflict(String message) { return new ApiProblem(HttpStatus.CONFLICT, message); }
    static ApiProblem unavailable(String message) { return new ApiProblem(HttpStatus.SERVICE_UNAVAILABLE, message); }
}

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(ApiProblem.class)
    ResponseEntity<Map<String, String>> fail(ApiProblem problem, HttpServletRequest request) {
        return ResponseEntity.status(problem.status).body(Map.of(
            "message", problem.getMessage(), "requestId", ActorContext.requestId(request)));
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflict(DataIntegrityViolationException ignored, HttpServletRequest request) {
        return fail(ApiProblem.conflict("A record with these details already exists."), request);
    }
}
