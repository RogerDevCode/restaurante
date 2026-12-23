#!/usr/bin/env bash
set -euo pipefail

# Linux no inicia el backend en segundo plano. Si RESTAURANTE_API_URL apunta
# a localhost, ejecute iniciar_backend.sh en otra terminal primero.

DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$DIR"

if [ -f ".env" ]; then
    set -a
    # shellcheck disable=SC1091
    source ".env"
    set +a
fi

JAR_PATH="RestauranteCliente.jar"
if [ ! -f "$JAR_PATH" ] && [ -f "dist/RestauranteCliente.jar" ]; then
    JAR_PATH="dist/RestauranteCliente.jar"
fi
if [ ! -f "$JAR_PATH" ] && [ -f "Restaurante.jar" ]; then
    JAR_PATH="Restaurante.jar"
fi
if [ ! -f "$JAR_PATH" ]; then
    echo "[ERROR] No se encontró RestauranteCliente.jar." >&2
    exit 1
fi

export RESTAURANTE_API_URL="${RESTAURANTE_API_URL:-http://127.0.0.1:8080}"
echo "Iniciando Cliente Swing conectado a ${RESTAURANTE_API_URL}..."
exec java -jar "$JAR_PATH"
