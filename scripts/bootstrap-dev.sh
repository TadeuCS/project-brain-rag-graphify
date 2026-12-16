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
  export AWS_ACCESS_KEY_ID=test
  export AWS_SECRET_ACCESS_KEY=test
  export AWS_DEFAULT_REGION=us-east-1
  aws --endpoint-url=http://localstack:4566 s3 mb s3://contracts-documents-bucket >/dev/null 2>&1 || true
  aws --endpoint-url=http://localstack:4566 sqs create-queue --queue-name contract-signing-events >/dev/null 2>&1 || true
  aws --endpoint-url=http://localstack:4566 sqs create-queue --queue-name contract-signing-events-dlq >/dev/null 2>&1 || true
fi

echo "Bootstrap complete."
