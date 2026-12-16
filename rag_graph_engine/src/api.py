"""Minimal HTTP API (stdlib only). Contract: rag_graph_engine/openapi.yaml."""

from __future__ import annotations

import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from typing import Any, Callable
from urllib.parse import parse_qs, urlsplit

from semantic_search import HybridSemanticSearchEngine, SearchResult

Router = Callable[[str], tuple[int, dict[str, Any]]]

MAX_DEPTH = 5
MAX_TOP_K = 50


def _result_to_json(r: SearchResult) -> dict[str, Any]:
    return {
        "doc_id": r.doc_id,
        "feature_id": r.feature_id,
        "title": r.title,
        "snippet": r.snippet,
        "score": r.score,
        "bm25_score": r.bm25_score,
        "vector_score": r.vector_score,
        "citation": {
            "file": r.source_path,
            "rule_id": r.rule_id,
            "version": r.version,
            "text": r.format_citation(),
        },
    }


def _int_param(params: dict[str, list[str]], name: str, default: int, upper: int) -> int | None:
    raw = params.get(name, [str(default)])[0]
    if not raw.isdecimal() or not 1 <= int(raw) <= upper:
        return None
    return int(raw)


def build_router(engine: HybridSemanticSearchEngine) -> Router:
    def route(target: str) -> tuple[int, dict[str, Any]]:
        url = urlsplit(target)
        params = parse_qs(url.query)

        if url.path == "/search":
            query = params.get("q", [""])[0].strip()
            top_k = _int_param(params, "top_k", 5, MAX_TOP_K)
            if not query:
                return 400, {"error": "parametro 'q' obrigatorio"}
            if top_k is None:
                return 400, {"error": f"top_k deve estar entre 1 e {MAX_TOP_K}"}
            results = engine.search(query, top_k=top_k)
            return 200, {"query": query, "results": [_result_to_json(r) for r in results]}

        if url.path == "/graph":
            return 200, engine.graph.to_dict()

        if url.path == "/graph/subgraph":
            node = params.get("node", [""])[0]
            depth = _int_param(params, "depth", 3, MAX_DEPTH)
            if not node:
                return 400, {"error": "parametro 'node' obrigatorio"}
            if depth is None:
                return 400, {"error": f"depth deve estar entre 1 e {MAX_DEPTH}"}
            if node not in engine.graph.nodes:
                return 404, {"error": f"no '{node}' nao encontrado"}
            return 200, engine.graph.extract_subgraph(node, max_hops=depth).to_dict()

        return 404, {"error": "rota nao encontrada"}

    return route


def make_server(router: Router, host: str = "127.0.0.1", port: int = 8000) -> ThreadingHTTPServer:
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:  # noqa: N802 - stdlib naming
            try:
                status, body = router(self.path)
            except Exception:  # noqa: BLE001 - never leak internals to the client
                status, body = 500, {"error": "internal error"}
            payload = json.dumps(body, ensure_ascii=False).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(payload)))
            self.send_header("Access-Control-Allow-Origin", "*")
            self.end_headers()
            self.wfile.write(payload)

        def log_message(self, *args: Any) -> None:  # keep tests/CLI quiet
            return

    return ThreadingHTTPServer((host, port), Handler)


def main(argv: list[str] | None = None) -> int:  # pragma: no cover - thin CLI wrapper
    parser = argparse.ArgumentParser(description="API de busca hibrida e grafo.")
    parser.add_argument("--features-dir", default="domain/features")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=int(os.environ.get("PORT", "8000")))
    args = parser.parse_args(argv)
    server = make_server(build_router(HybridSemanticSearchEngine(args.features_dir)), args.host, args.port)
    print(f"ouvindo em http://{args.host}:{args.port}")
    server.serve_forever()
    return 0


if __name__ == "__main__":  # pragma: no cover
    raise SystemExit(main())
