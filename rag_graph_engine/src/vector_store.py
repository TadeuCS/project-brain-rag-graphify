"""Vector stores: in-memory and Postgres (pgvector)."""

from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass
import hashlib
import uuid


@dataclass(frozen=True)
class VectorRecord:
    doc_id: str
    feature_id: str
    rule_id: str | None
    source_path: str
    version: str
    content: str
    content_hash: str
    embedding: list[float]


def content_hash(*parts: str) -> str:
    """SHA-256 over the parts (model name, title, content...), NUL-separated."""
    return hashlib.sha256("\0".join(parts).encode("utf-8")).hexdigest()


def _dot(a: list[float], b: list[float]) -> float:
    return sum(x * y for x, y in zip(a, b))


class VectorStore(ABC):
    @abstractmethod
    def upsert(self, records: list[VectorRecord]) -> int:
        """Insert/update records whose content hash changed; return how many changed."""

    @abstractmethod
    def search(self, embedding: list[float], top_k: int) -> list[tuple[str, float]]:
        """Return (doc_id, cosine similarity) ordered by similarity, best first."""

    @abstractmethod
    def hashes(self) -> dict[str, str]:
        """Return doc_id -> content_hash currently stored."""


class InMemoryVectorStore(VectorStore):
    def __init__(self) -> None:
        self._records: dict[str, VectorRecord] = {}

    def upsert(self, records: list[VectorRecord]) -> int:
        changed = 0
        for rec in records:
            current = self._records.get(rec.doc_id)
            if current is None or current.content_hash != rec.content_hash:
                self._records[rec.doc_id] = rec
                changed += 1
        return changed

    def search(self, embedding: list[float], top_k: int) -> list[tuple[str, float]]:
        scored = [(r.doc_id, _dot(embedding, r.embedding)) for r in self._records.values()]
        scored.sort(key=lambda item: item[1], reverse=True)
        return scored[:top_k]

    def hashes(self) -> dict[str, str]:
        return {doc_id: r.content_hash for doc_id, r in self._records.items()}


UPSERT_SQL = """
INSERT INTO rag_feature_embeddings
    (id, doc_id, feature_id, source_path, rule_id, version, content, content_hash, embedding, updated_at)
VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s::vector, NOW())
ON CONFLICT (doc_id) DO UPDATE SET
    feature_id = EXCLUDED.feature_id,
    source_path = EXCLUDED.source_path,
    rule_id = EXCLUDED.rule_id,
    version = EXCLUDED.version,
    content = EXCLUDED.content,
    content_hash = EXCLUDED.content_hash,
    embedding = EXCLUDED.embedding,
    updated_at = NOW()
WHERE rag_feature_embeddings.content_hash IS DISTINCT FROM EXCLUDED.content_hash
"""

SEARCH_SQL = """
SELECT doc_id, 1 - (embedding <=> %s::vector) AS similarity
FROM rag_feature_embeddings
WHERE doc_id IS NOT NULL
ORDER BY embedding <=> %s::vector
LIMIT %s
"""

HASHES_SQL = "SELECT doc_id, content_hash FROM rag_feature_embeddings"


def to_pgvector(embedding: list[float]) -> str:
    return "[" + ",".join(repr(float(v)) for v in embedding) + "]"


class PgVectorStore(VectorStore):
    """psycopg-backed store. `conn` is any DB-API connection (psycopg 3)."""

    def __init__(self, conn) -> None:  # noqa: ANN001 - DB-API connection
        self._conn = conn

    def upsert(self, records: list[VectorRecord]) -> int:
        changed = 0
        with self._conn.cursor() as cur:
            for rec in records:
                cur.execute(
                    UPSERT_SQL,
                    (
                        str(uuid.uuid5(uuid.NAMESPACE_URL, rec.doc_id)),
                        rec.doc_id,
                        rec.feature_id,
                        rec.source_path,
                        rec.rule_id,
                        rec.version,
                        rec.content,
                        rec.content_hash,
                        to_pgvector(rec.embedding),
                    ),
                )
                changed += max(cur.rowcount, 0)  # 1 only when the hash differed
        self._conn.commit()
        return changed

    def search(self, embedding: list[float], top_k: int) -> list[tuple[str, float]]:
        vec = to_pgvector(embedding)
        with self._conn.cursor() as cur:
            cur.execute(SEARCH_SQL, (vec, vec, top_k))
            return [(row[0], float(row[1])) for row in cur.fetchall()]

    def hashes(self) -> dict[str, str]:
        with self._conn.cursor() as cur:
            cur.execute(HASHES_SQL)
            return {row[0]: row[1] for row in cur.fetchall()}
