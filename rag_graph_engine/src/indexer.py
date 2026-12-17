"""Idempotent indexer CLI: `python -m rag_graph_engine.indexer` (from the repo root).

Reads domain/features/*, embeds each document and upserts it into the vector
store. Documents whose content hash did not change are skipped.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
import os
from pathlib import Path
import sys

from embeddings import EmbeddingProvider, HashingEmbeddingProvider
from semantic_search import load_documents, to_vector_records
from vector_store import InMemoryVectorStore, PgVectorStore, VectorStore


@dataclass(frozen=True)
class IndexReport:
    total: int
    changed: int

    @property
    def unchanged(self) -> int:
        return self.total - self.changed


def index_features(
    features_dir: Path, embedder: EmbeddingProvider, store: VectorStore
) -> IndexReport:
    records = to_vector_records(load_documents(features_dir), embedder)
    return IndexReport(total=len(records), changed=store.upsert(records))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Indexa domain/features no vector store.")
    parser.add_argument("--features-dir", default="domain/features")
    parser.add_argument(
        "--dsn",
        default=os.environ.get("DATABASE_URL"),
        help="DSN do Postgres (padrão: $DATABASE_URL). Sem DSN, indexa em memória.",
    )
    args = parser.parse_args(argv)

    features_dir = Path(args.features_dir)
    if not features_dir.is_dir():
        print(f"diretório inexistente: {features_dir}", file=sys.stderr)
        return 2

    if args.dsn:
        import psycopg  # lazy: only needed with a real database

        with psycopg.connect(args.dsn) as conn:
            report = index_features(features_dir, HashingEmbeddingProvider(), PgVectorStore(conn))
    else:
        report = index_features(features_dir, HashingEmbeddingProvider(), InMemoryVectorStore())

    print(f"indexados: {report.total} (alterados: {report.changed}, inalterados: {report.unchanged})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
