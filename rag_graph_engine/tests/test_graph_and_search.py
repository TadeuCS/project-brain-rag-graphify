"""Tests for Graphify knowledge graph builder and hybrid semantic search engine."""

from pathlib import Path
import sys
import unittest

SRC_DIR = Path(__file__).resolve().parents[1] / "src"
if str(SRC_DIR) not in sys.path:
    sys.path.insert(0, str(SRC_DIR))

from graph_builder import build_knowledge_graph  # noqa: E402
from semantic_search import HybridSemanticSearchEngine  # noqa: E402

FEATURES_DIR = Path(__file__).resolve().parents[2] / "domain" / "features"


class TestGraphAndSearch(unittest.TestCase):
    def test_knowledge_graph_contains_expected_hierarchy(self) -> None:
        graph = build_knowledge_graph(FEATURES_DIR)

        self.assertIn("feature:contract-signing", graph.nodes)
        self.assertIn("rule:CS-PENALTY-ENTERPRISE", graph.nodes)
        self.assertIn("service:ContractSigningService", graph.nodes)
        self.assertIn("table:contract_idempotency_keys", graph.nodes)
        self.assertIn("queue:contract-signing-events", graph.nodes)
        self.assertIn("provider:D4Sign", graph.nodes)
        self.assertIn("provider:DocuSign", graph.nodes)

        relations = {(e.source, e.target, e.relation) for e in graph.edges}
        self.assertIn(
            ("feature:contract-signing", "rule:CS-PENALTY-ENTERPRISE", "HAS_RULE"),
            relations,
        )
        self.assertIn(
            ("feature:contract-signing", "service:ContractSigningService", "IMPLEMENTED_BY"),
            relations,
        )
        self.assertIn(
            ("service:ContractSigningService", "table:contract_records", "PERSISTS_TO"),
            relations,
        )
        self.assertIn(
            ("service:ContractSigningService", "queue:contract-signing-events", "CONSUMES_FROM"),
            relations,
        )
        self.assertIn(
            ("service:ContractSigningService", "provider:D4Sign", "INTEGRATES_WITH"),
            relations,
        )

    def test_extract_subgraph_returns_bounded_context(self) -> None:
        graph = build_knowledge_graph(FEATURES_DIR)
        subgraph = graph.extract_subgraph("feature:contract-signing", max_hops=3)

        node_types = {n.node_type for n in subgraph.nodes.values()}
        self.assertEqual(
            node_types,
            {
                "Feature",
                "BusinessRule",
                "JavaService",
                "PostgresTable",
                "SqsQueue",
                "ContractProvider",
            },
        )
        mermaid = subgraph.to_mermaid()
        self.assertIn("graph LR", mermaid)
        self.assertIn("ContractSigningService", mermaid)

    def test_hybrid_search_returns_enterprise_penalty_rule_with_citation(self) -> None:
        engine = HybridSemanticSearchEngine(FEATURES_DIR)
        results = engine.search(
            "Qual a regra de multa contratual para cliente Enterprise?", top_k=3
        )

        self.assertGreater(len(results), 0)
        top = results[0]
        self.assertEqual(top.rule_id, "CS-PENALTY-ENTERPRISE")
        self.assertEqual(top.version, "1.2.0")
        self.assertTrue(top.source_path.endswith("contract-signing/rules.yaml"))
        self.assertIn("CS-PENALTY-ENTERPRISE", top.format_citation())
        self.assertIn("v1.2.0", top.format_citation())
        self.assertGreater(top.score, 0.2)
        self.assertGreater(len(top.graph_context["nodes"]), 3)


if __name__ == "__main__":
    unittest.main()
