-- A case: a named investigation with a stated purpose, the analysts who work on it, and a fixed
-- end. Searching is only allowed inside an open case the analyst belongs to. A case can be
-- closed, once; its purpose, members and end cannot be changed after it is opened.
CREATE TABLE investigation_case (
    id         UUID        PRIMARY KEY,
    reference  TEXT        NOT NULL UNIQUE,
    title      TEXT        NOT NULL,
    purpose    TEXT        NOT NULL,
    opened_by  TEXT        NOT NULL,
    opened_at  TIMESTAMPTZ NOT NULL,
    closes_at  TIMESTAMPTZ NOT NULL,
    closed_by  TEXT,
    closed_at  TIMESTAMPTZ,
    CHECK (closes_at > opened_at AND closes_at <= opened_at + INTERVAL '366 days'),
    CHECK ((closed_by IS NULL) = (closed_at IS NULL))
);

CREATE TABLE case_member (
    case_id  UUID NOT NULL REFERENCES investigation_case (id),
    username TEXT NOT NULL,
    PRIMARY KEY (case_id, username)
);

CREATE FUNCTION investigation_case_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION 'cases are kept: % is not allowed', TG_OP;
    END IF;
    IF OLD.closed_at IS NOT NULL
        OR NEW.id <> OLD.id
        OR NEW.reference <> OLD.reference
        OR NEW.title <> OLD.title
        OR NEW.purpose <> OLD.purpose
        OR NEW.opened_by <> OLD.opened_by
        OR NEW.opened_at <> OLD.opened_at
        OR NEW.closes_at <> OLD.closes_at THEN
        RAISE EXCEPTION 'a case can only be closed, once';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER investigation_case_no_change
    BEFORE UPDATE OR DELETE ON investigation_case
    FOR EACH ROW EXECUTE FUNCTION investigation_case_guard();

CREATE TRIGGER investigation_case_no_truncate
    BEFORE TRUNCATE ON investigation_case
    FOR EACH STATEMENT EXECUTE FUNCTION investigation_case_guard();

CREATE FUNCTION case_member_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'case members are fixed when the case is opened: % is not allowed', TG_OP;
END;
$$;

CREATE TRIGGER case_member_no_change
    BEFORE UPDATE OR DELETE ON case_member
    FOR EACH ROW EXECUTE FUNCTION case_member_guard();

CREATE TRIGGER case_member_no_truncate
    BEFORE TRUNCATE ON case_member
    FOR EACH STATEMENT EXECUTE FUNCTION case_member_guard();

-- Every search now names its case, and a refused search is logged with the reason.
ALTER TABLE search_log
    ADD COLUMN case_id UUID REFERENCES investigation_case (id),
    ADD COLUMN refusal TEXT,
    ADD CHECK (refusal IS NULL OR (result_count IS NULL AND finished_at IS NULL));

CREATE OR REPLACE FUNCTION search_log_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION 'search_log is append-only: % is not allowed', TG_OP;
    END IF;
    IF OLD.finished_at IS NOT NULL
        OR OLD.refusal IS NOT NULL
        OR NEW.id <> OLD.id
        OR NEW.searched_at <> OLD.searched_at
        OR NEW.subject <> OLD.subject
        OR NEW.username IS DISTINCT FROM OLD.username
        OR NEW.query <> OLD.query
        OR NEW.case_id IS DISTINCT FROM OLD.case_id
        OR NEW.refusal IS DISTINCT FROM OLD.refusal THEN
        RAISE EXCEPTION 'search_log entries can only be completed, once';
    END IF;
    RETURN NEW;
END;
$$;
