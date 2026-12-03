-- Text extracted from each original, keyed by the original's SHA-256. The text's own SHA-256 and
-- the extractor's name and version make every derived text traceable to the bytes and the tool.
CREATE TABLE document_text (
    content_hash CHAR(64)    PRIMARY KEY REFERENCES document_content (content_hash),
    status       TEXT        NOT NULL
        CHECK (status IN ('EXTRACTED', 'TRUNCATED', 'EMPTY', 'FAILED', 'TIMED_OUT')),
    text         TEXT        NOT NULL,
    text_hash    CHAR(64)    NOT NULL CHECK (text_hash ~ '^[0-9a-f]{64}$'),
    extractor    TEXT        NOT NULL,
    problem      TEXT,
    extracted_at TIMESTAMPTZ NOT NULL
);

-- When a stored version reached the index. A version stored but never indexed, because a run
-- stopped in between, is indexed by the next run that sees it. Rows from before this column are
-- left empty: whether they reached the index is not known, so they are indexed again when seen.
ALTER TABLE document ADD COLUMN indexed_at TIMESTAMPTZ;
