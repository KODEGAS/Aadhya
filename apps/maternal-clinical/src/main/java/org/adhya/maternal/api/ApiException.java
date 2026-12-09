package org.adhya.maternal.api;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String issueType;

    public ApiException(HttpStatus status, String issueType, String safeMessage) {
        super(safeMessage);
        this.status = status;
        this.issueType = issueType;
    }

    public HttpStatus status() { return status; }
    public String issueType() { return issueType; }
}
