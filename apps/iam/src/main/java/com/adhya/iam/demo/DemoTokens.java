package com.adhya.iam.demo;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("workspace")
class DemoTokens {
    private static final String AUDIENCE = "adhya-workspace-api";
    private static final long ACCESS_SECONDS = 300;
    private final RSAKey key;
    private final String issuer;
    private final JdbcClient db;
    private final SecureRandom random = new SecureRandom();

    DemoTokens(JdbcClient db,
               @Value("${IAM_ISSUER:http://127.0.0.1:3000/api/v1/auth}") String issuer,
               @Value("${ADHYA_IAM_KEY_FILE:}") String path,
               @Value("${ADHYA_GATEWAY_KEY}") String gatewayKey) {
        this.db = db;
        this.issuer = issuer;
        Path target = path.isBlank()
            ? Path.of(System.getProperty("java.io.tmpdir"), "adhya-workspace-" + hash(gatewayKey).substring(0,20) + ".jwk")
            : Path.of(path);
        this.key = readOrCreateKey(target);
    }

    private RSAKey readOrCreateKey(Path target) {
        try {
            if (!Files.exists(target)) {
                RSAKey fresh = new RSAKeyGenerator(2048).keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256).keyID(UUID.randomUUID().toString()).generate();
                if (Files.getFileStore(target.toAbsolutePath().getParent()).supportsFileAttributeView("posix")) {
                    try (var channel = Files.newByteChannel(target, Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))) {
                        var data = StandardCharsets.UTF_8.encode(fresh.toJSONString());
                        while (data.hasRemaining()) channel.write(data);
                    }
                } else {
                    Files.writeString(target,fresh.toJSONString(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
                }
            }
            return RSAKey.parse(Files.readString(target));
        } catch (IOException | java.text.ParseException | JOSEException ex) {
            throw new IllegalStateException("Unable to initialize the local demo signing key.",ex);
        }
    }

    Map<String,Object> jwks() { return new JWKSet(key.toPublicJWK()).toJSONObject(); }

    @Transactional
    Map<String,Object> issue(UUID user, long version) {
        boolean current = db.sql("""
            SELECT id FROM iam_users WHERE id=? AND auth_version=? AND enabled AND NOT locked
                AND NOT password_change_required FOR SHARE
            """).params(user, version).query(UUID.class).optional().isPresent();
        if (!current) throw unauthorized();
        UUID session = UUID.randomUUID();
        db.sql("""
            INSERT INTO iam_sessions(id,user_id,expires_at) VALUES (?, ?, now()+interval '8 hours')
            """).params(session,user).update();
        var refresh = storeRefresh(session);
        return response(user,session,refresh.value());
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    Map<String,Object> rotate(String presented) {
        var token = db.sql("""
            SELECT t.id,t.session_id,s.user_id,t.consumed_at IS NOT NULL AS consumed,
                (t.expires_at > now() AND t.revoked_at IS NULL AND s.expires_at > now() AND s.revoked_at IS NULL
                  AND u.enabled AND NOT u.locked) AS active
            FROM iam_refresh_tokens t
            JOIN iam_sessions s ON s.id=t.session_id JOIN iam_users u ON u.id=s.user_id
            WHERE t.token_hash = ? FOR UPDATE OF t,s
            """).param(hash(presented)).query((rs,row) -> new Rotation(rs.getObject("id",UUID.class),
                rs.getObject("session_id",UUID.class),rs.getObject("user_id",UUID.class),
                rs.getBoolean("consumed"),rs.getBoolean("active"))).optional().orElse(null);
        if (token == null || !token.active()) throw unauthorized();
        if (token.consumed()) {
            revoke(token.session(),"REFRESH_REUSE");
            throw unauthorized();
        }
        var next = storeRefresh(token.session());
        db.sql("UPDATE iam_refresh_tokens SET consumed_at=now(), replaced_by=? WHERE id=?")
            .params(next.id(),token.id()).update();
        return response(token.user(),token.session(),next.value());
    }

    @Transactional
    void end(String token) { revoke(parse(token).session(),"LOGOUT"); }

    UUID subject(String token) {
        var access = parse(token);
        boolean active = db.sql("""
            SELECT EXISTS(SELECT 1 FROM iam_sessions s JOIN iam_users u ON u.id=s.user_id
              WHERE s.id=? AND s.user_id=? AND s.revoked_at IS NULL AND s.expires_at > now()
                AND u.enabled AND NOT u.locked)
            """).params(access.session(),access.user()).query(Boolean.class).single();
        if (!active) throw unauthorized();
        return access.user();
    }

    private Access parse(String value) {
        try {
            SignedJWT jwt = SignedJWT.parse(value);
            var claims = jwt.getJWTClaimsSet();
            if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm())
                || !key.getKeyID().equals(jwt.getHeader().getKeyID())
                || !jwt.verify(new RSASSAVerifier(key.toRSAPublicKey()))
                || !issuer.equals(claims.getIssuer()) || !claims.getAudience().equals(List.of(AUDIENCE))
                || claims.getExpirationTime() == null || !claims.getExpirationTime().toInstant().isAfter(Instant.now()))
                throw unauthorized();
            return new Access(UUID.fromString(claims.getSubject()),UUID.fromString(claims.getStringClaim("sid")));
        } catch (java.text.ParseException | JOSEException | IllegalArgumentException ex) {
            throw unauthorized();
        }
    }

    private Map<String,Object> response(UUID user,UUID session,String refresh) {
        try {
            Instant now = Instant.now();
            var claims = new JWTClaimsSet.Builder().issuer(issuer).audience(AUDIENCE).subject(user.toString())
                .claim("sid",session.toString()).jwtID(UUID.randomUUID().toString()).issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(ACCESS_SECONDS))).build();
            var signed = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID())
                .type(JOSEObjectType.JWT).build(),claims);
            signed.sign(new RSASSASigner(key));
            return Map.of("token_type","Bearer","access_token",signed.serialize(),"expires_in",ACCESS_SECONDS,
                "refresh_token",refresh);
        } catch (JOSEException ex) { throw new IllegalStateException("Could not issue demo token.",ex); }
    }

    private Refresh storeRefresh(UUID session) {
        byte[] secret = new byte[48];
        random.nextBytes(secret);
        var token = new Refresh(UUID.randomUUID(),Base64.getUrlEncoder().withoutPadding().encodeToString(secret));
        db.sql("""
            INSERT INTO iam_refresh_tokens(id,session_id,token_hash,expires_at)
            SELECT ?,id,?,expires_at FROM iam_sessions WHERE id=?
            """).params(token.id(),hash(token.value()),session).update();
        return token;
    }

    private void revoke(UUID session,String reason) {
        db.sql("UPDATE iam_sessions SET revoked_at=now(),revoke_reason=? WHERE id=? AND revoked_at IS NULL")
            .params(reason,session).update();
        db.sql("UPDATE iam_refresh_tokens SET revoked_at=now() WHERE session_id=? AND revoked_at IS NULL")
            .param(session).update();
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private static ResponseStatusException unauthorized() { return new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid demo token."); }
    private record Rotation(UUID id,UUID session,UUID user,boolean consumed,boolean active) {}
    private record Refresh(UUID id,String value) {}
    private record Access(UUID user,UUID session) {}
}
