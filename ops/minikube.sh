#!/usr/bin/env bash
set -euo pipefail
if [[ -n "${MSYSTEM:-}" ]]; then export PATH="/usr/bin:$PATH"; fi
minikube -p minikube status >/dev/null
k() { kubectl --context=minikube -n campus-lab "$@"; }
kubectl --context=minikube create namespace campus-lab --dry-run=client -o yaml | kubectl --context=minikube apply -f -
if [[ -z "$(k get secret smartcampus-secret --ignore-not-found -o name)" ]]; then
  temp=$(mktemp)
  trap 'rm -f "$temp"' EXIT
  { echo "SPRING_DATASOURCE_PASSWORD=$(openssl rand -hex 24)"; echo "SMARTCAMPUS_JWT_SECRET=$(openssl rand -hex 32)"; } > "$temp"
  envfile="$temp"
  if command -v cygpath >/dev/null; then envfile=$(cygpath -m "$temp"); fi
  k create secret generic smartcampus-secret --from-env-file="$envfile"
fi
k apply -f k8s/postgres.yaml
k rollout status deployment/postgres --timeout=180s
tag="smartcampus:$(git rev-parse --short HEAD)"
docker tag smartcampus:integration "$tag"
minikube -p minikube image load "$tag"
k apply -f k8s/configmap.yaml -f k8s/service.yaml
sed "s/smartcampus:integration/$tag/" k8s/deployment.yaml | k apply -f -
k rollout status deployment/smartcampus --timeout=360s
k get pods
