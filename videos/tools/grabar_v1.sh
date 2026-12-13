#!/usr/bin/env bash
# Graba el episodio especial V1 en dos actos contra la sesion demo
# (/tmp/kilo/sesion_video.sh: MySQL 3307 efimero + backend + Xvfb :99):
#   Acto 1 (Swing real): crea el plato y le asigna el grupo de variantes
#     Tamaño con Personal, Mediano y Familiar
#     (driver Robot Vista.VideoPlatoVariantesE2EVirtual + x11grab).
#   Acto 2 (PWA real): comandar el plato recien creado dos veces, una
#     con Personal y otra con Familiar (Playwright).
#
# Uso: bash videos/tools/grabar_v1.sh
# Salida: /tmp/kilo/video-raw-v1/acto1/{video.mp4,driver.log,inicio.txt}
#         /tmp/kilo/video-raw-v1/acto2/{video.webm,pasos.json}
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
SESION_ENV="${VIDEO_SESION_ENV:-/tmp/kilo/video_sesion.env}"
test -f "$SESION_ENV" || { echo "falta $SESION_ENV; levante la sesion con /tmp/kilo/sesion_video.sh"; exit 1; }
set -a; source "$SESION_ENV"; set +a
curl -fsS "$API_URL/api/v1/health" >/dev/null || { echo "backend de la sesion no responde en $API_URL"; exit 1; }
DISP="${VIDEO_DISPLAY:-:99}"
RAW="${VIDEO_RAW_DIR:-/tmp/kilo/video-raw-v1}"
mkdir -p "$RAW/acto1"

export DB_URL='jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
export DB_USER='restaurante_test_app'
export DB_PASSWORD='test_only_app_password'
export DB_NAME='restaurante_test'
export MYSQL_DATABASE='restaurante_test'
export BACKUP_HMAC_KEY='0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef'
export TZ='UTC'
export E2E_BD_DESECHABLE='SI'
export E2E_LOGIN_USERNAME='admin'
export E2E_LOGIN_PASSWORD='E2EBootstrap2026X'

echo "== Compilando tests =="
ant -q compile-test

echo "== Acto 1: Swing (DISPLAY=$DISP) =="
SALIDA="$RAW/acto1"
mkdir -p "$SALIDA" "/tmp/kilo/video-v1-work/acto1"
export E2E_WORKDIR="/tmp/kilo/video-v1-work/acto1"
INICIO="$(date +%s.%N)"
echo "$INICIO" > "$SALIDA/inicio.txt"
ffmpeg -y -v error -f x11grab -framerate 30 -video_size 1920x1080 -i "$DISP" \
    -c:v libx264 -preset veryfast -crf 19 -pix_fmt yuv420p "$SALIDA/video.mp4" &
FFMPEG_PID=$!
sleep 2
set +e
DISPLAY="$DISP" java -De2e.permitir=SI -Drestaurante.instancia.puerto=0 \
    -DDB_URL="$DB_URL" -DDB_USER="$DB_USER" -DDB_PASSWORD="$DB_PASSWORD" \
    -DDB_NAME="$DB_NAME" -DMYSQL_DATABASE="$MYSQL_DATABASE" \
    -DBACKUP_HMAC_KEY="$BACKUP_HMAC_KEY" \
    -cp "build/classes:build/test/classes:librerias/*" \
    Vista.VideoPlatoVariantesE2EVirtual > "$SALIDA/driver.log" 2>&1
CODIGO=$?
set -e
sleep 1
kill -INT "$FFMPEG_PID" 2>/dev/null || true
wait "$FFMPEG_PID" 2>/dev/null || true
if [ "$CODIGO" -ne 0 ]; then
    echo "VIDEO_V1_ACTO1_FALLO (exit=$CODIGO); ultimas lineas del driver:"
    tail -n 25 "$SALIDA/driver.log"
    exit 1
fi
grep -q "VIDEO_V1_OK" "$SALIDA/driver.log" || { echo "VIDEO_V1_ACTO1_FALLO: sin marcador OK"; exit 1; }
echo "VIDEO_V1_ACTO1_OK: $SALIDA/video.mp4"

echo "== Acto 2: PWA (Playwright, $API_URL) =="
RESTAURANTE_API_URL="$API_URL" VIDEO_RAW_DIR="$RAW" python3 videos/tools/grabar_plato_variantes.py
echo "GRABACION_V1_OK"
