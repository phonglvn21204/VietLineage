-- Explicit owner attestation; existing relationships are not inferred to be historical.
ALTER TABLE family_relationships ADD COLUMN historical_record_reason varchar(2000);
ALTER TABLE family_relationships ADD CONSTRAINT ck_relationship_historical_record
    CHECK (historical_record_reason IS NULL OR
        (relationship_type IN ('SPOUSE', 'PARTNER') AND length(btrim(historical_record_reason)) > 0));
