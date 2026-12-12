#!/usr/bin/env bash
# Graba episodios de caja (C1-C7) del tutorial: ffmpeg x11grab sobre el
# Xvfb :99 de la sesion demo mientras el driver Robot (VideoCajaE2EVirtual)
# ejecuta el flujo real en el Swing monolitico, contra la BD demo 3307.
#
# Uso: DISPLAY debe ser :99 (sesion levantada por /tmp/kilo/sesion_video.sh
#      o cualquier Xvfb 1920x1080 previo) y MySQL demo en 3307.
#      bash videos/tools/grabar_caja.sh C2 C3
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
DISP="${DISPLAY:-:99}"
RAW="${VIDEO_RAW_DIR:-/tmp/kilo/video-raw-caja}"
mkdir -p "$RAW"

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

for EP in "$@"; do
    EP="$(echo "$EP" | tr '[:lower:]' '[:upper:]')"
    SALIDA="$RAW/$EP"
    mkdir -p "$SALIDA" "/tmp/kilo/video-caja-work/$EP"
    export E2E_WORKDIR="/tmp/kilo/video-caja-work/$EP"
    echo "== Grabando episodio $EP (DISPLAY=$DISP) =="
    INICIO="$(date +%s.%N)"
    echo "$INICIO" > "$SALIDA/inicio.txt"
    ffmpeg -y -v error -f x11grab -framerate 30 -video_size 1920x1080 -i "$DISP" \
        -c:v libx264 -preset veryfast -crf 19 -pix_fmt yuv420p "$SALIDA/video.mp4" &
    FFMPEG_PID=$!
    sleep 2
    set +e
    DISPLAY="$DISP" java -De2e.permitir=SI -Drestaurante.instancia.puerto=0 \
        -Dvideo.episodio="$EP" \
        -DDB_URL="$DB_URL" -DDB_USER="$DB_USER" -DDB_PASSWORD="$DB_PASSWORD" \
        -DDB_NAME="$DB_NAME" -DMYSQL_DATABASE="$MYSQL_DATABASE" \
        -DBACKUP_HMAC_KEY="$BACKUP_HMAC_KEY" \
        -cp "build/classes:build/test/classes:librerias/*" \
        Vista.VideoCajaE2EVirtual > "$SALIDA/driver.log" 2>&1
    CODIGO=$?
    set -e
    sleep 1
    kill -INT "$FFMPEG_PID" 2>/dev/null || true
    wait "$FFMPEG_PID" 2>/dev/null || true
    if [ "$CODIGO" -ne 0 ]; then
        echo "VIDEO_${EP}_FALLO (exit=$CODIGO); ultimas lineas del driver:"
        tail -n 25 "$SALIDA/driver.log"
        exit 1
    fi
    grep -q "VIDEO_${EP}_OK" "$SALIDA/driver.log" || { echo "VIDEO_${EP}_FALLO: sin marcador OK"; exit 1; }
    echo "VIDEO_${EP}_CRUDO_OK: $SALIDA/video.mp4"
done
echo "GRABACION_CAJA_OK"
