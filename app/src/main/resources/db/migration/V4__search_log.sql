-- Every search: who, when, what, and how many hits. An entry is written before the search runs and
-- completed once when it returns. The triggers below refuse deletes, truncation and any other
-- change, so a mistake in the application cannot erase or rewrite the record. They do not stop the
-- database owner, who can drop them; tamper evidence against that comes with a hash-chained log.
CREATE TABLE search_log (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    searched_at  TIMESTAMPTZ NOT NULL,
    subject      TEXT        NOT NULL,
    username     TEXT,
    query        TEXT        NOT NULL,
    result_count INTEGER     CHECK (result_count >= 0),
    finished_at  TIMESTAMPTZ,
    CHECK ((result_count IS NULL) = (finished_at IS NULL))
);

CREATE FUNCTION search_log_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION 'search_log is append-only: % is not allowed', TG_OP;
    END IF;
    IF OLD.finished_at IS NOT NULL
        OR NEW.id <> OLD.id
        OR NEW.searched_at <> OLD.searched_at
        OR NEW.subject <> OLD.subject
        OR NEW.username IS DISTINCT FROM OLD.username
        OR NEW.query <> OLD.query THEN
        RAISE EXCEPTION 'search_log entries can only be completed, once';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER search_log_no_change
    BEFORE UPDATE OR DELETE ON search_log
    FOR EACH ROW EXECUTE FUNCTION search_log_guard();

CREATE TRIGGER search_log_no_truncate
    BEFORE TRUNCATE ON search_log
    FOR EACH STATEMENT EXECUTE FUNCTION search_log_guard();
