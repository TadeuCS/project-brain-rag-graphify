"""Testes dos VectorStores (memória e pgvector com conexão falsa)."""

from embeddings import HashingEmbeddingProvider
from vector_store import InMemoryVectorStore, PgVectorStore, VectorRecord, content_hash

EMB = HashingEmbeddingProvider()


def make_record(doc_id: str, content: str, version: str = "1.0.0") -> VectorRecord:
    return VectorRecord(
        doc_id=doc_id,
        feature_id="feature:f",
        rule_id="R1",
        source_path="domain/features/f/rules.yaml",
        version=version,
        content=content,
        content_hash=content_hash(content),
        embedding=EMB.embed(content),
    )


def test_in_memory_search_ranks_closest_first():
    """A busca em memória devolve o documento mais similar primeiro."""
    store = InMemoryVectorStore()
    store.upsert([make_record("a", "multa enterprise"), make_record("b", "webhook whatsapp")])
    hits = store.search(EMB.embed("multa enterprise"), top_k=2)
    assert [h[0] for h in hits][0] == "a"
    assert hits[0][1] > hits[1][1]


def test_in_memory_upsert_is_idempotent_by_content_hash():
    """Reenviar conteúdo igual não conta como alteração."""
    store = InMemoryVectorStore()
    assert store.upsert([make_record("a", "x y")]) == 1
    assert store.upsert([make_record("a", "x y")]) == 0
    assert store.upsert([make_record("a", "x y z")]) == 1
    assert store.hashes()["a"] == content_hash("x y z")


class FakeCursor:
    def __init__(self, conn):
        self.conn = conn
        self.rows = []

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        return False

    def execute(self, sql, params=None):
        self.conn.calls.append((sql, params))
        self.rows = self.conn.responses.pop(0) if self.conn.responses else []
        self.rowcount = self.conn.rowcounts.pop(0) if self.conn.rowcounts else len(self.rows)

    def fetchall(self):
        return self.rows


class FakeConn:
    def __init__(self, responses=None, rowcounts=None):
        self.rowcounts = rowcounts or []
        self.calls = []
        self.responses = responses or []
        self.commits = 0

    def cursor(self):
        return FakeCursor(self)

    def commit(self):
        self.commits += 1


def test_pg_upsert_uses_parameterized_sql_and_vector_literal():
    """O upsert usa SQL parametrizado, ON CONFLICT e literal pgvector."""
    conn = FakeConn()
    store = PgVectorStore(conn)
    changed = store.upsert([make_record("rule:R1", "multa")])
    sql, params = conn.calls[0]
    assert "INSERT INTO rag_feature_embeddings" in sql
    assert "ON CONFLICT (doc_id) DO UPDATE" in sql
    assert "IS DISTINCT FROM" in sql
    assert "%s::vector" in sql
    assert "multa" not in sql  # valores nunca entram no SQL
    assert params[1] == "rule:R1"
    assert str(params[-1]).startswith("[") and str(params[-1]).endswith("]")
    assert conn.commits == 1
    assert changed == 0  # o fake não retorna linhas afetadas


def test_pg_search_orders_by_cosine_distance():
    """A consulta usa o operador <=> e devolve (doc_id, similaridade)."""
    conn = FakeConn(responses=[[("rule:R1", 0.9), ("rule:R2", 0.4)]])
    hits = PgVectorStore(conn).search([0.1] * 384, top_k=2)
    sql, params = conn.calls[0]
    assert "<=>" in sql and "ORDER BY" in sql and "LIMIT %s" in sql
    assert params[-1] == 2
    assert hits == [("rule:R1", 0.9), ("rule:R2", 0.4)]


def test_pg_hashes_returns_mapping():
    """hashes() lê doc_id e content_hash existentes."""
    conn = FakeConn(responses=[[("a", "h1"), ("b", "h2")]])
    assert PgVectorStore(conn).hashes() == {"a": "h1", "b": "h2"}


def test_pg_upsert_counts_changed_rows_only():
    """Linha alterada (rowcount 1) conta; linha igual (rowcount 0) não."""
    conn = FakeConn(rowcounts=[1, 0])
    changed = PgVectorStore(conn).upsert([make_record("a", "novo"), make_record("b", "igual")])
    assert changed == 1
    assert conn.commits == 1


def test_search_sql_ignores_rows_without_doc_id():
    """Linhas legadas sem doc_id (volume antigo, ainda não reindexado) não entram na busca vetorial."""
    from vector_store import SEARCH_SQL

    assert "WHERE doc_id IS NOT NULL" in SEARCH_SQL
