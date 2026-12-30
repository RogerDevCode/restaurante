#!/usr/bin/env bash
#
# e2e_tablet_mesero_virtual.sh — E2E de la comandera PWA con un mesonero real.
#
# Levanta un MySQL 8.4 efímero (esquema oficial + BD-test.sql en 3307), arranca
# el backend Javalin en un puerto libre y ejecuta test/tablet/mesero_pwa_e2e.py
# (Playwright, Chromium headless) contra la PWA servida por el propio backend:
#   1. Login PIN del mesonero en el keypad (el alta va por la API con token admin).
#   2. Mesa libre, dos platos del catálogo, chip de indicación (N1) y chip de
#      variante (N2) en el plato con cocina; "Enviar a cocina" desmarcado en el otro.
#   3. Despacho: la comanda enviada contiene solo el plato con cocina, con su
#      indicación y variante (verificado por la API de comandas de la mesa).
#   4. Reenvío desde la vista de comandas: crea la marcha #2 una sola vez; el
#      segundo intento se reporta repetido sin duplicar en cocina.
#
# Todo lo verificable ocurre por la interfaz o por la API pública: prohibido
# preparar o comprobar estado con SQL/DAOs. La siembra inicial es el fixture
# versionado BD-test.sql. El proyecto Compose es SIEMPRE explícito y se
# destruye al salir.
set -euo pipefail

cd "$(dirname "$0")"
ROOT="$(pwd)"

for dependency in docker java curl python3; do
    command -v "$dependency" >/dev/null || { echo "Falta dependencia: $dependency" >&2; exit 1; }
done
python3 -c "import playwright" >/dev/null 2>&1 \
    || { echo "Falta el paquete python playwright (pip install playwright)" >&2; exit 1; }

if (: >/dev/tcp/127.0.0.1/3307) 2>/dev/null; then
    echo "El puerto 3307 ya está ocupado; no se detendrá ningún servicio existente." >&2
    exit 1
fi

PROJECT="restaurante-tablet-e2e-$$-$(date +%s)"
WORKDIR="$(mktemp -d "${TMPDIR:-/tmp}/restaurante-tablet-e2e-XXXXXX")"
mkdir -p "$WORKDIR/bin" "$WORKDIR/backend"

# lp falso: la comanda del backend no debe tocar CUPS real.
cat > "$WORKDIR/bin/lp" <<'LP'
#!/bin/sh
exit 0
LP
chmod +x "$WORKDIR/bin/lp"

COMPOSE_FILE="$WORKDIR/compose.yml"
cat > "$COMPOSE_FILE" <<EOF
services:
  db:
    image: mysql:8.4.11
    environment:
      MYSQL_DATABASE: restaurante_test
      MYSQL_ROOT_PASSWORD: test_root_pass
    command: --log-bin-trust-function-creators=1
    ports:
      - "127.0.0.1:3307:3306"
    volumes:
      - tablet_mysql_data:/var/lib/mysql
      - type: bind
        source: "$ROOT/db/e2e/001-esquema.sql"
        target: /docker-entrypoint-initdb.d/001-esquema.sql
        read_only: true
      - type: bind
        source: "$ROOT/db/e2e/002-privilegios.sql"
        target: /docker-entrypoint-initdb.d/002-privilegios.sql
        read_only: true
    healthcheck:
      test: ["CMD-SHELL", "mysqladmin ping --host=127.0.0.1 --user=root --password=\"\$\${MYSQL_ROOT_PASSWORD}\" --silent"]
      interval: 5s
      timeout: 5s
      retries: 24
      start_period: 30s
volumes:
  tablet_mysql_data:
EOF
COMPOSE=(docker compose -p "$PROJECT" -f "$COMPOSE_FILE")

BACKEND_PID=""
cleanup() {
    local exit_code=$?
    if [[ -n "$BACKEND_PID" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
        kill "$BACKEND_PID" 2>/dev/null || true
        wait "$BACKEND_PID" 2>/dev/null || true
    fi
    if (( exit_code != 0 )); then
        echo "== Log del backend (últimas 120 líneas) ==" >&2
        tail -n 120 "$WORKDIR/backend.log" >&2 2>/dev/null || true
        "${COMPOSE[@]}" logs --no-color db >&2 || true
    fi
    "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
    rm -rf -- "$WORKDIR"
    return "$exit_code"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

export DB_URL='jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
export DB_USER='restaurante_test_app'
export DB_PASSWORD='test_only_app_password'
export DB_NAME='restaurante_test'
export MYSQL_DATABASE='restaurante_test'
export BACKUP_HMAC_KEY='0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef'
export TZ='UTC'
export E2E_BD_DESECHABLE='SI'
export PATH="$WORKDIR/bin:$PATH"
export CUPS_SERVER='127.0.0.1:65534'
export ACCION_IMPRESION='IMPRIMIR'

echo "== MySQL efímero ($PROJECT) =="
"${COMPOSE[@]}" up -d --wait
./inicializar_bd_test.sh --datos

echo "== Empaquetando backend (shared + backend) =="
./mvnw -q -DskipTests -pl restaurante-backend -am package

PUERTO_API="$(python3 - <<'PY'
import socket
s = socket.socket()
s.bind(("127.0.0.1", 0))
print(s.getsockname()[1])
s.close()
PY
)"

echo "== Backend en 127.0.0.1:$PUERTO_API =="
(
    cd "$WORKDIR/backend"
    exec env \
        DB_URL="$DB_URL" \
        DB_USER="$DB_USER" \
        DB_PASSWORD="$DB_PASSWORD" \
        DB_NAME="$DB_NAME" \
        API_HOST='127.0.0.1' \
        API_PORT="$PUERTO_API" \
        AUTH_TOKEN_SECRET='tablet-e2e-mesero-0123456789abcdef0123456789abcdef' \
        IMPRESION_COMANDA_MODO='LOCAL' \
        TZ='UTC' \
        PATH="$WORKDIR/bin:$PATH" \
        java -jar "$(ls "$ROOT"/restaurante-backend/target/restaurante-backend-*.jar | grep -v '/original-' | head -n 1)"
) > "$WORKDIR/backend.log" 2>&1 &
BACKEND_PID=$!

for _ in $(seq 1 120); do
    if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
        echo "El backend terminó antes de responder; revisa el log." >&2
        exit 1
    fi
    if curl -fsS "http://127.0.0.1:$PUERTO_API/api/v1/health" > "$WORKDIR/health.json" 2>/dev/null; then
        break
    fi
    sleep 0.5
done
curl -fsS "http://127.0.0.1:$PUERTO_API/api/v1/health" >/dev/null \
    || { echo "El backend no respondió en /api/v1/health." >&2; exit 1; }
echo "BACKEND_OK: $(cat "$WORKDIR/health.json")"

export RESTAURANTE_API_URL="http://127.0.0.1:$PUERTO_API"
PY_E2E="${1:-$ROOT/test/tablet/mesero_pwa_e2e.py}"
echo "== E2E PWA: $PY_E2E =="
python3 "$PY_E2E"
