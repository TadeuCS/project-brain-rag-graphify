CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS contract_records (
    id UUID PRIMARY KEY,
    contract_number VARCHAR(64) NOT NULL UNIQUE,
    customer_tier VARCHAR(32) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    external_envelope_id VARCHAR(128),
    s3_document_key VARCHAR(512),
    recipient_phone VARCHAR(32),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS contract_idempotency_keys (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    contract_id UUID NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS rag_feature_embeddings (
    id UUID PRIMARY KEY,
    doc_id VARCHAR(256) NOT NULL,
    content_hash CHAR(64) NOT NULL,
    feature_id VARCHAR(128) NOT NULL,
    source_path VARCHAR(512) NOT NULL,
    rule_id VARCHAR(128),
    version VARCHAR(32) NOT NULL,
    content TEXT NOT NULL,
    embedding vector(384),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Migra volumes antigos (CREATE TABLE IF NOT EXISTS nao altera tabela existente).
-- Sem NOT NULL aqui: linhas antigas ficam com NULL ate serem reindexadas.
ALTER TABLE rag_feature_embeddings
    ADD COLUMN IF NOT EXISTS doc_id VARCHAR(256),
    ADD COLUMN IF NOT EXISTS content_hash CHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS uq_rag_feature_embeddings_doc_id
    ON rag_feature_embeddings (doc_id);

CREATE INDEX IF NOT EXISTS idx_rag_feature_embeddings_cosine
    ON rag_feature_embeddings USING hnsw (embedding vector_cosine_ops);

CREATE INDEX IF NOT EXISTS idx_contract_records_status_expires
    ON contract_records (status, expires_at);
