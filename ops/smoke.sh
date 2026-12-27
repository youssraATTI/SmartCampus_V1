#!/usr/bin/env bash
# Isolated, disposable CI stack. Never use the presentation volume.
set -euo pipefail
export DB_PASSWORD="$(openssl rand -hex 32)"
export SMARTCAMPUS_JWT_SECRET="$(openssl rand -hex 32)"
export COMPOSE_PROJECT_NAME="scverify$(openssl rand -hex 6)"
export CAMPUS_IMAGE="smartcampus:$COMPOSE_PROJECT_NAME"
export CAMPUS_PORT=18090
trap 'docker compose down -v --remove-orphans' EXIT
docker compose up --build -d --wait --wait-timeout 210
python3 ops/verify.py
