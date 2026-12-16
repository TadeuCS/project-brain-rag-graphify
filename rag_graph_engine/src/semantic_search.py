"""Hybrid semantic search (BM25 + cosine vector similarity) with source citations and Graphify context."""

from __future__ import annotations

from collections import Counter
from dataclasses import dataclass
import math
from pathlib import Path
from typing import Any

from embeddings import EmbeddingProvider, HashingEmbeddingProvider
from graph_builder import (
    RULE_LINK_FIELDS,
    KnowledgeGraph,
    build_knowledge_graph,
    parse_rules_yaml,
)
from text_utils import tokenize
from vector_store import InMemoryVectorStore, VectorRecord, VectorStore, content_hash


RRF_K = 60


def reciprocal_rank_fusion(
    rankings: list[list[str]], weights: list[float], k: int = RRF_K
) -> list[tuple[str, float]]:
    """Fuse ranked id lists: score(d) = sum_i w_i / (k + rank_i(d)), rank starting at 1."""
    if len(rankings) != len(weights):
        raise ValueError("weights must have one entry per ranking")
    fused: dict[str, float] = {}
    for ranking, weight in zip(rankings, weights):
        for rank, doc_id in enumerate(ranking, start=1):
            fused[doc_id] = fused.get(doc_id, 0.0) + weight / (k + rank)
    return sorted(fused.items(), key=lambda item: item[1], reverse=True)


@dataclass(frozen=True)
class IndexedDocument:
    doc_id: str
    feature_id: str
    rule_id: str | None
    title: str
    content: str
    source_path: str
    version: str
    tokens: list[str]


@dataclass(frozen=True)
class SearchResult:
    doc_id: str
    feature_id: str
    rule_id: str | None
    title: str
    source_path: str
    version: str
    score: float
    bm25_score: float
    vector_score: float
    snippet: str
    graph_context: dict[str, Any]

    def format_citation(self) -> str:
        rule_part = f" | rule={self.rule_id}" if self.rule_id else ""
        return f"[{self.source_path}{rule_part} | v{self.version}]"


def load_documents(features_dir: Path) -> list[IndexedDocument]:
    """Read rules.yaml (one doc per rule) and spec.md (one doc per feature)."""
    docs: list[IndexedDocument] = []
    if not features_dir.exists():
        return docs

    for rules_file in sorted(features_dir.glob("*/rules.yaml")):
        parsed = parse_rules_yaml(rules_file.read_text(encoding="utf-8"))
        feature_name = str(parsed.get("feature", rules_file.parent.name))
        version = str(parsed.get("version", "1.0.0"))

        for rule in parsed.get("rules", []):
            if not isinstance(rule, dict) or "id" not in rule:
                continue
            rule_id = str(rule["id"])
            title = str(rule.get("name", rule_id))
            # link fields (service/table/...) are identical across rules: keep them out of the text
            details = " ".join(
                f"{k} {v}" for k, v in rule.items() if k not in RULE_LINK_FIELDS
            )
            docs.append(
                IndexedDocument(
                    doc_id=f"rule:{rule_id}",
                    feature_id=f"feature:{feature_name}",
                    rule_id=rule_id,
                    title=title,
                    content=details,
                    source_path=str(rules_file),
                    version=version,
                    tokens=tokenize(f"{feature_name} {title} {details}"),
                )
            )

        spec_file = rules_file.parent / "spec.md"
        if spec_file.exists():
            spec_text = spec_file.read_text(encoding="utf-8")
            docs.append(
                IndexedDocument(
                    doc_id=f"spec:{feature_name}",
                    feature_id=f"feature:{feature_name}",
                    rule_id=None,
                    title=f"Feature Spec: {feature_name}",
                    content=spec_text,
                    source_path=str(spec_file),
                    version=version,
                    tokens=tokenize(spec_text),
                )
            )

    return docs


def to_vector_records(
    documents: list[IndexedDocument], embedder: EmbeddingProvider
) -> list[VectorRecord]:
    return [
        VectorRecord(
            doc_id=d.doc_id,
            feature_id=d.feature_id,
            rule_id=d.rule_id,
            source_path=d.source_path,
            version=d.version,
            content=d.content,
            content_hash=content_hash(embedder.name, d.title, d.content),
            embedding=embedder.embed(f"{d.title} {d.content}"),
        )
        for d in documents
    ]


