#!/usr/bin/env bash
# Deploys elastic-analysis to the current Kubernetes context and checks it end to end: the services
# become ready, a request without a token is refused, the coordinator opens a case with a token
# from Keycloak, and the analyst searches in it. The image elastic-analysis:local must already be
# available to the cluster (with kind: `kind load docker-image elastic-analysis:local`).
set -euo pipefail
cd "$(dirname "$0")/.."

namespace=elastic-analysis
app=http://localhost:18080
keycloak=http://localhost:18180

kubectl apply -f k8s/namespace.yaml
# The realm is loaded from the same file compose.yaml uses.
kubectl -n "$namespace" create configmap keycloak-realm \
  --from-file=realm.json=keycloak/realm-local-dev.json --dry-run=client -o yaml |
  kubectl apply -f -
kubectl apply -k k8s

kubectl -n "$namespace" rollout status statefulset/postgres --timeout=300s
kubectl -n "$namespace" rollout status statefulset/elasticsearch --timeout=600s
kubectl -n "$namespace" rollout status deployment/keycloak --timeout=600s
kubectl -n "$namespace" rollout status deployment/app --timeout=600s

kubectl -n "$namespace" port-forward service/app 18080:8080 > /dev/null &
kubectl -n "$namespace" port-forward service/keycloak 18180:8080 > /dev/null &
trap 'kill $(jobs -p) 2> /dev/null || true' EXIT
for _ in $(seq 1 30); do
  if curl -fs "$app/actuator/health/readiness" > /dev/null &&
    curl -fs "$keycloak/realms/elastic-analysis" > /dev/null; then
    break
  fi
  sleep 2
done

token() {
  curl -fsS "$keycloak/realms/elastic-analysis/protocol/openid-connect/token" \
    -d grant_type=password -d client_id=elastic-analysis-cli \
    -d "username=$1" -d password=local-dev-only | jq -er .access_token
}

status=$(curl -s -o /dev/null -w '%{http_code}' \
  "$app/api/search?case=00000000-0000-0000-0000-000000000000&q=minister")
if [ "$status" != 401 ]; then
  echo "Expected 401 without a token, got $status" >&2
  exit 1
fi
echo "A request without a token is refused"

coordinator=$(token coordinator)
analyst=$(token analyst)

case_id=$(curl -fsS "$app/api/cases" \
  -H "Authorization: Bearer $coordinator" -H 'Content-Type: application/json' \
  -d '{"reference":"SMOKE-'"$(date +%s)"'","title":"Smoke test",
       "purpose":"Check the deployment end to end on Kubernetes.",
       "members":["analyst"],"durationDays":1}' | jq -er .id)
echo "The coordinator opened case $case_id"

curl -fsS "$app/api/search?case=$case_id&q=minister" -H "Authorization: Bearer $analyst" |
  jq -e 'type == "array"' > /dev/null
echo "The analyst searched in the case"

echo "Smoke test passed"
