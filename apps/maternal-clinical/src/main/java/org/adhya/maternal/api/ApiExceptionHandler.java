package org.adhya.maternal.api;

import org.hl7.fhir.r4.model.OperationOutcome;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private final FhirJson fhirJson;

    public ApiExceptionHandler(FhirJson fhirJson) {
        this.fhirJson = fhirJson;
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<String> apiException(ApiException exception) {
        OperationOutcome.IssueType issueType = switch (exception.issueType()) {
            case "not-found" -> OperationOutcome.IssueType.NOTFOUND;
            case "forbidden" -> OperationOutcome.IssueType.FORBIDDEN;
            case "conflict" -> OperationOutcome.IssueType.DUPLICATE;
            case "invalid" -> OperationOutcome.IssueType.INVALID;
            case "business-rule" -> OperationOutcome.IssueType.BUSINESSRULE;
            default -> OperationOutcome.IssueType.EXCEPTION;
        };
        return response(exception.status(), OperationOutcomes.issue(
                OperationOutcome.IssueSeverity.ERROR, issueType, exception.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class, MissingRequestHeaderException.class})
    ResponseEntity<String> invalidRequest(Exception ignored) {
        return response(HttpStatus.BAD_REQUEST, OperationOutcomes.issue(OperationOutcome.IssueSeverity.ERROR,
                OperationOutcome.IssueType.INVALID, "The request does not match the API contract."));
    }

    private ResponseEntity<String> response(HttpStatus status, OperationOutcome outcome) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/fhir+json"));
        return new ResponseEntity<>(fhirJson.encode(outcome), headers, status);
    }
}
