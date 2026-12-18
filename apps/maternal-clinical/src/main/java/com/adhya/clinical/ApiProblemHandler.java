package com.adhya.clinical;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiProblemHandler {
    @ExceptionHandler(ApiProblem.class)
    ResponseEntity<Map<String, String>> handle(ApiProblem problem) {
        return ResponseEntity.status(problem.status()).body(Map.of("error", problem.getMessage(), "message", problem.getMessage()));
    }
}
