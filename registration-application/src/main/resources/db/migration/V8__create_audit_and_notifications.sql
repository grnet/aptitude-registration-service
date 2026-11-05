CREATE TABLE audit_log (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    at timestamptz NOT NULL,
    actor_type actor_type NOT NULL,
    actor uuid REFERENCES representatives(id),
    registrar text,
    action text NOT NULL,
    organization uuid REFERENCES organizations(id),
    representative uuid REFERENCES representatives(id),
    application uuid REFERENCES applications(id),
    record uuid REFERENCES registration_records(id),
    certificate uuid REFERENCES registration_certificates(id),
    details jsonb NOT NULL DEFAULT '{}',
    CHECK ((actor_type = 'representative') = (actor IS NOT NULL)),
    CHECK ((actor_type = 'registrar') = (registrar IS NOT NULL))
);
CREATE INDEX audit_log_org_at_idx ON audit_log (organization, at, id);
CREATE FUNCTION reject_audit_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$;
CREATE TRIGGER audit_log_immutable BEFORE UPDATE OR DELETE ON audit_log
FOR EACH ROW EXECUTE FUNCTION reject_audit_mutation();

CREATE TABLE notifications (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    audit_entry bigint NOT NULL REFERENCES audit_log(id),
    recipient uuid NOT NULL REFERENCES representatives(id),
    template text NOT NULL,
    subject text NOT NULL,
    body text NOT NULL,
    code uuid REFERENCES codes(id),
    created_at timestamptz NOT NULL,
    next_attempt_at timestamptz NOT NULL,
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    lease_token uuid,
    lease_until timestamptz,
    sent_at timestamptz,
    finished_at timestamptz,
    last_error text,
    UNIQUE(audit_entry, recipient),
    CHECK ((lease_token IS NULL) = (lease_until IS NULL))
);
CREATE INDEX notifications_due_idx ON notifications(next_attempt_at, id)
WHERE finished_at IS NULL;