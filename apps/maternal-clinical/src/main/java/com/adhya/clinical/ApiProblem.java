package com.adhya.clinical;

import org.springframework.http.HttpStatus;

public class ApiProblem extends RuntimeException {
    private final HttpStatus status;

    public ApiProblem(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() { return status; }
    public static ApiProblem bad(String message) { return new ApiProblem(HttpStatus.BAD_REQUEST, message); }
    public static ApiProblem conflict(String message) { return new ApiProblem(HttpStatus.CONFLICT, message); }
    public static ApiProblem absent() { return new ApiProblem(HttpStatus.NOT_FOUND, "The requested clinical record was not found."); }
    public static ApiProblem unavailable(String message) { return new ApiProblem(HttpStatus.SERVICE_UNAVAILABLE, message); }
}
