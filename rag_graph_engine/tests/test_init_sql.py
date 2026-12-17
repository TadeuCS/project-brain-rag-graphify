"""Testes do esquema Postgres (init.sql) para migração de volumes antigos."""

from pathlib import Path

INIT_SQL = (Path(__file__).resolve().parents[2] / "infra" / "postgres" / "init.sql").read_text()


def test_init_sql_alters_existing_table_with_new_columns():
    """Volumes antigos recebem doc_id e content_hash via ALTER TABLE ... IF NOT EXISTS."""
    assert "ALTER TABLE rag_feature_embeddings" in INIT_SQL
    assert "ADD COLUMN IF NOT EXISTS doc_id VARCHAR(256)" in INIT_SQL
    assert "ADD COLUMN IF NOT EXISTS content_hash CHAR(64)" in INIT_SQL


def test_init_sql_creates_unique_index_on_doc_id():
    """O ON CONFLICT (doc_id) exige um índice único criado de forma idempotente."""
    assert "CREATE UNIQUE INDEX IF NOT EXISTS" in INIT_SQL
    assert "ON rag_feature_embeddings (doc_id)" in INIT_SQL


def test_init_sql_alter_does_not_force_not_null():
    """O ALTER não usa NOT NULL, para não falhar com linhas antigas."""
    start = INIT_SQL.index("ALTER TABLE rag_feature_embeddings")
    alter = INIT_SQL[start : INIT_SQL.index(";", start)]
    assert "NOT NULL" not in alter
