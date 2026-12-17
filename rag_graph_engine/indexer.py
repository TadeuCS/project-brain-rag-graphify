"""Entrada `python -m rag_graph_engine.indexer` (executado a partir da raiz do repositório)."""

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent / "src"))

from indexer import main  # noqa: E402  (módulo src/indexer.py)

if __name__ == "__main__":
    raise SystemExit(main())
