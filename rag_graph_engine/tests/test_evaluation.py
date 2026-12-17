"""Perguntas de avaliação: pergunta -> regra esperada no top-3."""

from pathlib import Path

import pytest

from semantic_search import HybridSemanticSearchEngine

FEATURES_DIR = Path(__file__).resolve().parents[2] / "domain" / "features"

CASES = [
    ("Qual a regra de multa contratual para cliente Enterprise?", "CS-PENALTY-ENTERPRISE"),
    ("Qual a multa para planos Standard ou Starter?", "CS-PENALTY-STANDARD"),
    ("Em quantas horas um envelope de assinatura expira?", "CS-SLA-SIGNING"),
    ("Qual o TTL da chave de idempotência no Redis?", "CS-IDEMPOTENCY-TTL"),
    ("Qual canal de notificação WhatsApp e fallback de email?", "CS-NOTIFY-CHANNELS"),
    ("Quais os pesos de BM25 e vetor na busca híbrida?", "RAG-HYBRID-WEIGHTS"),
    ("Toda resposta precisa citar arquivo e versão da regra?", "RAG-CITATION-REQUIRED"),
    ("Quantos saltos tem o subgrafo Graphify?", "RAG-GRAPHIFY-DEPTH"),
]


@pytest.fixture(scope="module")
def engine():
    return HybridSemanticSearchEngine(FEATURES_DIR)


@pytest.mark.parametrize("question,expected", CASES)
def test_expected_rule_is_in_top_3(engine, question, expected):
    """A regra esperada aparece entre os 3 primeiros resultados."""
    assert expected in [r.rule_id for r in engine.search(question, top_k=3)]


def test_most_questions_hit_top_1(engine):
    """Ao menos 75% das perguntas acertam já na primeira posição."""
    hits = sum(engine.search(q, top_k=1)[0].rule_id == e for q, e in CASES)
    assert hits / len(CASES) >= 0.75
