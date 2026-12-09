package org.adhya.maternal.api;

import org.hl7.fhir.r4.model.OperationOutcome;

public final class OperationOutcomes {
    private OperationOutcomes() {}

    public static OperationOutcome issue(OperationOutcome.IssueSeverity severity,
            OperationOutcome.IssueType type, String details) {
        OperationOutcome outcome = new OperationOutcome();
        outcome.addIssue().setSeverity(severity).setCode(type).setDiagnostics(details);
        return outcome;
    }

    public static OperationOutcome unauthorized() {
        return issue(OperationOutcome.IssueSeverity.ERROR, OperationOutcome.IssueType.LOGIN,
                "A valid bearer token is required.");
    }

    public static OperationOutcome forbidden() {
        return issue(OperationOutcome.IssueSeverity.ERROR, OperationOutcome.IssueType.FORBIDDEN,
                "The caller is not authorized for this resource.");
    }
}
