#!/usr/bin/env bash
set -euo pipefail

echo "Bootstrapping project-brain-rag-graphify dev environment..."

if command -v python3 >/dev/null 2>&1; then
  python3 -m pip install --upgrade pip >/dev/null 2>&1 || true
  if [ -f rag_graph_engine/requirements.txt ]; then
    python3 -m pip install -r rag_graph_engine/requirements.txt || true
  fi
fi

if command -v aws >/dev/null 2>&1; then
  bash "$(dirname "$0")/../infra/localstack/init-aws.sh" || true
fi

echo "Bootstrap complete."
