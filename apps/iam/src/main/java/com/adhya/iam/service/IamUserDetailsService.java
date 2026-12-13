package com.adhya.iam.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IamUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbcTemplate;

    public IamUserDetailsService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        List<UserRecord> users = jdbcTemplate.query("""
            SELECT id, username, email, password_hash, enabled, locked
            FROM iam_users
            WHERE lower(username) = lower(?) OR lower(email) = lower(?)
            """,
            (rs, rowNum) -> new UserRecord(
                rs.getObject("id", UUID.class),
                rs.getString("username"),
                rs.getString("password_hash"),
                rs.getBoolean("enabled"),
                rs.getBoolean("locked")
            ),
            username, username
        );

        if (users.isEmpty()) {
            throw new UsernameNotFoundException("Invalid username or password");
        }
        if (users.size() > 1) {
            throw new IllegalStateException("IAM username/email uniqueness invariant violated");
        }

        UserRecord account = users.getFirst();
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();

        jdbcTemplate.query("""
            SELECT r.code
            FROM iam_user_roles ur
            JOIN iam_roles r ON r.id = ur.role_id
            WHERE ur.user_id = ?
            """,
            rs -> { authorities.add(new SimpleGrantedAuthority("ROLE_" + rs.getString("code"))); },
            account.id()
        );

        jdbcTemplate.query("""
            SELECT DISTINCT p.code
            FROM iam_user_roles ur
            JOIN iam_role_permissions rp ON rp.role_id = ur.role_id
            JOIN iam_permissions p ON p.id = rp.permission_id
            WHERE ur.user_id = ?
            """,
            rs -> { authorities.add(new SimpleGrantedAuthority(rs.getString("code"))); },
            account.id()
        );

        return User.withUsername(account.username())
            .password(account.passwordHash())
            .authorities(authorities)
            .disabled(!account.enabled())
            .accountLocked(account.locked())
            .build();
    }

    private record UserRecord(
        UUID id,
        String username,
        String passwordHash,
        boolean enabled,
        boolean locked
    ) {
    }
}
