#!/usr/bin/env bash
#
# e2e_fase6_remota_virtual.sh — E2E de Fase 6 con backend separado.
#
# Levanta un MySQL 8.4 efímero (esquema oficial + BD-test.sql en 3307), arranca
# el backend Javalin en un puerto libre y ejecuta por la interfaz (Xvfb :99,
# mouse/teclado virtuales) Vista.Fase6RemotaE2EVirtual:
#   1. Login del Swing contra la API remota (RESTAURANTE_API_URL).
#   2. Dos cuentas rápidas cobradas por el backend (facturas fiscales).
#   3. Una factura anulada por F8 (nota de crédito remota e idempotente).
#   4. Cierre Z emitido por el backend y PDF local desde el snapshot remoto.
#
# Prohibido preparar o verificar estado con DAOs, servicios o SQL: la siembra
# inicial es BD-test.sql (fixture versionado) y todo lo demás ocurre por UI.
#
# El proyecto Compose es SIEMPRE explícito y se destruye al salir.
set -euo pipefail

cd "$(dirname "$0")"
ROOT="$(pwd)"

for dependency in docker Xvfb xdotool ant java curl python3; do
    command -v "$dependency" >/dev/null || { echo "Falta dependencia: $dependency" >&2; exit 1; }
done

if (: >/dev/tcp/127.0.0.1/3307) 2>/dev/null; then
    echo "El puerto 3307 ya está ocupado; no se detendrá ningún servicio existente." >&2
    exit 1
fi

PROJECT="restaurante-fase6-remota-$$-$(date +%s)"
WORKDIR="$(mktemp -d "${TMPDIR:-/tmp}/restaurante-fase6-remota-XXXXXX")"
mkdir -p "$WORKDIR/bin" "$WORKDIR/facturas" "$WORKDIR/backend"

# lp falso: la comanda del backend y los tickets locales no deben tocar CUPS real.
# Registra invocaciones/contenido en LP_LOG para poder auditar quién imprimió.
cat > "$WORKDIR/bin/lp" <<'LP'
#!/bin/sh
if [ -n "${LP_LOG:-}" ]; then
    {
        printf 'CALL'
        printf ' %s' "$@"
        printf '\n'
        if [ "$#" -eq 0 ]; then
            cat
        fi
        printf '\n---END---\n'
    } >> "$LP_LOG"
else
    if [ "$#" -eq 0 ]; then
        cat >/dev/null
    fi
fi
exit 0
LP
chmod +x "$WORKDIR/bin/lp"
export LP_LOG="$WORKDIR/lp.log"
: > "$LP_LOG"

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
      - fase6_mysql_data:/var/lib/mysql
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
  fase6_mysql_data:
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
export E2E_WORKDIR="$WORKDIR"
export E2E_DIAG_SCREENSHOT="${TMPDIR:-/tmp}/restaurante-e2e-fase6-$$.png"
export PDF_FACTURAS_DIR="$WORKDIR/facturas"
export E2E_LOGIN_USERNAME='admin'
export E2E_LOGIN_PASSWORD='E2EBootstrap2026X'
export PATH="$WORKDIR/bin:$PATH"
export CUPS_SERVER='127.0.0.1:65534'
export ACCION_IMPRESION='IMPRIMIR'

echo "== MySQL efímero ($PROJECT) =="
"${COMPOSE[@]}" up -d --wait
./inicializar_bd_test.sh --datos

echo "== Empaquetando módulos (shared, backend y cliente Swing) =="
./mvnw -q -DskipTests package

PUERTO_API="$(python3 - <<'PY'
import socket
s = socket.socket()
s.bind(("127.0.0.1", 0))
print(s.getsockname()[1])
s.close()
PY
)"

echo "== Backend separado en 127.0.0.1:$PUERTO_API =="
(
    cd "$WORKDIR/backend"
    exec env \
        DB_URL="$DB_URL" \
        DB_USER="$DB_USER" \
        DB_PASSWORD="$DB_PASSWORD" \
        DB_NAME="$DB_NAME" \
        API_HOST='127.0.0.1' \
        API_PORT="$PUERTO_API" \
        AUTH_TOKEN_SECRET='fase6-e2e-remota-0123456789abcdef0123456789abcdef' \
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
echo "BACKEND_REMOTO_OK: $(cat "$WORKDIR/health.json")"

export RESTAURANTE_API_URL="http://127.0.0.1:$PUERTO_API"
export E2E_SIN_DRIVER_MYSQL='SI'
# Jackson y demás dependencias del cliente HTTP viven en el jar sombreado.
export E2E_CLASSPATH_EXTRA="$(ls "$ROOT"/restaurante-swing/target/restaurante-swing-*.jar | grep -v '/original-' | head -n 1)"

CLASE="${1:-Vista.Fase6RemotaE2EVirtual}"
EVIDENCIA_E2E="$ROOT/evidencias/produccion/$(date +%Y-%m-%d)"
mkdir -p "$EVIDENCIA_E2E"
echo "== E2E remoto ($CLASE) =="
./e2e_virtual.sh "$CLASE" 2>&1 | tee "$EVIDENCIA_E2E/e2e_remoto_${CLASE}.log"
