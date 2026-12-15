#!/usr/bin/env bash
# Run every automated suite, then build and start the laptop dev stack.
#
#   ./scripts/dev-test-build-deploy.sh
#   ./scripts/dev-test-build-deploy.sh --tests-only
#   ./scripts/dev-test-build-deploy.sh --deploy-only
#
# Suites (sequential; each brings its own Testcontainers):
#   central-backend   ./mvnw verify     (Surefire + Failsafe *IT)
#   plant-edge        ./mvnw test       (*IT included by Surefire)
#   web-frontend      npm test          (vitest)
# Live Prosys groups assumption-skip when port 53530 is down.
#
# Deploy: scripts/generate-dev-tls.sh if certs/passwd are missing, then
#   docker compose -f docker-compose.dev.yml up -d --build
# Console: https://localhost   Edge diagnostics: http://127.0.0.1:8081/
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO_ROOT"

RUN_TESTS=1
RUN_DEPLOY=1
for arg in "$@"; do
  case "$arg" in
    --tests-only) RUN_DEPLOY=0 ;;
    --deploy-only) RUN_TESTS=0 ;;
    -h|--help)
      sed -n '2,16p' "$0"
      exit 0
      ;;
    *)
      echo "unknown argument: $arg" >&2
      echo "usage: $0 [--tests-only|--deploy-only]" >&2
      exit 2
      ;;
  esac
done

log() { printf '\n==> %s\n' "$*"; }

require_cmd() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "missing command: $1" >&2
    exit 1
  fi
}

require_docker() {
  require_cmd docker
  if ! docker info >/dev/null 2>&1; then
    echo "Docker is not running. Start Docker Desktop, then re-run." >&2
    exit 1
  fi
}

run_suite() {
  local name="$1"
  shift
  log "$name"
  local start=$SECONDS
  "$@"
  printf '    %s passed in %ss\n' "$name" $((SECONDS - start))
}

run_tests() {
  require_docker
  require_cmd java
  require_cmd npm

  if [[ ! -d "$REPO_ROOT/web-frontend/node_modules" ]]; then
    log "web-frontend npm ci"
    (cd "$REPO_ROOT/web-frontend" && npm ci)
  fi

  run_suite "central-backend mvn verify" \
    "$REPO_ROOT/central-backend/mvnw" -B -f "$REPO_ROOT/central-backend/pom.xml" verify
  run_suite "plant-edge-service mvn test" \
    "$REPO_ROOT/plant-edge-service/mvnw" -B -f "$REPO_ROOT/plant-edge-service/pom.xml" test
  run_suite "web-frontend npm test" \
    npm --prefix "$REPO_ROOT/web-frontend" test
}

ensure_dev_tls() {
  if [[ -f "$REPO_ROOT/infra/certs/caddy.crt" && -f "$REPO_ROOT/infra/certs/ca.crt" && -f "$REPO_ROOT/infra/mosquitto/passwd" ]]; then
    return 0
  fi
  log "dev TLS / Mosquitto passwd missing; generating"
  "$REPO_ROOT/scripts/generate-dev-tls.sh"
}

wait_for_console() {
  local url="https://127.0.0.1/"
  local deadline=$((SECONDS + 120))
  log "waiting for $url"
  while (( SECONDS < deadline )); do
    if curl -kfsS -o /dev/null --max-time 5 "$url"; then
      echo "    console is up: https://localhost"
      echo "    edge diagnostics: http://127.0.0.1:8081/"
      return 0
    fi
    sleep 3
  done
  echo "console did not answer $url within 120s" >&2
  docker compose -f "$REPO_ROOT/docker-compose.dev.yml" ps >&2 || true
  return 1
}

deploy_dev() {
  require_docker
  require_cmd curl
  ensure_dev_tls
  log "docker compose -f docker-compose.dev.yml up -d --build"
  docker compose -f "$REPO_ROOT/docker-compose.dev.yml" up -d --build
  docker compose -f "$REPO_ROOT/docker-compose.dev.yml" ps
  wait_for_console
}

if (( RUN_TESTS )); then
  run_tests
fi
if (( RUN_DEPLOY )); then
  deploy_dev
fi

log "done"
