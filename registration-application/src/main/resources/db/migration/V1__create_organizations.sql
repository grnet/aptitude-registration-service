CREATE EXTENSION IF NOT EXISTS citext;

CREATE TABLE organizations (
        id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
        organization_id text NOT NULL CHECK (organization_id <> ''),
        name            text NOT NULL CHECK (name <> ''),
        legal_name      text,
        street          text,
        city            text,
        postal_code     text,
        country         char(2) CHECK (country ~ '^[A-Z]{2}$'),
        website         text,
        contact_email   citext,
        created_at      timestamptz NOT NULL DEFAULT now(),
        updated_at      timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT organizations_organization_id_key
        UNIQUE (organization_id)
);