"""Testes das ligações regra -> serviço/tabela/evento/provedor."""

from pathlib import Path

from graph_builder import build_knowledge_graph

FEATURES_DIR = Path(__file__).resolve().parents[2] / "domain" / "features"


def test_rule_links_to_its_own_service_table_event_and_provider():
    """A regra de SLA aponta para o seu serviço, tabela, evento e provedor."""
    graph = build_knowledge_graph(FEATURES_DIR)
    rels = {(e.source, e.target, e.relation) for e in graph.edges}
    rule = "rule:CS-SLA-SIGNING"
    assert (rule, "service:ContractSigningService", "ENFORCED_BY") in rels
    assert (rule, "table:contract_records", "READS_WRITES") in rels
    assert (rule, "queue:contract-signing-events", "EMITS_EVENT") in rels
    assert (rule, "provider:D4Sign", "USES_PROVIDER") in rels


def test_rule_without_explicit_fields_keeps_legacy_links(tmp_path):
    """Regras sem campo service continuam ligadas a todos os serviços da feature."""
    feat = tmp_path / "f"
    feat.mkdir()
    (feat / "rules.yaml").write_text(
        "feature: f\nversion: \"1.0.0\"\njava_services:\n  - A\n  - B\n"
        "rules:\n  - id: R1\n    name: r\n",
        encoding="utf-8",
    )
    rels = {(e.source, e.target, e.relation) for e in build_knowledge_graph(tmp_path).edges}
    assert ("rule:R1", "service:A", "ENFORCED_BY") in rels
    assert ("rule:R1", "service:B", "ENFORCED_BY") in rels
