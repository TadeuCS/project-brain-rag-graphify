"""Testes da API HTTP (roteador puro, sem abrir socket)."""

import json
import threading
import urllib.request
from pathlib import Path

from api import build_router, make_server
from semantic_search import HybridSemanticSearchEngine

FEATURES_DIR = Path(__file__).resolve().parents[2] / "domain" / "features"
ROUTER = build_router(HybridSemanticSearchEngine(FEATURES_DIR))


def test_search_returns_results_with_citation():
    """GET /search devolve resultados com citação (arquivo, regra, versão)."""
    status, body = ROUTER("/search?q=multa+contratual+enterprise&top_k=2")
    assert status == 200
    assert len(body["results"]) <= 2
    first = body["results"][0]
    assert first["citation"]["rule_id"] == "CS-PENALTY-ENTERPRISE"
    assert first["citation"]["version"] == "1.2.0"
    assert first["citation"]["file"].endswith("rules.yaml")
    assert first["citation"]["text"].startswith("[")
    assert {"score", "bm25_score", "vector_score"} <= first.keys()


def test_search_without_query_is_400():
    """Sem q a API responde 400."""
    status, body = ROUTER("/search")
    assert status == 400 and "error" in body


def test_search_with_invalid_top_k_is_400():
    """top_k inválido responde 400."""
    assert ROUTER("/search?q=x&top_k=abc")[0] == 400
    assert ROUTER("/search?q=x&top_k=0")[0] == 400


def test_graph_returns_nodes_and_edges():
    """GET /graph devolve o grafo completo."""
    status, body = ROUTER("/graph")
    assert status == 200
    assert any(n["id"] == "feature:contract-signing" for n in body["nodes"])
    assert body["edges"]


def test_subgraph_respects_depth_and_unknown_node():
    """GET /graph/subgraph respeita depth e devolve 404 para nó inexistente."""
    status, body = ROUTER("/graph/subgraph?node=feature:contract-signing&depth=1")
    assert status == 200
    types = {n["node_type"] for n in body["nodes"]}
    assert "ContractProvider" not in types
    assert ROUTER("/graph/subgraph?node=nope")[0] == 404
    assert ROUTER("/graph/subgraph")[0] == 400
    assert ROUTER("/graph/subgraph?node=x&depth=9")[0] == 400


def test_unknown_route_is_404():
    """Rotas desconhecidas respondem 404."""
    assert ROUTER("/nada")[0] == 404


def test_http_server_serves_json_with_cors():
    """O servidor stdlib responde JSON com CORS liberado."""
    server = make_server(ROUTER, host="127.0.0.1", port=0)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        port = server.server_address[1]
        with urllib.request.urlopen(f"http://127.0.0.1:{port}/graph") as resp:
            assert resp.status == 200
            assert resp.headers["Access-Control-Allow-Origin"] == "*"
            assert "nodes" in json.loads(resp.read())
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{port}/search")
        except urllib.error.HTTPError as err:
            assert err.code == 400
    finally:
        server.shutdown()
        server.server_close()


def test_http_server_hides_internal_errors():
    """Exceção no roteador vira 500 genérico, sem traceback para o cliente."""

    def boom(_target):
        raise RuntimeError("segredo interno")

    server = make_server(boom, host="127.0.0.1", port=0)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        port = server.server_address[1]
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{port}/search?q=x")
            raise AssertionError("esperava HTTPError 500")
        except urllib.error.HTTPError as err:
            assert err.code == 500
            body = err.read().decode()
            assert json.loads(body) == {"error": "internal error"}
            assert "segredo" not in body and "Traceback" not in body
    finally:
        server.shutdown()
        server.server_close()
