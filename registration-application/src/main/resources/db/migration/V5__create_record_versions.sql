CREATE TABLE record_versions (
     id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
     record                  uuid NOT NULL
         REFERENCES registration_records(id),
     version                 integer NOT NULL
         CHECK (version > 0),
     application             uuid NOT NULL UNIQUE
         REFERENCES applications(id),
     organization_id         text NOT NULL
         CHECK (organization_id <> ''),
     data                    jsonb NOT NULL,
     data_sha256             bytea NOT NULL,
     reviewed_sha256         bytea NOT NULL,
     organization_snapshot   jsonb NOT NULL,
     base_sha256             bytea NOT NULL,
     accepted_by             text NOT NULL
         CHECK (accepted_by <> ''),
     created_at              timestamptz NOT NULL DEFAULT now(),

     CONSTRAINT record_versions_record_version_key
         UNIQUE (record, version),

     CONSTRAINT record_versions_data_object_ck
         CHECK (jsonb_typeof(data) = 'object'),

     CONSTRAINT record_versions_organization_snapshot_object_ck
         CHECK (
             jsonb_typeof(organization_snapshot) = 'object'
             )
);

ALTER TABLE registration_records
    ADD CONSTRAINT registration_records_current_version_fk
        FOREIGN KEY (current_version)
            REFERENCES record_versions(id)
            DEFERRABLE INITIALLY DEFERRED;

CREATE INDEX record_versions_organization_id_idx
    ON record_versions (organization_id);

CREATE INDEX record_versions_data_gin
    ON record_versions
    USING gin (data jsonb_path_ops);

CREATE FUNCTION reject_record_version_mutation()
    RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'record_versions are immutable';
RETURN NULL;
END;
$$;

CREATE TRIGGER record_versions_immutable
    BEFORE UPDATE OR DELETE
ON record_versions
    FOR EACH ROW
    EXECUTE FUNCTION reject_record_version_mutation();