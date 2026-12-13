package com.adhya.iam.demo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("demo")
class DemoIdentity implements ApplicationRunner {
    private static final String SESSION_USER = "adhya.demo.identity";
    private static final String CLUB = "Borella MOH Clinic";
    private static final String USERS = """
        SELECT u.id, u.email, u.display_name, u.clinic, u.demo_persona, u.demo_patient_id,
               u.enabled, u.locked, u.last_login_at, r.code
        FROM iam_users u
        JOIN iam_user_roles ur ON ur.user_id = u.id
        JOIN iam_roles r ON r.id = ur.role_id
        """;

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final DemoTokens tokens;
    private final byte[] gatewayKey;
    private final String demoPassword;

    DemoIdentity(JdbcClient db, PasswordEncoder passwords, DemoTokens tokens,
                 @Value("${ADHYA_DEMO_GATEWAY_KEY}") String gatewayKey,
                 @Value("${ADHYA_DEMO_PASSWORD}") String demoPassword) {
        if (gatewayKey.length() < 32 || demoPassword.length() < 12) {
            throw new IllegalArgumentException("Configure a random demo gateway key and demo password.");
        }
        this.db = db;
        this.passwords = passwords;
        this.tokens = tokens;
        this.gatewayKey = gatewayKey.getBytes(StandardCharsets.UTF_8);
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(org.springframework.boot.ApplicationArguments args) {
        seed("mother", "Kamala Perera", CLUB, "PATIENT", "m1");
        seed("clinical", "Dr. Asela Ranasinghe", CLUB, "DOCTOR", null);
        seed("midwife", "N. Jayawardena", CLUB, "MIDWIFE", null);
        seed("admin", "Ruwan Dissanayake", "Regional office", "ADMIN", null);
    }

    private void seed(String persona, String name, String clinic, String role, String patient) {
        var existing = find("u.demo_persona = ?", persona);
        if (existing == null) {
            createAccount(name, persona + "@demo.adhya.test", clinic, role, persona, patient);
        } else {
            // Only the four launcher accounts use the workbench-generated password.
            var hash = db.sql("SELECT password_hash FROM iam_users WHERE id = ?")
                .param(existing.id()).query(String.class).single();
            if (!passwords.matches(demoPassword, hash)) {
                db.sql("UPDATE iam_users SET password_hash = ? WHERE id = ?")
                    .params(passwords.encode(demoPassword), existing.id()).update();
            }
        }
    }

    void requireGateway(HttpServletRequest request) {
        String supplied = request.getHeader("X-Adhya-Gateway");
        if (supplied == null || !MessageDigest.isEqual(gatewayKey, supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    User current(HttpServletRequest request) {
        requireGateway(request);
        HttpSession session = request.getSession(false);
        Object account = session == null ? null : session.getAttribute(SESSION_USER);
        String authorization = request.getHeader("Authorization");
        if (account == null && authorization != null && authorization.startsWith("Bearer "))
            account = tokens.subject(authorization.substring(7));
        User user = account instanceof UUID id ? find("u.id = ?", id) : null;
        if (user == null || !user.enabled() || user.locked()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Choose a demo account to continue.");
        }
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

    User login(HttpServletRequest request, String persona, String email, String password) {
        requireGateway(request);
        if (persona == null && db.sql("""
            SELECT count(*) FROM iam_audit_events WHERE event_type='LOGIN' AND outcome='DENIED'
                AND occurred_at > now()-interval '1 minute'
            """).query(Integer.class).single() >= 12) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Try again in a minute.");
        }
        User user = persona == null ? find("u.email = ?", email.toLowerCase(Locale.ROOT))
            : find("u.demo_persona = ?", persona);
        boolean allowed = user != null && user.enabled() && !user.locked();
        if (allowed && persona == null) {
            String hash = db.sql("SELECT password_hash FROM iam_users WHERE id = ?")
                .param(user.id()).query(String.class).single();
            allowed = passwords.matches(password, hash);
        }
        if (!allowed) {
            audit(null, "LOGIN", "DENIED", null, request);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign-in was unsuccessful.");
        }
        HttpSession previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        request.getSession(true).setAttribute(SESSION_USER, user.id());
        db.sql("UPDATE iam_users SET last_login_at = now() WHERE id = ?").param(user.id()).update();
        audit(user.id(), "LOGIN", "SUCCESS", "Session", request);
        return user;
    }

    void logout(HttpServletRequest request) {
        User user = current(request);
        HttpSession browser = request.getSession(false);
        if (browser != null) browser.invalidate();
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) tokens.end(authorization.substring(7));
        audit(user.id(), "LOGOUT", "SUCCESS", "Session", request);
    }

    List<Map<String, Object>> users() {
        return db.sql(USERS + " ORDER BY u.created_at, u.email LIMIT 200")
            .query((rs, row) -> readUser(rs)).list().stream().map(User::view).toList();
    }

    @Transactional
    User create(String name, String email, String clinic, String role, HttpServletRequest request) {
        User actor = admin(request);
        User user = createAccount(name, email, clinic, role, null, null);
        audit(actor.id(), "CREATE", "SUCCESS", "User/" + user.id(), request);
        return user;
    }

    @Transactional
    User edit(UUID id, String name, String email, String clinic, String role, Boolean enabled,
              HttpServletRequest request) {
        User actor = admin(request);
        db.sql("SELECT id FROM iam_users WHERE id = ? FOR UPDATE").param(id).query(UUID.class).optional();
        User target = find("u.id = ?", id);
        if (target == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if ((actor.id().equals(id) && (Boolean.FALSE.equals(enabled)
                || role != null && !role.equals("ADMIN")))
                || (target.persona() != null && role != null && !role.equals(target.role()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This change would break a demo sign-in.");
        }
        db.sql("""
            UPDATE iam_users SET display_name = coalesce(?,display_name), email = coalesce(?,email),
              clinic = coalesce(?,clinic), enabled = coalesce(?,enabled), updated_at = now() WHERE id = ?
            """).params(name, email == null ? null : email.toLowerCase(Locale.ROOT), clinic, enabled, id).update();
        if (role != null && !role.equals(target.role())) assign(id, role);
        audit(actor.id(), enabled == null ? "UPDATE" : enabled ? "REACTIVATE" : "SUSPEND",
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

    private User createAccount(String name, String email, String clinic, String role,
                               String persona, String patient) {
        UUID id = UUID.randomUUID();
        db.sql("""
            INSERT INTO iam_users(id, username, email, password_hash, display_name, clinic, demo_persona, demo_patient_id)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """).params(id, id.toString(), email.toLowerCase(Locale.ROOT), passwords.encode(demoPassword),
                name, clinic, persona, patient).update();
        assign(id, role);
        return find("u.id = ?", id);
    }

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
            rs.getString("clinic"), uiRole(rs.getString("code")), rs.getString("demo_persona"),
            rs.getString("demo_patient_id"), rs.getBoolean("enabled"), rs.getBoolean("locked"),
            lastLogin == null ? null : lastLogin.toInstant());
    }

    private static String uiRole(String code) {
        return switch (code) {
            case "MOTHER_CAREGIVER" -> "PATIENT";
            case "CLINIC_STAFF" -> "NURSE";
            default -> code;
        };
    }

    record User(UUID id, String email, String name, String clinic, String role, String persona,
                String patientId, boolean enabled, boolean locked, Instant lastLogin) {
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
            api.put("persona", persona);
            return api;
        }
    }
}
