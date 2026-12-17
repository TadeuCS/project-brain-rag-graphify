"""Testes do indexador CLI."""

from pathlib import Path

from embeddings import HashingEmbeddingProvider
from indexer import index_features, main
from vector_store import InMemoryVectorStore

FEATURES_DIR = Path(__file__).resolve().parents[2] / "domain" / "features"


def test_indexing_twice_is_idempotent():
    """A segunda execução não altera nada."""
    store = InMemoryVectorStore()
    first = index_features(FEATURES_DIR, HashingEmbeddingProvider(), store)
    second = index_features(FEATURES_DIR, HashingEmbeddingProvider(), store)
    assert first.changed == first.total > 0
    assert second.changed == 0 and second.unchanged == first.total


def test_cli_without_dsn_runs_in_memory(capsys):
    """Sem DSN o CLI roda em memória e imprime o resumo."""
    assert main(["--features-dir", str(FEATURES_DIR)]) == 0
    assert "indexados" in capsys.readouterr().out


def test_cli_missing_features_dir_fails(capsys):
    """Diretório inexistente retorna código 2."""
    assert main(["--features-dir", "/nao/existe"]) == 2


def test_cli_with_dsn_uses_pgvector_store(monkeypatch, capsys):
    """Com DSN o CLI abre a conexão psycopg e usa o PgVectorStore."""
    import sys
    import types

    calls = []

    class Conn:
        def __enter__(self):
            return self

        def __exit__(self, *exc):
            return False

        def cursor(self):
            conn = self

            class Cur:
                rowcount = 1

                def __enter__(self):
                    return self

                def __exit__(self, *exc):
                    return False

                def execute(self, sql, params=None):
                    calls.append(sql)

            return Cur()

        def commit(self):
            calls.append("commit")

    fake = types.SimpleNamespace(connect=lambda dsn: Conn())
    monkeypatch.setitem(sys.modules, "psycopg", fake)
    assert main(["--features-dir", str(FEATURES_DIR), "--dsn", "postgresql://x"]) == 0
    assert any("INSERT INTO rag_feature_embeddings" in c for c in calls)


def test_changing_embedding_model_reindexes_everything():
    """Trocar o modelo de embedding muda o hash e reindexa todos os documentos."""

    class OtherModel(HashingEmbeddingProvider):
        name = "outro-modelo-v2"

    store = InMemoryVectorStore()
    first = index_features(FEATURES_DIR, HashingEmbeddingProvider(), store)
    second = index_features(FEATURES_DIR, OtherModel(), store)
    assert second.changed == first.total
