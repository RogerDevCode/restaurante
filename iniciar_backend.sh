#!/usr/bin/env bash
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$DIR"

if [ -f ".env" ]; then
    set -a
    # shellcheck disable=SC1091
    source ".env"
    set +a
fi

JAR_PATH="RestauranteBackend.jar"
if [ ! -f "$JAR_PATH" ] && [ -f "dist/RestauranteBackend.jar" ]; then
    JAR_PATH="dist/RestauranteBackend.jar"
fi
if [ ! -f "$JAR_PATH" ]; then
    echo "[ERROR] No se encontró RestauranteBackend.jar." >&2
    exit 1
fi

export API_HOST="${API_HOST:-0.0.0.0}"
export API_PORT="${API_PORT:-8080}"
echo "Iniciando Backend REST en ${API_HOST}:${API_PORT}..."
exec java -jar "$JAR_PATH"
