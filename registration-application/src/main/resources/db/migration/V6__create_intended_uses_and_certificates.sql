CREATE TYPE certificate_format AS ENUM (
    'jwt',
    'cwt',
    'x509'
);

CREATE TYPE certificate_status AS ENUM (
    'valid',
    'revoked'
);

CREATE TABLE intended_uses (
                               id                       uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                               record                   uuid NOT NULL
                                   REFERENCES registration_records(id),
                               intended_use_identifier  text NOT NULL UNIQUE
                                   CHECK (intended_use_identifier <> ''),
                               created_at               date NOT NULL,
                               revoked_at               date,
                               first_version            uuid NOT NULL
                                   REFERENCES record_versions(id),
                               last_modified_version    uuid NOT NULL
                                   REFERENCES record_versions(id),
                               content_sha256           bytea NOT NULL,

                               CONSTRAINT intended_uses_dates_ck
                                   CHECK (
                                       revoked_at IS NULL
                                           OR revoked_at >= created_at
                                       )
);

CREATE INDEX intended_uses_record_idx
    ON intended_uses (record)
    WHERE revoked_at IS NULL;

CREATE TABLE registration_certificates (
       id                       uuid PRIMARY KEY DEFAULT gen_random_uuid(),
       intended_use             uuid NOT NULL
           REFERENCES intended_uses(id),
       certificate_identifier   text,
       format                   certificate_format NOT NULL,
       value                    text NOT NULL
           CHECK (value <> ''),
       value_sha256             bytea NOT NULL UNIQUE,
       issued_at                timestamptz NOT NULL,
       status                   certificate_status NOT NULL
                                                 DEFAULT 'valid',
       revoked_at               timestamptz,
       recorded_at              timestamptz NOT NULL DEFAULT now(),
       recorded_by              text NOT NULL
           CHECK (recorded_by <> ''),
       revocation_recorded_at   timestamptz,
       revocation_recorded_by   text,

       CONSTRAINT registration_certificates_revoked_ck
           CHECK (
               (
                   status = 'valid'
                       AND revoked_at IS NULL
                       AND revocation_recorded_at IS NULL
                       AND revocation_recorded_by IS NULL
                   )
                   OR
               (
                   status = 'revoked'
                       AND revoked_at IS NOT NULL
                       AND revocation_recorded_at IS NOT NULL
                       AND revocation_recorded_by IS NOT NULL
                       AND revocation_recorded_by <> ''
                   )
               ),

       CONSTRAINT registration_certificates_dates_ck
           CHECK (
               revoked_at IS NULL
                   OR revoked_at >= issued_at
               )
);

CREATE INDEX registration_certificates_intended_use_idx
    ON registration_certificates (intended_use);