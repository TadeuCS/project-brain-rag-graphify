#!/usr/bin/env bash
# Cria bucket, fila principal, DLQ e redrivePolicy do contracts-worker no LocalStack.
# Idempotente. Uso: AWS_ENDPOINT=http://localhost:4566 infra/localstack/init-aws.sh
set -euo pipefail

ENDPOINT="${AWS_ENDPOINT:-http://localstack:4566}"
MAX_RECEIVE_COUNT="${CONTRACTS_SQS_MAX_RECEIVE_COUNT:-3}"
# precisa ser >= contracts.lock.ttl-seconds (60s), senao outra entrega chega com o lock ainda preso
VISIBILITY_TIMEOUT="${CONTRACTS_SQS_VISIBILITY_TIMEOUT:-60}"
export AWS_ACCESS_KEY_ID="${AWS_ACCESS_KEY_ID:-test}"
export AWS_SECRET_ACCESS_KEY="${AWS_SECRET_ACCESS_KEY:-test}"
export AWS_DEFAULT_REGION="${AWS_DEFAULT_REGION:-us-east-1}"

aws_cli() { aws --endpoint-url="$ENDPOINT" "$@"; }

aws_cli s3 mb s3://contracts-documents-bucket >/dev/null 2>&1 || true

aws_cli sqs create-queue --queue-name contract-signing-events-dlq >/dev/null
DLQ_URL=$(aws_cli sqs get-queue-url --queue-name contract-signing-events-dlq --query QueueUrl --output text)
DLQ_ARN=$(aws_cli sqs get-queue-attributes --queue-url "$DLQ_URL" --attribute-names QueueArn \
  --query Attributes.QueueArn --output text)

# o JSON da redrivePolicy vai como string dentro de outro JSON
REDRIVE="{\"deadLetterTargetArn\":\"$DLQ_ARN\",\"maxReceiveCount\":\"$MAX_RECEIVE_COUNT\"}"
ATTRIBUTES=$(printf '{"RedrivePolicy":"%s","VisibilityTimeout":"%s"}' "${REDRIVE//\"/\\\"}" "$VISIBILITY_TIMEOUT")
aws_cli sqs create-queue --queue-name contract-signing-events >/dev/null
aws_cli sqs set-queue-attributes \
  --queue-url "$(aws_cli sqs get-queue-url --queue-name contract-signing-events --query QueueUrl --output text)" \
  --attributes "$ATTRIBUTES"

echo "LocalStack pronto: bucket, fila, DLQ e redrivePolicy (maxReceiveCount=$MAX_RECEIVE_COUNT, VisibilityTimeout=${VISIBILITY_TIMEOUT}s)."
