CREATE TABLE iam_permissions_v2_seed_guard (
    id INTEGER PRIMARY KEY CHECK (id = 1)
);

INSERT INTO iam_permissions (id, code, description) VALUES
    ('20000000-0000-4000-8000-000000000001', 'PATIENT_CREATE', 'Create patient registration records'),
    ('20000000-0000-4000-8000-000000000002', 'PATIENT_READ', 'Read patient records subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000003', 'PATIENT_UPDATE', 'Update patient records subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000004', 'PATIENT_SELF_READ', 'Read the authenticated mother or caregiver own record'),
    ('20000000-0000-4000-8000-000000000005', 'CHILD_LINKED_READ', 'Read a child record linked to the authenticated caregiver'),
    ('20000000-0000-4000-8000-000000000006', 'PREGNANCY_CREATE', 'Create pregnancy records'),
    ('20000000-0000-4000-8000-000000000007', 'PREGNANCY_READ', 'Read pregnancy records subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000008', 'PREGNANCY_UPDATE', 'Update pregnancy records subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000009', 'OBSERVATION_CREATE', 'Create clinical observations'),
    ('20000000-0000-4000-8000-000000000010', 'OBSERVATION_READ', 'Read clinical observations subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000011', 'CHILD_CREATE', 'Create child records'),
    ('20000000-0000-4000-8000-000000000012', 'CHILD_READ', 'Read child records subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000013', 'CHILD_UPDATE', 'Update child records subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000014', 'APPOINTMENT_CREATE', 'Create appointments'),
    ('20000000-0000-4000-8000-000000000015', 'APPOINTMENT_READ', 'Read appointments subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000016', 'APPOINTMENT_UPDATE', 'Update appointments'),
    ('20000000-0000-4000-8000-000000000017', 'APPOINTMENT_SELF_READ', 'Read own or linked caregiver appointments'),
    ('20000000-0000-4000-8000-000000000018', 'APPOINTMENT_SELF_CREATE', 'Request an appointment for self or linked child'),
    ('20000000-0000-4000-8000-000000000019', 'VACCINATION_READ', 'Read vaccination records subject to patient-scope authorization'),
    ('20000000-0000-4000-8000-000000000020', 'VACCINATION_UPDATE', 'Record or update vaccination administration subject to authorization'),
    ('20000000-0000-4000-8000-000000000021', 'USER_CREATE', 'Create IAM user accounts'),
    ('20000000-0000-4000-8000-000000000022', 'USER_READ', 'Read IAM user account metadata'),
    ('20000000-0000-4000-8000-000000000023', 'USER_UPDATE', 'Update IAM user account metadata'),
    ('20000000-0000-4000-8000-000000000024', 'USER_DEACTIVATE', 'Deactivate IAM user accounts'),
    ('20000000-0000-4000-8000-000000000025', 'ROLE_MANAGE', 'Manage role assignments'),
    ('20000000-0000-4000-8000-000000000026', 'PERMISSION_MANAGE', 'Manage permission grants'),
    ('20000000-0000-4000-8000-000000000027', 'AUDIT_READ', 'Read IAM security audit events');

INSERT INTO iam_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM iam_roles r
JOIN iam_permissions p ON p.code IN (
    'PATIENT_READ', 'PREGNANCY_READ', 'PREGNANCY_UPDATE',
    'OBSERVATION_CREATE', 'OBSERVATION_READ', 'CHILD_READ',
    'APPOINTMENT_READ', 'APPOINTMENT_UPDATE',
    'VACCINATION_READ', 'VACCINATION_UPDATE'
)
WHERE r.code = 'DOCTOR';

INSERT INTO iam_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM iam_roles r
JOIN iam_permissions p ON p.code IN (
    'PATIENT_CREATE', 'PATIENT_READ',
    'PREGNANCY_CREATE', 'PREGNANCY_READ', 'PREGNANCY_UPDATE',
    'OBSERVATION_CREATE', 'OBSERVATION_READ',
    'CHILD_CREATE', 'CHILD_READ', 'CHILD_UPDATE',
    'APPOINTMENT_CREATE', 'APPOINTMENT_READ', 'APPOINTMENT_UPDATE',
    'VACCINATION_READ', 'VACCINATION_UPDATE'
)
WHERE r.code = 'MIDWIFE';

INSERT INTO iam_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM iam_roles r
JOIN iam_permissions p ON p.code IN (
    'PATIENT_SELF_READ', 'CHILD_LINKED_READ',
    'APPOINTMENT_SELF_READ', 'APPOINTMENT_SELF_CREATE'
)
WHERE r.code = 'MOTHER_CAREGIVER';

INSERT INTO iam_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM iam_roles r
JOIN iam_permissions p ON p.code IN (
    'PATIENT_CREATE', 'PATIENT_READ',
    'APPOINTMENT_CREATE', 'APPOINTMENT_READ', 'APPOINTMENT_UPDATE'
)
WHERE r.code = 'CLINIC_STAFF';

INSERT INTO iam_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM iam_roles r
JOIN iam_permissions p ON p.code IN (
    'USER_CREATE', 'USER_READ', 'USER_UPDATE', 'USER_DEACTIVATE',
    'ROLE_MANAGE', 'PERMISSION_MANAGE', 'AUDIT_READ'
)
WHERE r.code = 'ADMIN';

DROP TABLE iam_permissions_v2_seed_guard;
