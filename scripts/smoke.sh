#!/usr/bin/env bash
set -euo pipefail
BASE_URL="${BASE_URL:-http://localhost:28080}"
AUTH_URL="${AUTH_URL:-http://localhost:28180}"
for i in $(seq 1 90); do
  TOKEN=$(curl -fsS -X POST "$AUTH_URL/realms/lab/protocol/openid-connect/token" -d 'client_id=lab-cli&grant_type=password&username=learner&password=learner' 2>/dev/null | python3 -c 'import json,sys;print(json.load(sys.stdin)["access_token"])' 2>/dev/null) && \
  curl -fsS -H "Authorization: Bearer $TOKEN" "$BASE_URL/api/products/2" >/dev/null && break
  sleep 2
done
test -n "${TOKEN:-}"
api(){ curl -fsS -H "Authorization: Bearer $TOKEN" "$@"; }
read_field(){ python3 -c "import json,sys;print(json.load(sys.stdin)['$1'])"; }
order(){
 local key="$1" decline="$2"
 api -X POST -H "Content-Type: application/json" -H "Idempotency-Key: $key" -d "{\"productId\":2,\"quantity\":1,\"simulateDecline\":$decline}" "$BASE_URL/api/orders" | read_field orderId
}
wait_status(){
 local id="$1" want="$2" actual=""
 for i in $(seq 1 60); do
  actual=$(api "$BASE_URL/api/orders/$id" | read_field status)
  if [[ "$actual" == "$want" ]]; then echo "$id -> $actual";return;fi
  sleep 1
 done
 echo "Expected $want; got $actual" >&2;return 1
}
key="smoke-$(date +%s)-$RANDOM"
id=$(order "$key" false)
test "$id" = "$(order "$key" false)"
wait_status "$id" CONFIRMED
before=$(api "$BASE_URL/api/products/2/stock" | read_field stock)
cancelled=$(order "$key-decline" true)
wait_status "$cancelled" CANCELLED
after=$(api "$BASE_URL/api/products/2/stock" | read_field stock)
test "$before" = "$after"
echo "Smoke OK: success, idempotency, compensation"
