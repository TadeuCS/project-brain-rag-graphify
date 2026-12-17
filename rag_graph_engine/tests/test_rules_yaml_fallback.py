"""Parser mínimo de rules.yaml usado quando PyYAML não está instalado (ex.: imagem enxuta)."""

import sys
from pathlib import Path

import pytest

from graph_builder import parse_rules_yaml

RULES = Path(__file__).resolve().parents[2] / "domain" / "features" / "contract-signing" / "rules.yaml"


@pytest.fixture
def without_pyyaml(monkeypatch):
    monkeypatch.setitem(sys.modules, "yaml", None)  # `import yaml` passa a levantar ImportError


def test_fallback_parser_matches_pyyaml_on_real_rules(without_pyyaml):
    """Sem PyYAML, o parser próprio devolve as mesmas regras (id, versão) que o PyYAML."""
    import importlib

    text = RULES.read_text(encoding="utf-8")
    fallback = parse_rules_yaml(text)
    del sys.modules["yaml"]
    real = parse_rules_yaml(text)
    importlib.invalidate_caches()
    assert [r["id"] for r in fallback["rules"]] == [r["id"] for r in real["rules"]]
    assert fallback["version"] == real["version"]


def test_fallback_parser_reads_scalars_and_lists(without_pyyaml):
    """Escalares tipados (bool, int, float, aspas) e listas simples."""
    parsed = parse_rules_yaml(
        "version: 1.2\nactive: true\nname: 'x y'\ntags:\n  - a\n  - 3\nrules:\n  - id: R1\n    max: 5\n    off: false\n# c\n"
    )
    assert parsed["version"] == 1.2 and parsed["active"] is True and parsed["name"] == "x y"
    assert parsed["tags"] == ["a", 3]
    assert parsed["rules"] == [{"id": "R1", "max": 5, "off": False}]
