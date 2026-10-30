CREATE TYPE application_intent AS ENUM (
    'create',
    'edit',
    'revoke'
);

CREATE TYPE application_state AS ENUM (
    'pending',
    'accepted',
    'rejected',
    'withdrawn'
);

CREATE TYPE actor_type AS ENUM (
    'representative',
    'registrar',
    'system',
    'anonymous'
);

CREATE TABLE applications (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization        uuid NOT NULL REFERENCES organizations(id),
    intent              application_intent NOT NULL,
    state               application_state NOT NULL DEFAULT 'pending',
    wrp_id              text NOT NULL CHECK (wrp_id <> ''),
    target_record       uuid,
    data                jsonb,
    data_sha256         bytea,
    submitted_by        uuid NOT NULL REFERENCES representatives(id),
    submitted_by_name   text NOT NULL CHECK (submitted_by_name <> ''),
    rejection_reason    text,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    decided_at          timestamptz,

    CONSTRAINT applications_data_ck CHECK (
      (
          intent = 'revoke'
              AND data IS NULL
              AND data_sha256 IS NULL
          )
          OR
      (
          intent <> 'revoke'
              AND data IS NOT NULL
              AND data_sha256 IS NOT NULL
          )
      ),

    CONSTRAINT applications_target_ck CHECK (
      (intent = 'create') = (target_record IS NULL)
      ),

    CONSTRAINT applications_rejection_ck CHECK (
      (state = 'rejected') =
      (rejection_reason IS NOT NULL)
      ),

    CONSTRAINT applications_final_ck CHECK (
      (state = 'pending') =
      (decided_at IS NULL)
      )
);

CREATE INDEX applications_organization_idx
    ON applications (organization, created_at DESC);

CREATE INDEX applications_pending_idx
    ON applications (state)
    WHERE state = 'pending';

CREATE INDEX applications_wrp_id_idx
    ON applications (wrp_id);

CREATE TABLE application_transitions (
     id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
     application     uuid NOT NULL REFERENCES applications(id),
     from_state      application_state,
     to_state        application_state NOT NULL,
     at              timestamptz NOT NULL DEFAULT now(),
     actor_type      actor_type NOT NULL,
     actor           uuid REFERENCES representatives(id),
     registrar       text,

     CONSTRAINT application_transitions_actor_ck CHECK (
         (
             actor_type = 'representative'
                 AND actor IS NOT NULL
                 AND registrar IS NULL
             )
             OR
         (
             actor_type = 'registrar'
                 AND actor IS NULL
                 AND registrar IS NOT NULL
                 AND registrar <> ''
             )
         ),

     CONSTRAINT application_transitions_state_ck CHECK (
         (
             from_state IS NULL
                 AND to_state = 'pending'
             )
             OR
         (
             from_state = 'pending'
                 AND to_state IN (
                                  'accepted',
                                  'rejected',
                                  'withdrawn'
                 )
             )
         )
);

CREATE INDEX application_transitions_application_idx
    ON application_transitions (application, at);