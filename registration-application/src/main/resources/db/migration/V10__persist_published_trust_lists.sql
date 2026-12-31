CREATE TABLE published_trust_list_sync (
    id smallint PRIMARY KEY CHECK (id = 1),
    collected_at timestamptz
);
INSERT INTO published_trust_list_sync(id) VALUES (1);

CREATE TABLE published_trust_list_organizations (
    source_key text PRIMARY KEY,
    organization uuid NOT NULL UNIQUE REFERENCES organizations(id),
    website text NOT NULL,
    last_seen_at timestamptz NOT NULL
);

CREATE TABLE published_trust_list_entries (
    fingerprint char(64) PRIMARY KEY,
    organization uuid NOT NULL REFERENCES organizations(id),
    content jsonb NOT NULL CHECK (jsonb_typeof(content) = 'object'),
    collected_at timestamptz NOT NULL
);
CREATE INDEX published_trust_list_entries_organization_idx
    ON published_trust_list_entries(organization);

CREATE TABLE published_trust_list_entry_sources (
    fingerprint char(64) NOT NULL REFERENCES published_trust_list_entries(fingerprint) ON DELETE CASCADE,
    source_uri text NOT NULL,
    PRIMARY KEY (fingerprint, source_uri)
);