class HybridSemanticSearchEngine:
    """BM25 + vector search (any VectorStore) fused by Reciprocal Rank Fusion."""

    def __init__(
        self,
        features_dir: str | Path,
        bm25_weight: float = 0.45,
        vector_weight: float = 0.55,
        embedder: EmbeddingProvider | None = None,
        vector_store: VectorStore | None = None,
        rrf_k: int = RRF_K,
    ) -> None:
        if bm25_weight <= 0 or vector_weight <= 0:
            raise ValueError("RRF weights must be greater than zero")
        self.features_dir = Path(features_dir)
        self.bm25_weight = bm25_weight
        self.vector_weight = vector_weight
        self.rrf_k = rrf_k
        self.embedder = embedder or HashingEmbeddingProvider()
        self.vector_store = vector_store or InMemoryVectorStore()
        self.graph: KnowledgeGraph = build_knowledge_graph(self.features_dir)
        self.documents: list[IndexedDocument] = load_documents(self.features_dir)
        self._by_id = {d.doc_id: d for d in self.documents}
        self._doc_freqs: Counter[str] = Counter()
        self._avg_dl: float = 0.0
        self._build_index()
        self.vector_store.upsert(to_vector_records(self.documents, self.embedder))

    def _build_index(self) -> None:
        if not self.documents:
            return
        total_len = 0
        for doc in self.documents:
            total_len += len(doc.tokens)
            for term in set(doc.tokens):
                self._doc_freqs[term] += 1
        self._avg_dl = total_len / len(self.documents)

    def _bm25_score(self, query_tokens: list[str], doc: IndexedDocument) -> float:
        if not doc.tokens or not self.documents:
            return 0.0
        k1 = 1.5
        b = 0.75
        n_docs = len(self.documents)
        tf = Counter(doc.tokens)
        dl = len(doc.tokens)
        score = 0.0
        for term in query_tokens:
            if term not in tf:
                continue
            df = self._doc_freqs.get(term, 0)
            idf = math.log((n_docs - df + 0.5) / (df + 0.5) + 1.0)
            freq = tf[term]
            denom = freq + k1 * (1.0 - b + b * (dl / max(self._avg_dl, 1.0)))
            score += idf * ((freq * (k1 + 1.0)) / denom)
        return score

    def search(self, query: str, top_k: int = 3) -> list[SearchResult]:
        query_tokens = tokenize(query)
        if not query_tokens or not self.documents:
            return []

        raw_bm25 = {d.doc_id: self._bm25_score(query_tokens, d) for d in self.documents}
        max_bm25 = max(raw_bm25.values())
        bm25_ranking = [
            doc_id
            for doc_id, sc in sorted(raw_bm25.items(), key=lambda i: i[1], reverse=True)
            if sc > 0
        ]
        vector_hits = [
            (doc_id, sim)
            for doc_id, sim in self.vector_store.search(
                self.embedder.embed(query), len(self.documents)
            )
            if sim > 0 and doc_id in self._by_id
        ]
        vector_scores = dict(vector_hits)

        fused = reciprocal_rank_fusion(
            [bm25_ranking, [doc_id for doc_id, _ in vector_hits]],
            [self.bm25_weight, self.vector_weight],
            self.rrf_k,
        )
        # normalize so that rank 1 in both lists scores 1.0 (scores stay comparable)
        best_possible = (self.bm25_weight + self.vector_weight) / (self.rrf_k + 1)

        results: list[SearchResult] = []
        for doc_id, fused_score in fused[:top_k]:
            doc = self._by_id[doc_id]
            norm_bm25 = (raw_bm25[doc_id] / max_bm25) if max_bm25 > 0 else 0.0
            results.append(
                SearchResult(
                    doc_id=doc.doc_id,
                    feature_id=doc.feature_id,
                    rule_id=doc.rule_id,
                    title=doc.title,
                    source_path=doc.source_path,
                    version=doc.version,
                    score=round(fused_score / best_possible, 4),
                    bm25_score=round(norm_bm25, 4),
                    vector_score=round(vector_scores.get(doc_id, 0.0), 4),
                    snippet=doc.content[:220].replace("\n", " ").strip(),
                    graph_context=self.graph.extract_subgraph(
                        doc.feature_id, max_hops=3
                    ).to_dict(),
                )
            )
        return results
