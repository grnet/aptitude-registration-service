CREATE TABLE representatives (
     id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
     keycloak_id     uuid NOT NULL UNIQUE,
     email           citext NOT NULL,
     first_name      text NOT NULL,
     last_name       text NOT NULL,
     email_verified  boolean NOT NULL DEFAULT false,
     active          boolean NOT NULL DEFAULT true,
     organization    uuid REFERENCES organizations(id),
     joined_at       timestamptz,
     created_at      timestamptz NOT NULL DEFAULT now(),
     updated_at      timestamptz NOT NULL DEFAULT now(),
     synced_at       timestamptz NOT NULL DEFAULT now(),

     CONSTRAINT representatives_email_key
         UNIQUE (email),

     CONSTRAINT representatives_membership_ck
         CHECK (
             (organization IS NULL) = (joined_at IS NULL)
             )
);

CREATE INDEX representatives_organization_idx
    ON representatives (organization);