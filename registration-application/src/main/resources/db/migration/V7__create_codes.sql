CREATE TYPE code_kind AS ENUM (
    'registration',
    'email_change',
    'invitation'
);

CREATE TABLE codes (
   id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
   kind                code_kind NOT NULL,
   code_hash           bytea NOT NULL UNIQUE,
   representative      uuid NOT NULL
       REFERENCES representatives(id),
   new_email           citext,
   organization        uuid
       REFERENCES organizations(id),
   created_by_type     actor_type NOT NULL,
   created_by          uuid
       REFERENCES representatives(id),
   created_at          timestamptz NOT NULL DEFAULT now(),
   expires_at          timestamptz NOT NULL,
   used_at             timestamptz,
   superseded_at       timestamptz,

   CONSTRAINT codes_hash_length_ck
       CHECK (octet_length(code_hash) = 32),

   CONSTRAINT codes_kind_fields_ck
       CHECK (
           (
               kind = 'registration'
                   AND new_email IS NULL
                   AND organization IS NULL
               )
               OR
           (
               kind = 'email_change'
                   AND new_email IS NOT NULL
                   AND organization IS NULL
               )
               OR
           (
               kind = 'invitation'
                   AND new_email IS NULL
                   AND organization IS NOT NULL
               )
           ),

   CONSTRAINT codes_expiration_ck
       CHECK (expires_at > created_at),

   CONSTRAINT codes_used_at_ck
       CHECK (
           used_at IS NULL
               OR used_at >= created_at
           ),

   CONSTRAINT codes_superseded_at_ck
       CHECK (
           superseded_at IS NULL
               OR superseded_at >= created_at
           )
);

CREATE INDEX codes_representative_idx
    ON codes (representative, kind)
    WHERE used_at IS NULL
      AND superseded_at IS NULL;

CREATE UNIQUE INDEX codes_one_pending_email_change
    ON codes (representative)
    WHERE kind = 'email_change'
      AND used_at IS NULL
      AND superseded_at IS NULL;