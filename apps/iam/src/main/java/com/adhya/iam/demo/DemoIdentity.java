package com.adhya.iam.demo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Service
@Profile("workspace")
class DemoIdentity implements ApplicationRunner {
    private static final String SESSION_USER = "adhya.workspace.identity";
    private static final String SESSION_VERSION = "adhya.workspace.version";
    private static final Duration SESSION_MAX = Duration.ofHours(8);
    private static final String USERS = """
        SELECT u.id, u.email, u.display_name, u.clinic, u.patient_id, u.patient_opd, u.demo_persona IS NOT NULL AS legacy_demo,
               u.enabled, u.locked, u.last_login_at, u.password_change_required, u.auth_version, r.code
        FROM iam_users u
        JOIN iam_user_roles ur ON ur.user_id = u.id
        JOIN iam_roles r ON r.id = ur.role_id
        """;

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final DemoTokens tokens;
    private final byte[] gatewayKey;
    private final String dummyPasswordHash;
    private final String bootstrapEmail;
    private final String bootstrapPassword;
    private final RestClient clinical;

    DemoIdentity(JdbcClient db, PasswordEncoder passwords, DemoTokens tokens,
                 @Value("${ADHYA_GATEWAY_KEY}") String gatewayKey,
                 @Value("${ADHYA_BOOTSTRAP_EMAIL:}") String bootstrapEmail,
                 @Value("${ADHYA_BOOTSTRAP_PASSWORD:}") String bootstrapPassword,
                 @Value("${ADHYA_CLINICAL_URL:http://127.0.0.1:8082}") String clinicalUrl) {
        if (gatewayKey.length() < 32) throw new IllegalArgumentException("A random gateway key is required.");
        this.db = db;
        this.passwords = passwords;
        this.tokens = tokens;
        this.gatewayKey = gatewayKey.getBytes(StandardCharsets.UTF_8);
        this.bootstrapEmail = bootstrapEmail;
        this.bootstrapPassword = bootstrapPassword;
        this.dummyPasswordHash = passwords.encode(UUID.randomUUID().toString());
        var http = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.clinical = RestClient.builder().baseUrl(clinicalUrl).requestFactory(factory)
            .defaultHeader("X-Adhya-Gateway", gatewayKey).build();
    }

    @Override
    @Transactional
    public void run(org.springframework.boot.ApplicationArguments args) {
        db.sql("LOCK TABLE iam_users IN SHARE ROW EXCLUSIVE MODE").update();
        if (db.sql("SELECT EXISTS(SELECT 1 FROM iam_users)").query(Boolean.class).single()) return;
        if (!bootstrapEmail.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || bootstrapEmail.length() > 254
            || bootstrapPassword.length() < 15 || bootstrapPassword.length() > 128)
            throw new IllegalStateException("Set the initial administrator email and a 15–128 character password.");
        createAccount("Administrator", bootstrapEmail, "Unassigned", "ADMIN", bootstrapPassword, null, null);
    }

