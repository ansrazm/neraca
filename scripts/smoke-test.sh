#!/usr/bin/env bash
# End-to-end check against a running Neraca (default http://localhost:8080).
# Needs curl and jq. Usage: bash scripts/smoke-test.sh
set -euo pipefail

BASE="${BASE_URL:-http://localhost:8080}"
RUN="$(date +%s)"
A="smoke-a-$RUN"
B="smoke-b-$RUN"
KEY="smoke-key-$RUN"

post() { curl -fsS -X POST "$BASE$1" -H 'Content-Type: application/json' "${@:2}"; }

echo "1/4 Swagger / OpenAPI document is served"
curl -fsS "$BASE/v3/api-docs" | jq -e '.paths["/transfers"]' > /dev/null

echo "2/4 open two accounts"
post /accounts -d "{\"id\":\"$A\",\"openingBalance\":1000,\"currency\":\"IDR\"}" > /dev/null
post /accounts -d "{\"id\":\"$B\",\"openingBalance\":0,\"currency\":\"IDR\"}" > /dev/null

echo "3/4 send the same transfer twice with one Idempotency-Key"
for _ in 1 2; do
  post /transfers -H "Idempotency-Key: $KEY" \
    -d "{\"fromAccountId\":\"$A\",\"toAccountId\":\"$B\",\"amount\":250,\"currency\":\"IDR\"}" > /dev/null
done

echo "4/4 money moved exactly once"
curl -fsS "$BASE/accounts/$A" | jq -e '.balance == 750' > /dev/null
curl -fsS "$BASE/accounts/$B" | jq -e '.balance == 250' > /dev/null

echo "OK"
