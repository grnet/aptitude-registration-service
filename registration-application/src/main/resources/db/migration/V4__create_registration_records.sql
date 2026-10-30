CREATE TYPE record_state AS ENUM (
    'published',
    'removed'
);

CREATE TABLE registration_records (
      id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
      wrp_id                  text NOT NULL CHECK (wrp_id <> ''),
      organization            uuid NOT NULL REFERENCES organizations(id),
      state                   record_state NOT NULL DEFAULT 'published',
      current_version         uuid,
      published_at            timestamptz NOT NULL DEFAULT now(),
      updated_at              timestamptz NOT NULL DEFAULT now(),
      removed_at              timestamptz,
      removed_by_application  uuid REFERENCES applications(id),
      removed_by_registrar    text,
      removal_reason          text,

      CONSTRAINT registration_records_removed_ck CHECK (
          (
              state = 'published'
                  AND removed_at IS NULL
                  AND removed_by_application IS NULL
                  AND removed_by_registrar IS NULL
              )
              OR
          (
              state = 'removed'
                  AND removed_at IS NOT NULL
                  AND (
                  (removed_by_application IS NULL)
                      <>
                  (removed_by_registrar IS NULL)
                  )
              )
          )
);

CREATE UNIQUE INDEX registration_records_published_wrp_id
    ON registration_records (wrp_id)
    WHERE state = 'published';

CREATE INDEX registration_records_organization_idx
    ON registration_records (organization)
    WHERE state = 'published';

ALTER TABLE applications
    ADD CONSTRAINT applications_target_record_fk
        FOREIGN KEY (target_record)
            REFERENCES registration_records(id);