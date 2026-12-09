package org.adhya.maternal.registration;

import java.time.Year;
import java.time.ZoneOffset;
import java.util.Locale;
import org.adhya.maternal.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.EmptyResultDataAccessException;

@Repository
public class RegistrationCommandRepository {
    private static final RowMapper<RegistrationCommand> COMMAND_MAPPER = (rs, row) -> new RegistrationCommand(
            rs.getString("opd_identifier"), rs.getString("fhir_patient_id"),
            "COMPLETED".equals(rs.getString("state")));

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public RegistrationCommandRepository(JdbcTemplate jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    public RegistrationCommand begin(String subject, String keyHash, String requestHash) {
        return transaction.execute(status -> {
            RegistrationCommand existing = find(subject, keyHash);
            if (existing != null) {
                ensureSameRequest(subject, keyHash, requestHash);
                return existing;
            }

            int year = Year.now(ZoneOffset.UTC).getValue();
            Long sequence = jdbc.queryForObject("""
                    INSERT INTO opd_sequences (sequence_year, last_value) VALUES (?, 1)
                    ON CONFLICT (sequence_year) DO UPDATE SET last_value = opd_sequences.last_value + 1
                    RETURNING last_value
                    """, Long.class, year);
            String opd = String.format(Locale.ROOT, "OPD-%d-%06d", year, sequence);
            jdbc.update("""
                    INSERT INTO registration_commands
                        (caller_subject, idempotency_key_hash, request_hash, opd_identifier, state)
                    VALUES (?, ?, ?, ?, 'PENDING')
                    ON CONFLICT (caller_subject, idempotency_key_hash) DO NOTHING
                    """, subject, keyHash, requestHash, opd);

            RegistrationCommand command = find(subject, keyHash);
            ensureSameRequest(subject, keyHash, requestHash);
            return command;
        });
    }

    public void completeAndAudit(String subject, String keyHash, String fhirPatientId, String clinicId) {
        transaction.executeWithoutResult(status -> {
            int updated = jdbc.update("""
                    UPDATE registration_commands SET fhir_patient_id = ?, state = 'COMPLETED',
                        completed_at = CURRENT_TIMESTAMP
                    WHERE caller_subject = ? AND idempotency_key_hash = ? AND state = 'PENDING'
                    """, fhirPatientId, subject, keyHash);
            if (updated == 0) {
                RegistrationCommand command = find(subject, keyHash);
                if (command == null || !command.completed() || !fhirPatientId.equals(command.fhirPatientId())) {
                    throw new IllegalStateException("Registration command state could not be completed.");
                }
                return;
            }
            insertAudit(subject, "PATIENT_REGISTERED", fhirPatientId, clinicId);
        });
    }

    public void recordRead(String subject, String fhirPatientId, String clinicId) {
        jdbc.update("""
                INSERT INTO maternal_audit_events (actor_subject, action, fhir_patient_id, clinic_organization_id)
                VALUES (?, 'PATIENT_READ', ?, ?)
                """, subject, fhirPatientId, clinicId);
    }

    private void insertAudit(String subject, String action, String fhirPatientId, String clinicId) {
        jdbc.update("""
                INSERT INTO maternal_audit_events (actor_subject, action, fhir_patient_id, clinic_organization_id)
                VALUES (?, ?, ?, ?)
                """, subject, action, fhirPatientId, clinicId);
    }

    private RegistrationCommand find(String subject, String keyHash) {
        try {
            return jdbc.queryForObject("""
                    SELECT opd_identifier, fhir_patient_id, state FROM registration_commands
                    WHERE caller_subject = ? AND idempotency_key_hash = ?
                    """, COMMAND_MAPPER, subject, keyHash);
        } catch (EmptyResultDataAccessException ignored) {
            return null;
        }
    }

    private void ensureSameRequest(String subject, String keyHash, String requestHash) {
        String stored = jdbc.queryForObject("""
                SELECT request_hash FROM registration_commands
                WHERE caller_subject = ? AND idempotency_key_hash = ?
                """, String.class, subject, keyHash);
        if (!requestHash.equals(stored)) {
            throw new ApiException(HttpStatus.CONFLICT, "conflict",
                    "The idempotency key was already used with a different request.");
        }
    }
}
