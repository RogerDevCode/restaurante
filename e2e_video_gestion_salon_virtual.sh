#!/usr/bin/env bash
#
# e2e_video_gestion_salon_virtual.sh — Graba videos/tutorial_gestion_salon_mesas_unidas_HD.mp4
# en Xvfb exclusivo (:98, 1280x720x24) con MySQL 8.4 efímero propio (puerto 3308),
# voz edge-tts (es-CL-LorenzoNeural), elipses y flechas sobre los componentes reales.
set -euo pipefail

cd "$(dirname "$0")"
ROOT="$(pwd)"

DISP=":98"
GEOM="1280x720x24"
MYSQL_PORT="${VIDEO_MYSQL_PORT:-3308}"
OUT_DIR="/tmp/opencode/video_gestion_salon"
mkdir -p "$OUT_DIR"

command -v docker >/dev/null || { echo "Falta Docker" >&2; exit 1; }
command -v Xvfb >/dev/null || { echo "Falta Xvfb" >&2; exit 1; }
command -v ffmpeg >/dev/null || { echo "Falta ffmpeg" >&2; exit 1; }
command -v edge-tts >/dev/null || { echo "Falta edge-tts" >&2; exit 1; }
command -v java >/dev/null || { echo "Falta Java 21" >&2; exit 1; }

if (: >/dev/tcp/127.0.0.1/"$MYSQL_PORT") 2>/dev/null; then
    echo "Puerto $MYSQL_PORT ocupado; libéralo antes de grabar." >&2
    exit 1
fi

CONTAINER_NAME="restaurante-video-salon-$$-$(date +%s)"
DIRECTORIO_E2E="$(mktemp -d "${TMPDIR:-/tmp}/restaurante-video-salon-XXXXXX")"
mkdir -p "$DIRECTORIO_E2E/bin" "$DIRECTORIO_E2E/facturas"
cat > "$DIRECTORIO_E2E/bin/lp" <<'LP'
#!/bin/sh
exit 0
LP
chmod +x "$DIRECTORIO_E2E/bin/lp"

XVFB_PID=""
limpiar() {
    local rc=$?
    if [[ -n "$XVFB_PID" ]] && kill -0 "$XVFB_PID" 2>/dev/null; then
        kill "$XVFB_PID" 2>/dev/null || true
        wait "$XVFB_PID" 2>/dev/null || true
    fi
    docker rm -fv "$CONTAINER_NAME" >/dev/null 2>&1 || true
    rm -rf -- "$DIRECTORIO_E2E"
    return "$rc"
}
trap limpiar EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# 1. Compilar proyecto y driver E2E (cumpliendo guardia RT-01)
./mvnw -q test-compile -Plegacy-tests -pl restaurante-swing -am \
    -DDB_URL='jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC' \
    -DDB_NAME='restaurante_test' -DMYSQL_DATABASE='restaurante_test'

# 2. Levantar Xvfb :98 exclusivo (1280x720x24) sin tocar :99 ni :0.0
if ! pgrep -f "Xvfb $DISP" >/dev/null 2>&1; then
    rm -f "/tmp/.X98-lock" "/tmp/.X11-unix/X98" 2>/dev/null || true
    Xvfb "$DISP" -screen 0 "$GEOM" -ac > "$OUT_DIR/xvfb98.log" 2>&1 &
    XVFB_PID=$!
    for _ in $(seq 1 25); do
        if [[ -e "/tmp/.X11-unix/X98" ]] && DISPLAY="$DISP" xdotool getdisplaygeometry >/dev/null 2>&1; then
            break
        fi
        sleep 0.25
    done
fi
DISPLAY="$DISP" xdotool getdisplaygeometry >/dev/null || { echo "Xvfb $DISP no respondió" >&2; exit 1; }

# 3. Levantar MySQL 8.4 efímero aislado en puerto 3308 y cargar BD-test.sql
docker run -d --name "$CONTAINER_NAME" \
    -p "127.0.0.1:${MYSQL_PORT}:3306" \
    -e MYSQL_ROOT_PASSWORD=test_only_root_password \
    -e MYSQL_DATABASE=restaurante_test \
    -e MYSQL_USER=restaurante_test_app \
    -e MYSQL_PASSWORD=test_only_app_password \
    mysql:8.4 >/dev/null

for _ in $(seq 1 45); do
    if docker exec "$CONTAINER_NAME" mysql -uroot -ptest_only_root_password -e "SELECT 1" restaurante_test >/dev/null 2>&1; then
        break
    fi
    sleep 1
done

docker exec -i "$CONTAINER_NAME" mysql -uroot -ptest_only_root_password restaurante_test < db/e2e/001-esquema.sql
docker exec -i "$CONTAINER_NAME" mysql -uroot -ptest_only_root_password restaurante_test < db/e2e/002-privilegios.sql
docker exec -i "$CONTAINER_NAME" mysql -uroot -ptest_only_root_password restaurante_test < BD-test.sql

export DB_URL="jdbc:mysql://127.0.0.1:${MYSQL_PORT}/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
export DB_USER='restaurante_test_app'
export DB_PASSWORD='test_only_app_password'
export DB_NAME='restaurante_test'
export MYSQL_DATABASE='restaurante_test'
export BACKUP_HMAC_KEY='0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef'
export TZ='UTC'
export E2E_WORKDIR="$DIRECTORIO_E2E"
export E2E_BD_DESECHABLE='SI'
export PDF_FACTURAS_DIR="$DIRECTORIO_E2E/facturas"
export E2E_LOGIN_USERNAME='admin'
export E2E_LOGIN_PASSWORD='E2EBootstrap2026X'
export PATH="$DIRECTORIO_E2E/bin:$PATH"
export CUPS_SERVER='127.0.0.1:65534'
export ACCION_IMPRESION='IMPRIMIR'
export VIDEO_RAW_OUT_DIR="$OUT_DIR"
export VIDEO_ESCALA_PCT="${VIDEO_ESCALA_PCT:-100}"

CP="restaurante-swing/target/test-classes:restaurante-swing/target/classes:restaurante-shared/target/classes:librerias/*"
JAVA_E2E_ARGS=(
    -De2e.permitir=SI
    -Drestaurante.instancia.puerto=0
    -DDB_URL="$DB_URL"
    -DDB_USER="$DB_USER"
    -DDB_PASSWORD="$DB_PASSWORD"
    -DDB_NAME="$DB_NAME"
    -DMYSQL_DATABASE="$MYSQL_DATABASE"
)

echo "== Grabando tutorial completo de Gestión de Salón y Mesas Unidas =="
DISPLAY="$DISP" java "${JAVA_E2E_ARGS[@]}" -cp "$CP" Vista.VideoGestionSalonE2EVirtual

echo "== Ensamblando MP4 final con elipses, flechas y voz =="
python3 scripts/ensamblar_video_operaciones_mesa.py \
    --guion scripts/guion_gestion_salon_mesas_unidas.json \
    --mkv "$OUT_DIR/raw_gestion_salon.mkv" \
    --timestamps "$OUT_DIR/timestamps.json" \
    --salida-mp4 videos/tutorial_gestion_salon_mesas_unidas_HD.mp4 \
    --salida-srt videos/tutorial_gestion_salon_mesas_unidas_HD.srt

echo "== ffprobe =="
ffprobe -v error -show_entries format=duration,size \
    -show_entries stream=codec_type,codec_name,width,height,r_frame_rate,sample_rate,channels \
    -of default=noprint_wrappers=1 videos/tutorial_gestion_salon_mesas_unidas_HD.mp4
echo "VIDEO_GESTION_SALON_OK"
