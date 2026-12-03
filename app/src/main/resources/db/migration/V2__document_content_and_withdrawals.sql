-- The original bytes, stored once per SHA-256. A document row points at its bytes by hash, so the
-- hash in the row can always be checked against the bytes it names.
CREATE TABLE document_content (
    content_hash CHAR(64)    PRIMARY KEY CHECK (content_hash ~ '^[0-9a-f]{64}$'),
    bytes        BYTEA       NOT NULL,
    stored_at    TIMESTAMPTZ NOT NULL
);

ALTER TABLE document
    ADD CONSTRAINT document_content_fk
    FOREIGN KEY (content_hash) REFERENCES document_content (content_hash);

-- When the source withdrew the document. The originals stay as evidence; the index drops it.
ALTER TABLE document ADD COLUMN withdrawn_at TIMESTAMPTZ;

CREATE INDEX document_source_id ON document (source, source_id);
