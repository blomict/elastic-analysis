-- Every collected document: where it came from, when, and the SHA-256 of its original bytes.
CREATE TABLE document (
    id           UUID        PRIMARY KEY,
    source       TEXT        NOT NULL,
    source_id    TEXT        NOT NULL,
    source_url   TEXT        NOT NULL,
    content_hash CHAR(64)    NOT NULL CHECK (content_hash ~ '^[0-9a-f]{64}$'),
    media_type   TEXT        NOT NULL,
    collected_at TIMESTAMPTZ NOT NULL,
    UNIQUE (source, source_id, content_hash)
);

-- Where each source's collection resumes: a SyncFeed next link, a last-modified date, an RSS date.
CREATE TABLE ingest_cursor (
    source     TEXT        PRIMARY KEY,
    position   TEXT        NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