    void requireGateway(HttpServletRequest request) {
        String supplied = request.getHeader("X-Adhya-Gateway");
        if (supplied == null || !MessageDigest.isEqual(gatewayKey, supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    User session(HttpServletRequest request) {
        requireGateway(request);
        HttpSession session = request.getSession(false);
        Object account = session == null ? null : session.getAttribute(SESSION_USER);
        String authorization = request.getHeader("Authorization");
        if (account == null && authorization != null && authorization.startsWith("Bearer "))
            account = tokens.subject(authorization.substring(7));
        User user = account instanceof UUID id ? find("u.id = ?", id) : null;
        if (user == null || !user.enabled() || user.locked() || user.personaDisabled()
                || (session != null && session.getAttribute(SESSION_USER) != null
                    && (!Long.valueOf(user.version()).equals(session.getAttribute(SESSION_VERSION))
                        || Instant.ofEpochMilli(session.getCreationTime()).plus(SESSION_MAX).isBefore(Instant.now())))) {
            if (session != null) session.invalidate();
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please sign in to continue.");
        }
        return user;
    }

    User current(HttpServletRequest request) {
        User user = session(request);
        if (user.passwordChangeRequired())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Change your temporary password to continue.");
        return user;
    }

    User admin(HttpServletRequest request) {
        User user = current(request);
        if (!user.role().equals("ADMIN")) {
            audit(user.id(), "ADMIN_ACCESS", "DENIED", "IAM", request);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return user;
    }

    User login(HttpServletRequest request, String email, String password) {
        User user = authenticate(request, email, password);
        establish(request, user);
        return user;
    }

    User authenticate(HttpServletRequest request, String email, String password) {
        requireGateway(request);
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        String accountKey = loginKey(normalized);
        db.sql("DELETE FROM iam_login_attempts WHERE expires_at <= now()").update();
        int attempts = db.sql("""
            INSERT INTO iam_login_attempts(account_key,attempts,expires_at) VALUES (?,1,now()+interval '5 minutes')
            ON CONFLICT (account_key) DO UPDATE SET attempts=iam_login_attempts.attempts+1
            RETURNING attempts
            """).param(accountKey).query(Integer.class).single();
        if (attempts > 8)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many attempts. Try again in five minutes.");
        User user = find("u.email = ?", normalized);
        String hash = user == null ? dummyPasswordHash : passwordHash(user.id());
        boolean allowed = passwords.matches(password, hash) && user != null
            && user.enabled() && !user.locked() && !user.personaDisabled();
        if (!allowed) {
            audit(null, "LOGIN", "DENIED", null, request);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign-in was unsuccessful.");
        }
        db.sql("DELETE FROM iam_login_attempts WHERE account_key = ?").param(accountKey).update();
        db.sql("UPDATE iam_users SET last_login_at = now() WHERE id = ?").param(user.id()).update();
        audit(user.id(), "LOGIN", "SUCCESS", "Session", request);
        return user;
    }

    void logout(HttpServletRequest request) {
        User user = session(request);
        HttpSession browser = request.getSession(false);
        if (browser != null) browser.invalidate();
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) tokens.end(authorization.substring(7));
        audit(user.id(), "LOGOUT", "SUCCESS", "Session", request);
    }

    @Transactional
    User changePassword(String currentPassword, String newPassword, HttpServletRequest request) {
        User user = session(request);
        if (request.getSession(false) == null || newPassword.equals(currentPassword)
                || !passwords.matches(currentPassword, passwordHash(user.id())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Check your current password and choose a different new password.");
        int changed = db.sql("""
            UPDATE iam_users SET password_hash=?, password_change_required=false, auth_version=auth_version+1,
              credentials_changed_at=now() WHERE id=? AND auth_version=? AND enabled AND NOT locked
            """).params(passwords.encode(newPassword), user.id(), user.version()).update();
        if (changed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "Account settings changed. Sign in again.");
        revokeTokens(user.id());
        var updated = find("u.id = ?", user.id());
        establish(request, updated);
        audit(user.id(), "PASSWORD_CHANGE", "SUCCESS", "User/" + user.id(), request);
        return updated;
    }

    private static void establish(HttpServletRequest request, User user) {
        HttpSession previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        HttpSession next = request.getSession(true);
        next.setAttribute(SESSION_USER, user.id());
        next.setAttribute(SESSION_VERSION, user.version());
    }

    private String passwordHash(UUID id) {
        return db.sql("SELECT password_hash FROM iam_users WHERE id = ?").param(id).query(String.class).single();
    }

    private static String loginKey(String email) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(email.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    List<Map<String, Object>> users() {
        return db.sql(USERS + " WHERE u.demo_persona IS NULL ORDER BY u.created_at, u.email LIMIT 200")
            .query((rs, row) -> readUser(rs)).list().stream().map(User::view).toList();
    }

    @Transactional
    User create(String name, String email, String clinic, String role, String password, String patientOpd,
                HttpServletRequest request) {
        User actor = admin(request);
        String patientId = assignment(role, clinic, patientOpd);
        User user = createAccount(name, email, clinic, role, password, patientId, patientId == null ? null : patientOpd);
        audit(actor.id(), "CREATE", "SUCCESS", "User/" + user.id(), request);
        return user;
    }

    @Transactional
    User edit(UUID id, String name, String email, String clinic, String role, Boolean enabled,
              String password, String patientOpd,
              HttpServletRequest request) {
        User actor = admin(request);
        db.sql("SELECT id FROM iam_users WHERE id = ? FOR UPDATE").param(id).query(UUID.class).optional();
        User target = find("u.id = ?", id);
        if (target == null || target.personaDisabled()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (actor.id().equals(id) && (Boolean.FALSE.equals(enabled) || password != null
                || role != null && !role.equals("ADMIN"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot suspend, demote, or reset your own account here.");
        }
        String nextRole = role == null ? target.role() : role;
        String nextClinic = clinic == null ? target.clinic() : clinic;
        String nextOpd = nextRole.equals("PATIENT") ? (patientOpd == null ? target.patientOpd() : patientOpd) : null;
        boolean assignmentChanged = !nextRole.equals(target.role()) || !java.util.Objects.equals(nextClinic, target.clinic())
            || !java.util.Objects.equals(nextOpd, target.patientOpd());
        String nextPatient = assignmentChanged ? assignment(nextRole, nextClinic, nextOpd) : target.patientId();
        boolean revoke = assignmentChanged || enabled != null || password != null
            || email != null && !email.equalsIgnoreCase(target.email());
        db.sql("""
            UPDATE iam_users SET display_name = coalesce(?,display_name), email = coalesce(?,email),
              clinic=?, enabled=coalesce(?,enabled), patient_id=?, patient_opd=?,
              password_hash=coalesce(?,password_hash), password_change_required=password_change_required OR ?,
              auth_version=auth_version+?, updated_at=now() WHERE id=?
            """).params(name, email == null ? null : email.toLowerCase(Locale.ROOT), nextClinic, enabled,
                nextPatient, nextOpd, password == null ? null : passwords.encode(password), password != null,
                revoke ? 1 : 0, id).update();
        if (role != null && !role.equals(target.role())) assign(id, role);
        if (revoke) revokeTokens(id);
        String change = password != null ? "PASSWORD_RESET" : enabled == null ? "UPDATE" : enabled ? "REACTIVATE" : "SUSPEND";
        audit(actor.id(), change,
            "SUCCESS", "User/" + id, request);
        return find("u.id = ?", id);
    }

    List<Map<String, Object>> auditLog() {
        return db.sql("""
            SELECT a.id, a.occurred_at, a.event_type, a.outcome, a.target_id,
                   COALESCE(u.display_name,'System') AS actor, COALESCE(r.code,'SYSTEM') AS role
            FROM iam_audit_events a
            LEFT JOIN iam_users u ON a.actor_user_id = u.id
            LEFT JOIN iam_user_roles ur ON u.id = ur.user_id
            LEFT JOIN iam_roles r ON ur.role_id = r.id
            ORDER BY a.occurred_at DESC LIMIT 250
            """).query((rs, row) -> Map.<String, Object>of(
                "id", rs.getString("id"), "at", rs.getObject("occurred_at", OffsetDateTime.class).toString(),
                "action", rs.getString("event_type"), "outcome", rs.getString("outcome"),
                "resource", java.util.Objects.requireNonNullElse(rs.getString("target_id"), "IAM"),
                "actor", rs.getString("actor"), "role", uiRole(rs.getString("role")))).list();
    }

    private User createAccount(String name, String email, String clinic, String role, String password,
                               String patient, String patientOpd) {
        UUID id = UUID.randomUUID();
        db.sql("""
            INSERT INTO iam_users(id, username, email, password_hash, display_name, clinic, patient_id,
              patient_opd, password_change_required)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, true)
            """).params(id, id.toString(), email.toLowerCase(Locale.ROOT), passwords.encode(password),
                name, clinic, patient, patientOpd).update();
        assign(id, role);
        return find("u.id = ?", id);
    }

    private String assignment(String role, String clinic, String opd) {
        if (role.equals("ADMIN") && "Unassigned".equals(clinic)) return null;
        if (clinic == null || clinic.isBlank() || role.equals("PATIENT") && (opd == null || opd.isBlank()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Assign a clinic and, for patients, a maternal OPD number.");
        try {
            var match = clinical.get().uri(builder -> builder.path("/api/v1/internal/workspace/assignment")
                .queryParam("clinic", clinic).queryParam("opd", role.equals("PATIENT") ? opd : "")
                .build()).retrieve().body(Assignment.class);
            if (match == null || role.equals("PATIENT") && match.patientId() == null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Check the clinic and maternal OPD number.");
            return match.patientId();
        } catch (RestClientResponseException error) {
            if (error.getStatusCode().value() == 404)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Check the clinic and maternal OPD number.");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not verify the clinic assignment.");
        } catch (RestClientException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not verify the clinic assignment.");
        }
    }

    private void revokeTokens(UUID id) {
        db.sql("UPDATE iam_sessions SET revoked_at=now(), revoke_reason='ACCOUNT_CHANGE' WHERE user_id=? AND revoked_at IS NULL")
            .param(id).update();
    }

    private record Assignment(String patientId) {}

    private void assign(UUID id, String role) {
        String code = switch (role) {
            case "PATIENT" -> "MOTHER_CAREGIVER";
            case "NURSE" -> "CLINIC_STAFF";
            case "DOCTOR", "MIDWIFE", "ADMIN" -> role;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported role.");
        };
        db.sql("DELETE FROM iam_user_roles WHERE user_id = ?").param(id).update();
        db.sql("INSERT INTO iam_user_roles(user_id,role_id) SELECT ?,id FROM iam_roles WHERE code = ?")
            .params(id, code).update();
    }

    private void audit(UUID actor, String action, String outcome, String resource, HttpServletRequest request) {
        db.sql("""
            INSERT INTO iam_audit_events(id,actor_user_id,event_type,outcome,target_id,request_id)
            VALUES(?, ?, ?, ?, ?, ?)
            """).params(UUID.randomUUID(), actor, action, outcome, resource,
                request.getHeader("X-Request-Id")).update();
    }

    private User find(String where, Object arg) {
        return db.sql(USERS + " WHERE " + where).param(arg)
            .query((rs, row) -> readUser(rs)).optional().orElse(null);
    }

    private static User readUser(java.sql.ResultSet rs) throws java.sql.SQLException {
        var lastLogin = rs.getObject("last_login_at", OffsetDateTime.class);
        return new User(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("display_name"),
            rs.getString("clinic"), uiRole(rs.getString("code")), rs.getBoolean("legacy_demo"),
            rs.getString("patient_id"), rs.getString("patient_opd"), rs.getBoolean("enabled"), rs.getBoolean("locked"),
            lastLogin == null ? null : lastLogin.toInstant(), rs.getBoolean("password_change_required"),
            rs.getLong("auth_version"));
    }

    private static String uiRole(String code) {
        return switch (code) {
            case "MOTHER_CAREGIVER" -> "PATIENT";
            case "CLINIC_STAFF" -> "NURSE";
            default -> code;
        };
    }

    record User(UUID id, String email, String name, String clinic, String role, boolean personaDisabled,
                String patientId, String patientOpd, boolean enabled, boolean locked, Instant lastLogin,
                boolean passwordChangeRequired, long version) {
        Map<String, Object> view() {
            Map<String, Object> api = new LinkedHashMap<>();
            api.put("id", id);
            api.put("name", name == null ? email : name);
            api.put("email", email);
            api.put("clinic", clinic == null ? "Unassigned" : clinic);
            api.put("role", role);
            api.put("status", enabled && !locked ? "ACTIVE" : "SUSPENDED");
            api.put("lastLogin", lastLogin == null ? "" : lastLogin.toString());
            api.put("patientId", patientId);
            api.put("patientOpd", patientOpd);
            api.put("passwordChangeRequired", passwordChangeRequired);
            return api;
        }
    }
}
