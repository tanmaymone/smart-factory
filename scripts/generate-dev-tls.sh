#!/usr/bin/env bash
# Generates dev TLS material, Mosquitto passwd/acl, and seeds .env for docker-compose.dev.yml.
# Optional: DEV_DOMAIN=myplant.local ./scripts/generate-dev-tls.sh
set -euo pipefail
REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO_ROOT"

resolve_dev_domain() {
  if [[ -n "${1:-}" ]]; then
    echo "$1"
    return
  fi
  if [[ -n "${DEV_DOMAIN:-}" ]]; then
    echo "$DEV_DOMAIN"
    return
  fi
  if [[ -f "$REPO_ROOT/.env" ]]; then
    local from_env
    from_env="$(grep -E '^[[:space:]]*DEV_DOMAIN[[:space:]]*=' "$REPO_ROOT/.env" 2>/dev/null | tail -1 | sed -E 's/^[^=]+=//;s/^[[:space:]]+//;s/[[:space:]]+$//')"
    if [[ -n "$from_env" ]]; then
      echo "$from_env"
      return
    fi
  fi
  echo "sf.local"
}

DEV_DOMAIN="$(resolve_dev_domain "${DEV_DOMAIN:-}")"
DEV_DOMAIN="$(echo "$DEV_DOMAIN" | tr '[:upper:]' '[:lower:]')"
PUBLIC_BASE_URL="https://${DEV_DOMAIN}"

CENTRAL_USER="${MQTT_CENTRAL_USERNAME:-central-backend}"
CENTRAL_PASS="${MQTT_CENTRAL_PASSWORD:-central-dev}"
HEALTH_USER="${MQTT_HEALTH_USERNAME:-healthcheck}"
HEALTH_PASS="${MQTT_HEALTH_PASSWORD:-healthcheck-dev}"
EDGE_USER="${MQTT_EDGE_USERNAME:-edge-INDORE}"
EDGE_PASS="${MQTT_EDGE_PASSWORD:-edge-indore-dev}"
PUNE_PASS="${MQTT_EDGE_PUNE_PASSWORD:-edge-pune-dev}"

CERTS_DIR="$REPO_ROOT/infra/certs"
MOSQ_DIR="$REPO_ROOT/infra/mosquitto"
mkdir -p "$CERTS_DIR"

if [[ ! -f "$CERTS_DIR/ca.crt" ]]; then
  # LibreSSL (macOS default) rejects -extensions/-extfile on "req -x509"; use -config instead.
  cat > "$CERTS_DIR/ca.cnf" <<'EOF'
[ req ]
distinguished_name = dn
x509_extensions = v3_ca
prompt = no

[ dn ]
CN = Smart Factory Dev CA

[ v3_ca ]
basicConstraints = critical,CA:TRUE
keyUsage = critical, keyCertSign, cRLSign
subjectKeyIdentifier = hash
EOF
  openssl req -x509 -newkey rsa:2048 -keyout "$CERTS_DIR/ca.key" -out "$CERTS_DIR/ca.crt" \
    -days 3650 -nodes -config "$CERTS_DIR/ca.cnf"
  rm -f "$CERTS_DIR/ca.cnf" "$CERTS_DIR/ca.ext"
fi

make_server_cert() {
  local name="$1"
  shift
  local ext="$CERTS_DIR/$name.ext"
  local san="subjectAltName = DNS:localhost"
  for d in "$@"; do
    if [[ "$d" != "localhost" ]]; then
      san="$san, DNS:$d"
    fi
  done
  san="$san, IP:127.0.0.1"
  cat > "$ext" <<EOF
[ v3_server ]
basicConstraints = CA:FALSE
keyUsage = critical, digitalSignature, keyEncipherment
extendedKeyUsage = serverAuth
authorityKeyIdentifier = keyid,issuer
$san
EOF
  openssl req -newkey rsa:2048 -keyout "$CERTS_DIR/$name.key" -out "$CERTS_DIR/$name.csr" \
    -nodes -subj "/CN=$name"
  openssl x509 -req -in "$CERTS_DIR/$name.csr" -CA "$CERTS_DIR/ca.crt" -CAkey "$CERTS_DIR/ca.key" \
    -CAcreateserial -out "$CERTS_DIR/$name.crt" -days 365 \
    -extensions v3_server -extfile "$ext"
  rm -f "$CERTS_DIR/$name.csr" "$ext"
}

make_server_cert broker mosquitto host.docker.internal
make_server_cert caddy caddy host.docker.internal "$DEV_DOMAIN"

ENV_FILE="$REPO_ROOT/.env"
if [[ ! -f "$ENV_FILE" && -f "$REPO_ROOT/.env.example" ]]; then
  cp "$REPO_ROOT/.env.example" "$ENV_FILE"
fi
touch "$ENV_FILE"

ensure_env() {
  local key="$1" val="$2"
  if ! grep -qE "^[[:space:]]*${key}[[:space:]]*=" "$ENV_FILE" 2>/dev/null; then
    echo "${key}=${val}" >> "$ENV_FILE"
  fi
}

STEP_UP_SECRET="$(openssl rand -hex 32)"

ensure_env MQTT_CENTRAL_PASSWORD "$CENTRAL_PASS"
ensure_env MQTT_PASSWORD "$EDGE_PASS"
ensure_env MQTT_USERNAME "$EDGE_USER"
ensure_env MQTT_EDGE_USERNAME "$EDGE_USER"
ensure_env MQTT_EDGE_PASSWORD "$EDGE_PASS"
ensure_env MQTT_HEALTH_PASSWORD "$HEALTH_PASS"
ensure_env LOGBOOK_OBJECT_ACCESS_KEY "minioadmin"
ensure_env LOGBOOK_OBJECT_SECRET_KEY "minioadmin-dev"
ensure_env LOGBOOK_OBJECT_BUCKET "smart-factory-logbook"
ensure_env DEV_DOMAIN "$DEV_DOMAIN"
ensure_env PUBLIC_BASE_URL "$PUBLIC_BASE_URL"
ensure_env LOGBOOK_WEBAUTHN_RP_ID "$DEV_DOMAIN"
ensure_env LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS "$PUBLIC_BASE_URL"
ensure_env LOGBOOK_STEP_UP_SECRET "$STEP_UP_SECRET"

if ! docker run --rm -v "$MOSQ_DIR:/out" eclipse-mosquitto:2 sh -c \
  "mosquitto_passwd -b -c /out/passwd '$CENTRAL_USER' '$CENTRAL_PASS' && \
   mosquitto_passwd -b /out/passwd '$HEALTH_USER' '$HEALTH_PASS' && \
   mosquitto_passwd -b /out/passwd edge-INDORE '$EDGE_PASS' && \
   mosquitto_passwd -b /out/passwd edge-PUNE '$PUNE_PASS'"; then
  echo "error: docker failed while writing Mosquitto passwd (is Docker Desktop running?)" >&2
  exit 1
fi

if [[ ! -f "$MOSQ_DIR/acl" && -f "$MOSQ_DIR/acl.example" ]]; then
  cp "$MOSQ_DIR/acl.example" "$MOSQ_DIR/acl"
fi

echo "Dev TLS generated under infra/certs (DEV_DOMAIN=$DEV_DOMAIN); passwd and acl under infra/mosquitto."