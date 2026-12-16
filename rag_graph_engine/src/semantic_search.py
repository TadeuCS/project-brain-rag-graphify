"""Hybrid semantic search (BM25 + cosine vector similarity) with source citations and Graphify context."""

from __future__ import annotations

from collections import Counter
from dataclasses import dataclass
import math
from pathlib import Path
import re
import unicodedata
from typing import Any

from graph_builder import KnowledgeGraph, build_knowledge_graph, parse_rules_yaml


TOKEN_PATTERN = re.compile(r"[a-z0-9_]+")


def _normalize_text(text: str) -> str:
    decomposed = unicodedata.normalize("NFKD", text.lower())
    return "".join(ch for ch in decomposed if not unicodedata.combining(ch))


def tokenize(text: str) -> list[str]:
    return TOKEN_PATTERN.findall(_normalize_text(text))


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


class HybridSemanticSearchEngine:
    """Combines BM25 lexical scoring with TF-IDF cosine similarity and Graphify subgraphs."""

    def __init__(
        self,
        features_dir: str | Path,
        bm25_weight: float = 0.45,
        vector_weight: float = 0.55,
    ) -> None:
        self.features_dir = Path(features_dir)
        self.bm25_weight = bm25_weight
        self.vector_weight = vector_weight
        self.graph: KnowledgeGraph = build_knowledge_graph(self.features_dir)
        self.documents: list[IndexedDocument] = self._load_documents()
        self._doc_freqs: Counter[str] = Counter()
        self._avg_dl: float = 0.0
        self._tfidf_vectors: list[dict[str, float]] = []
        self._build_index()

    def _load_documents(self) -> list[IndexedDocument]:
        docs: list[IndexedDocument] = []
        if not self.features_dir.exists():
            return docs

        for rules_file in sorted(self.features_dir.glob("*/rules.yaml")):
            parsed = parse_rules_yaml(rules_file.read_text(encoding="utf-8"))
            feature_name = str(parsed.get("feature", rules_file.parent.name))
            version = str(parsed.get("version", "1.0.0"))

            for rule in parsed.get("rules", []):
                if not isinstance(rule, dict) or "id" not in rule:
                    continue
                rule_id = str(rule["id"])
                title = str(rule.get("name", rule_id))
                details = " ".join(f"{k} {v}" for k, v in rule.items())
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

    def _build_index(self) -> None:
        if not self.documents:
            return
        total_len = 0
        for doc in self.documents:
            total_len += len(doc.tokens)
            for term in set(doc.tokens):
                self._doc_freqs[term] += 1
        self._avg_dl = total_len / len(self.documents)

        n_docs = len(self.documents)
        for doc in self.documents:
            tf = Counter(doc.tokens)
            vec: dict[str, float] = {}
            for term, count in tf.items():
                idf = math.log((n_docs + 1) / (self._doc_freqs[term] + 1)) + 1.0
                vec[term] = (1.0 + math.log(count)) * idf
            self._tfidf_vectors.append(vec)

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

    def _cosine_similarity(
        self, query_vec: dict[str, float], doc_vec: dict[str, float]
    ) -> float:
        if not query_vec or not doc_vec:
            return 0.0
        dot = sum(val * doc_vec.get(term, 0.0) for term, val in query_vec.items())
        norm_q = math.sqrt(sum(v * v for v in query_vec.values()))
        norm_d = math.sqrt(sum(v * v for v in doc_vec.values()))
        if norm_q == 0.0 or norm_d == 0.0:
            return 0.0
        return dot / (norm_q * norm_d)

    def search(self, query: str, top_k: int = 3) -> list[SearchResult]:
        query_tokens = tokenize(query)
        if not query_tokens or not self.documents:
            return []

        n_docs = len(self.documents)
        q_tf = Counter(query_tokens)
        query_vec: dict[str, float] = {}
        for term, count in q_tf.items():
            df = self._doc_freqs.get(term, 0)
            idf = math.log((n_docs + 1) / (df + 1)) + 1.0
            query_vec[term] = (1.0 + math.log(count)) * idf

        raw_bm25 = [self._bm25_score(query_tokens, doc) for doc in self.documents]
        max_bm25 = max(raw_bm25) if raw_bm25 else 0.0

        scored: list[SearchResult] = []
        for idx, doc in enumerate(self.documents):
            norm_bm25 = (raw_bm25[idx] / max_bm25) if max_bm25 > 0 else 0.0
            vec_score = self._cosine_similarity(query_vec, self._tfidf_vectors[idx])
            hybrid_score = (self.bm25_weight * norm_bm25) + (
                self.vector_weight * vec_score
            )
            if hybrid_score <= 0.0:
                continue

            subgraph = self.graph.extract_subgraph(doc.feature_id, max_hops=3)
            snippet = doc.content[:220].replace("\n", " ").strip()
            scored.append(
                SearchResult(
                    doc_id=doc.doc_id,
                    feature_id=doc.feature_id,
                    rule_id=doc.rule_id,
                    title=doc.title,
                    source_path=doc.source_path,
                    version=doc.version,
                    score=round(hybrid_score, 4),
                    bm25_score=round(norm_bm25, 4),
                    vector_score=round(vec_score, 4),
                    snippet=snippet,
                    graph_context=subgraph.to_dict(),
                )
            )

        scored.sort(key=lambda r: r.score, reverse=True)
        return scored[:top_k]
