"""Contrato: respostas REAIS do roteador contra rag_graph_engine/openapi.yaml (enums, required, tipos)."""

import copy
from pathlib import Path

import yaml

from api import build_router
from semantic_search import HybridSemanticSearchEngine

ROOT = Path(__file__).resolve().parents[2]
SPEC = yaml.safe_load((ROOT / "rag_graph_engine" / "openapi.yaml").read_text(encoding="utf-8"))
SCHEMAS = SPEC["components"]["schemas"]
ROUTER = build_router(HybridSemanticSearchEngine(ROOT / "domain" / "features"))

PY_TYPES = {"string": str, "number": (int, float), "integer": int, "object": dict, "array": list, "boolean": bool}


def violations(schema: dict, value, path: str = "$") -> list[str]:
    """Valida `value` contra um schema OpenAPI (subconjunto usado pelo contrato). Devolve as violações."""
    if "$ref" in schema:
        return violations(SCHEMAS[schema["$ref"].rsplit("/", 1)[1]], value, path)
    if value is None:
        return [] if schema.get("nullable") else [f"{path}: nulo não permitido"]
    expected = PY_TYPES[schema["type"]]
    if isinstance(value, bool) and schema["type"] in ("number", "integer"):
        return [f"{path}: booleano no lugar de {schema['type']}"]
    if not isinstance(value, expected):
        return [f"{path}: esperado {schema['type']}, veio {type(value).__name__}"]
    errors: list[str] = []
    if "enum" in schema and value not in schema["enum"]:
        errors.append(f"{path}: {value!r} fora do enum")
    if schema["type"] == "object":
        errors += [f"{path}.{k}: obrigatório ausente" for k in schema.get("required", []) if k not in value]
        for key, sub in schema.get("properties", {}).items():
            if key in value:
                errors += violations(sub, value[key], f"{path}.{key}")
    if schema["type"] == "array":
        for i, item in enumerate(value):
            errors += violations(schema["items"], item, f"{path}[{i}]")
    return errors


def body_schema(path: str) -> dict:
    return SPEC["paths"][path]["get"]["responses"]["200"]["content"]["application/json"]["schema"]


def test_search_response_matches_openapi():
    """/search devolve exatamente o que o contrato descreve."""
    status, body = ROUTER("/search?q=multa+contratual+enterprise&top_k=3")
    assert status == 200 and body["results"]
    assert violations(body_schema("/search"), body) == []


def test_graph_and_subgraph_match_openapi_and_cover_every_node_type():
    """/graph e /graph/subgraph respeitam o contrato; todo node_type real está no enum."""
    status, graph = ROUTER("/graph")
    assert status == 200 and violations(body_schema("/graph"), graph) == []
    status, sub = ROUTER("/graph/subgraph?node=feature:contract-signing&depth=2")
    assert status == 200 and violations(body_schema("/graph/subgraph"), sub) == []
    enum = SCHEMAS["GraphNode"]["properties"]["node_type"]["enum"]
    assert {n["node_type"] for n in graph["nodes"]} <= set(enum)


def test_error_responses_match_openapi():
    """400 e 404 seguem o schema de erro."""
    error = SPEC["components"]["responses"]["Error"]["content"]["application/json"]["schema"]
    for target, expected in [("/search", 400), ("/graph/subgraph", 400), ("/graph/subgraph?node=x", 404)]:
        status, body = ROUTER(target)
        assert status == expected and violations(error, body) == []


def test_validator_detects_enum_required_and_type_mutations():
    """Mutações no corpo real precisam ser reprovadas pelo validador (prova que o teste de contrato falha)."""
    _, graph = ROUTER("/graph")
    schema = body_schema("/graph")

    bad_enum = copy.deepcopy(graph)
    bad_enum["nodes"][0]["node_type"] = "Banana"
    assert any("fora do enum" in e for e in violations(schema, bad_enum))

    missing = copy.deepcopy(graph)
    del missing["nodes"][0]["label"]
    assert any("label: obrigatório ausente" in e for e in violations(schema, missing))

    _, search = ROUTER("/search?q=multa&top_k=1")
    wrong_type = copy.deepcopy(search)
    wrong_type["results"][0]["score"] = "0.9"
    wrong_type["results"][0]["citation"]["rule_id"] = 7
    errors = violations(body_schema("/search"), wrong_type)
    assert any(".score: esperado number" in e for e in errors)
    assert any(".rule_id: esperado string" in e for e in errors)

    null_title = copy.deepcopy(search)
    null_title["results"][0]["title"] = None
    assert any(".title: nulo não permitido" in e for e in violations(body_schema("/search"), null_title))

    assert violations({"type": "number"}, True) == ["$: booleano no lugar de number"]
