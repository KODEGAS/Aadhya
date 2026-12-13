CREATE UNIQUE INDEX unique_clinic_name ON record_projection (lower(payload->>'name')) WHERE kind = 'clinics';
