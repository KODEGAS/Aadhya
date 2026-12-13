package com.adhya.iam.demo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile("workspace")
class DemoIdentityApi {
    private final DemoIdentity identity;
    private final DemoTokens tokens;
    DemoIdentityApi(DemoIdentity identity, DemoTokens tokens) { this.identity = identity; this.tokens = tokens; }

    @PostMapping("/api/v1/auth/login")
    Map<String, Object> login(@RequestBody @Valid Credentials body, HttpServletRequest request) {
        return identity.login(request, body.email(), body.password()).view();
    }

    @PostMapping("/api/v1/auth/token")
    Map<String, Object> token(@RequestBody @Valid Credentials body, HttpServletRequest request) {
        var user = identity.authenticate(request, body.email(), body.password());
        if (user.passwordChangeRequired())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Change your temporary password in the portal first.");
        return tokens.issue(user.id(), user.version());
    }

    @PostMapping("/api/v1/auth/password")
    Map<String, Object> changePassword(@RequestBody @Valid PasswordChange body, HttpServletRequest request) {
        return identity.changePassword(body.currentPassword(), body.newPassword(), request).view();
    }

    @PostMapping("/api/v1/auth/refresh")
    Map<String,Object> refresh(@RequestBody @Valid Refresh body,HttpServletRequest request) {
        identity.requireGateway(request);
        return tokens.rotate(body.refresh_token());
    }

    @GetMapping("/api/v1/auth/jwks")
    Map<String,Object> jwks(HttpServletRequest request) {
        identity.requireGateway(request);
        return tokens.jwks();
    }

    @PostMapping("/api/v1/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) { identity.logout(request); }

    @GetMapping("/api/v1/auth/session")
    Map<String, Object> session(HttpServletRequest request) { return identity.session(request).view(); }

    @GetMapping("/internal/workspace/session")
    Map<String, Object> internalSession(HttpServletRequest request) { return identity.current(request).view(); }

    @GetMapping("/api/v1/admin/users")
    List<Map<String, Object>> users(HttpServletRequest request) {
        identity.admin(request);
        return identity.users();
    }

    @PostMapping("/api/v1/admin/users")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> create(@RequestBody @Valid NewAccount body, HttpServletRequest request) {
        return identity.create(body.name().strip(), body.email(), body.clinic(), body.role(),
            body.temporaryPassword(), body.patientOpd(), request).view();
    }

    @PatchMapping("/api/v1/admin/users/{id}")
    Map<String, Object> edit(@PathVariable UUID id, @RequestBody @Valid EditAccount body,
                             HttpServletRequest request) {
        if (body.name() != null && body.name().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Account display name is required.");
        return identity.edit(id, body.name(), body.email(), body.clinic(), body.role(), body.enabled(),
            body.temporaryPassword(), body.patientOpd(), request).view();
    }

    @GetMapping("/api/v1/admin/iam-audit")
    List<Map<String, Object>> audit(HttpServletRequest request) {
        identity.admin(request);
        return identity.auditLog();
    }

    @ExceptionHandler(DuplicateKeyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String, String> duplicate() { return Map.of("message", "The email or maternal record is already linked to an account."); }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> requestFailed(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of(
            "message", error.getReason() == null ? "This account cannot perform the request." : error.getReason()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> invalid() { return Map.of("message", "Check the account fields and try again."); }

    record Refresh(@NotBlank @Size(max=200) String refresh_token) {}
    record Credentials(@NotBlank @Email @Size(max = 254) String email,
                       @NotBlank @Size(max = 128) String password) {}
    record PasswordChange(@NotBlank @Size(max = 128) String currentPassword,
                          @NotBlank @Size(min = 15, max = 128) String newPassword) {}
    record NewAccount(@NotBlank @Size(max = 100) String name,
                      @NotBlank @Email @Size(max = 254) String email,
                      @NotBlank @Size(max = 120) String clinic,
                      @NotBlank @Pattern(regexp = "PATIENT|DOCTOR|NURSE|MIDWIFE|ADMIN") String role,
                      @NotBlank @Size(min = 15, max = 128) String temporaryPassword,
                      @Size(max = 64) String patientOpd) {}
    record EditAccount(@Size(max = 100) String name, @Email @Size(max = 254) String email,
                       @Size(max = 120) String clinic,
                       @Pattern(regexp = "PATIENT|DOCTOR|NURSE|MIDWIFE|ADMIN") String role,
                       Boolean enabled, @Size(min = 15, max = 128) String temporaryPassword,
                       @Size(max = 64) String patientOpd) {}
}
