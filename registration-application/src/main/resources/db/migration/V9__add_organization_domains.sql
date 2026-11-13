ALTER TABLE organizations ADD COLUMN listed boolean NOT NULL DEFAULT false;
CREATE TABLE organization_domains (
      domain citext PRIMARY KEY,
      organization uuid NOT NULL REFERENCES organizations(id),
      CHECK (domain::text = lower(domain::text)),
    CHECK (domain::text <> '' AND position('@' IN domain::text) = 0)
);
CREATE INDEX organization_domains_organization_idx ON organization_domains(organization);