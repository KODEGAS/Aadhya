package com.adhya.iam.service;

import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class AuthenticationAuditListener {
    private final AuditEventService auditEventService;

    public AuthenticationAuditListener(AuditEventService auditEventService) {
        this.auditEventService = auditEventService;
    }

    @EventListener
    public void onAuthenticationSuccess(AuthenticationSuccessEvent event) {
        Authentication authentication = event.getAuthentication();
        auditEventService.record(null, "AUTHENTICATION_SUCCESS", "SUCCESS",
            "IAM_ACCOUNT", safePrincipal(authentication), null, null, null, null,
            Map.of("authentication_method", "PASSWORD"));
    }

    @EventListener
    public void onAuthenticationFailure(AbstractAuthenticationFailureEvent event) {
        Authentication authentication = event.getAuthentication();
        auditEventService.record(null, "AUTHENTICATION_FAILURE", "FAILURE",
            "IAM_ACCOUNT", safePrincipal(authentication), null, null, null, null,
            Map.of("authentication_method", "PASSWORD"));
    }

    private String safePrincipal(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return "unknown";
        }
        return authentication.getName().substring(0, Math.min(authentication.getName().length(), 254));
    }
}
