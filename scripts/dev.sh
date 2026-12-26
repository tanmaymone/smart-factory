#!/usr/bin/env bash
# Run every automated suite, then build and start the laptop dev stack.
#
#   ./scripts/dev.sh
#   ./scripts/dev.sh --tests-only
#   ./scripts/dev.sh --deploy-only
#   ./scripts/dev.sh --deploy-only --fresh   # down -v, then up (empty DB + Flyway)
#
# Transcript: logs/dev-test-build-deploy/<timestamp>.log (latest 5 kept).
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

# Drop transcripts older than the newest `keep` files.
prune_run_logs() {
  local dir="$1"
  local keep="$2"
  local f
  local -a ranked=()
  while IFS= read -r f; do
    [[ -n "$f" ]] || continue
    ranked+=("$f")
  done < <(ls -1t "$dir"/*.log 2>/dev/null || true)
  local i
  for (( i=keep; i<${#ranked[@]}; i++ )); do
    rm -f "${ranked[$i]}"
  done
}

# Re-invoke once under tee so the terminal and the transcript match.
# --help stays on the terminal only.
if [[ -z "${DEV_DEPLOY_LOG_ACTIVE:-}" ]]; then
  for arg in "$@"; do
    case "$arg" in
      -h|--help)
        export DEV_DEPLOY_LOG_ACTIVE=1
        exec "$0" "$@"
        ;;
    esac
  done

  LOG_DIR="$REPO_ROOT/logs/dev-test-build-deploy"
  mkdir -p "$LOG_DIR"
  stamp="$(date +%Y%m%d-%H%M%S)"
  LOG_FILE="$LOG_DIR/${stamp}.log"
  if [[ -e "$LOG_FILE" ]]; then
    LOG_FILE="$LOG_DIR/${stamp}-$$.log"
  fi

  export DEV_DEPLOY_LOG_ACTIVE=1
  {
    printf '==> %s\n' "$(date '+%Y-%m-%d %H:%M:%S') ${0} ${*:-}"
    printf '==> full log: %s (latest 5 kept)\n' "$LOG_FILE"
  } | tee "$LOG_FILE"

  set +e
  "$0" "$@" 2>&1 | tee -a "$LOG_FILE"
  status=${PIPESTATUS[0]}
  set -e

  printf '==> exit %s\n' "$status" | tee -a "$LOG_FILE"
  prune_run_logs "$LOG_DIR" 5
  exit "$status"
fi

cd "$REPO_ROOT"

RUN_TESTS=1
RUN_DEPLOY=1
FRESH_DEPLOY=0
for arg in "$@"; do
  case "$arg" in
    --tests-only) RUN_DEPLOY=0 ;;
    --deploy-only) RUN_TESTS=0 ;;
    --fresh) FRESH_DEPLOY=1 ;;
    -h|--help)
      sed -n '2,19p' "$0"
      exit 0
      ;;
    *)
      echo "unknown argument: $arg" >&2
      echo "usage: $0 [--tests-only|--deploy-only] [--fresh]" >&2
      exit 2
      ;;
  esac
done

if (( FRESH_DEPLOY && ! RUN_DEPLOY )); then
  echo "--fresh requires deployment (omit --tests-only, or use --deploy-only)" >&2
  exit 2
fi

log() { printf '\n==> %s\n' "$*"; }

require_cmd() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "missing command: $1" >&2
    exit 1
  fi
}

# Non-login shells (and bare `bash script.sh`) often omit nvm from PATH.
ensure_npm() {
  if command -v npm >/dev/null 2>&1; then
    return 0
  fi
  local nvm_dir="${NVM_DIR:-$HOME/.nvm}"
  if [[ -s "$nvm_dir/nvm.sh" ]]; then
    # shellcheck source=/dev/null
    . "$nvm_dir/nvm.sh"
  fi
  if ! command -v npm >/dev/null 2>&1; then
    echo "missing command: npm (install Node.js or run: source \"\$NVM_DIR/nvm.sh\")" >&2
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
  ensure_npm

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
  local compose=(docker compose -f "$REPO_ROOT/docker-compose.dev.yml")
  if (( FRESH_DEPLOY )); then
    log "fresh deploy: stopping dev stack and removing volumes (TimescaleDB, MinIO, edge buffer, …)"
    "${compose[@]}" down -v --remove-orphans
  fi
  log "docker compose -f docker-compose.dev.yml up -d --build"
  "${compose[@]}" up -d --build
  "${compose[@]}" ps
  wait_for_console
}

if (( RUN_TESTS )); then
  run_tests
fi
if (( RUN_DEPLOY )); then
  deploy_dev
fi

log "done"
