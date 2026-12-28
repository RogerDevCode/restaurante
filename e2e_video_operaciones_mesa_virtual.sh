#!/usr/bin/env bash
#
# e2e_video_operaciones_mesa_virtual.sh — Graba tutorial_operaciones_mesa_1_a_5_HD.mp4
# en un Xvfb propio (:98, 1280x720x24) con BD efímera MySQL 8.4 (3307), voz edge-tts
# (es-CL-LorenzoNeural), elipses y flechas sobre los componentes reales.
set -euo pipefail

cd "$(dirname "$0")"
ROOT="$(pwd)"

DISP=":99"
GEOM="1280x720x24"
OUT_DIR="/tmp/opencode/video_mesas"
mkdir -p "$OUT_DIR"

command -v docker >/dev/null || { echo "Falta Docker" >&2; exit 1; }
command -v Xvfb >/dev/null || { echo "Falta Xvfb" >&2; exit 1; }
command -v ffmpeg >/dev/null || { echo "Falta ffmpeg" >&2; exit 1; }
command -v edge-tts >/dev/null || { echo "Falta edge-tts" >&2; exit 1; }
command -v ant >/dev/null || { echo "Falta Apache Ant" >&2; exit 1; }
command -v java >/dev/null || { echo "Falta Java 21" >&2; exit 1; }

if (: >/dev/tcp/127.0.0.1/3307) 2>/dev/null; then
    echo "Puerto 3307 ocupado; libéralo antes de grabar." >&2
    exit 1
fi

PROYECTO="restaurante-video-mesas-$$-$(date +%s)"
COMPOSE=(docker compose -p "$PROYECTO" -f docker-compose.e2e.yml)
DIRECTORIO_E2E="$(mktemp -d "${TMPDIR:-/tmp}/restaurante-video-mesas-XXXXXX")"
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
    "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
    rm -rf -- "$DIRECTORIO_E2E"
    return "$rc"
}
trap limpiar EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# 1. Compilar proyecto y driver E2E (cumpliendo guardia RT-01)
export DB_URL='jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
export DB_NAME='restaurante_test'
export MYSQL_DATABASE='restaurante_test'
./mvnw -q test-compile -Plegacy-tests -pl restaurante-swing -am \
    -DDB_URL="$DB_URL" -DDB_NAME="$DB_NAME" -DMYSQL_DATABASE="$MYSQL_DATABASE"

# 2. Reutilizar Xvfb :99 si ya está activo, o levantarlo (1280x720x24)
if [[ -e "/tmp/.X11-unix/X99" ]] && DISPLAY="$DISP" xdotool getdisplaygeometry >/dev/null 2>&1; then
    echo "Reutilizando Xvfb $DISP existente"
else
    rm -f "/tmp/.X99-lock" "/tmp/.X11-unix/X99" 2>/dev/null || true
    DISPLAY="$DISP" Xvfb "$DISP" -screen 0 "$GEOM" > "$OUT_DIR/xvfb99.log" 2>&1 &
    XVFB_PID=$!
    for _ in $(seq 1 20); do
        if [[ -e "/tmp/.X11-unix/X99" ]]; then break; fi
        sleep 0.25
    done
    DISPLAY="$DISP" xdotool getdisplaygeometry >/dev/null || { echo "Xvfb $DISP no respondió" >&2; exit 1; }
fi

# 3. Levantar MySQL efímero en 3307
export DB_URL='jdbc:mysql://127.0.0.1:3307/restaurante_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
export DB_USER='restaurante_test_app'
export E2E_MYSQL_PASSWORD="${E2E_MYSQL_PASSWORD:-test_only_app_password}"
export DB_PASSWORD="$E2E_MYSQL_PASSWORD"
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

"${COMPOSE[@]}" up -d --wait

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

ESTADO_BOOTSTRAP="$("${COMPOSE[@]}" exec -T db sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N -e "SELECT valor FROM configuracion_sistema WHERE clave = '"'"'bootstrap_inicial_completado'"'"'" restaurante_test 2>/dev/null || true')"
if [[ "$ESTADO_BOOTSTRAP" != "1" ]]; then
    echo "== Bootstrap UI =="
    DISPLAY="$DISP" java "${JAVA_E2E_ARGS[@]}" -cp "$CP" Vista.BootstrapInicialE2EVirtual
fi

echo "== Seed Base UI =="
DISPLAY="$DISP" java "${JAVA_E2E_ARGS[@]}" -cp "$CP" Vista.SeedBaseE2EVirtual

echo "== Grabando tutorial de operaciones de mesa (1 a 5) =="
DISPLAY="$DISP" java "${JAVA_E2E_ARGS[@]}" -cp "$CP" Vista.VideoOperacionesMesaE2EVirtual

echo "== Ensamblando MP4 final con elipses, flechas y voz =="
python3 scripts/ensamblar_video_operaciones_mesa.py \
    --guion scripts/guion_operaciones_mesa.json \
    --mkv "$OUT_DIR/raw_operaciones_mesa.mkv" \
    --timestamps "$OUT_DIR/timestamps.json" \
    --salida-mp4 videos/tutorial_operaciones_mesa_1_a_5_HD.mp4 \
    --salida-srt videos/tutorial_operaciones_mesa_1_a_5_HD.srt

echo "== ffprobe =="
ffprobe -v error -show_entries format=duration,size \
    -show_entries stream=codec_type,codec_name,width,height,r_frame_rate,sample_rate,channels \
    -of default=noprint_wrappers=1 videos/tutorial_operaciones_mesa_1_a_5_HD.mp4
echo "VIDEO_OPERACIONES_MESA_OK"
