#!/usr/bin/env bash
# =============================================================================
# run.sh - Lanzador unificado del Sistema Restaurante 2026 (Linux)
#
#   ./run.sh                 Aplicacion Swing completa (monolitico), desacoplada
#                            de la terminal (systemd --user / setsid)
#   ./run.sh --backend       Solo backend REST (Javalin, API_HOST:API_PORT)
#   ./run.sh --cliente       Solo cliente Swing contra RESTAURANTE_API_URL
#   ./run.sh --separado      Backend en segundo plano + cliente Swing
#   ./run.sh --foreground    Se queda en la terminal (modo interactivo)
#   ./run.sh --detach        Fuerza segundo plano (ya es el modo por defecto)
#   ./run.sh --help
#
# Compatible con iniciar_restaurante.sh / iniciar_backend.sh / iniciar_cliente.sh.
# =============================================================================
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

MODO="mono"
DETACH="SI"
for arg in "$@"; do
    case "$arg" in
        --backend)  MODO="backend" ;;
        --cliente)  MODO="cliente" ;;
        --separado) MODO="separado" ;;
        --detach)   DETACH="SI" ;;
        --foreground) DETACH="NO" ;;
        --help|-h)
            sed -n '3,14p' "$0" | sed 's/^# \{0,1\}//'
            exit 0 ;;
        *)
            echo "[ERROR] Opcion desconocida: $arg (use --help)" >&2
            exit 2 ;;
    esac
done

command -v java >/dev/null 2>&1 || {
    echo "[ERROR] No se encontro Java en el PATH. Instale Java 21 LTS o superior." >&2
    exit 1
}

# ---- Localizar JARs -----------------------------------------------------------
JAR_MONO=""
for candidato in "$DIR/Restaurante.jar" "$DIR/Restaurante_Ejecutable/Restaurante.jar" "$DIR/dist/Restaurante.jar"; do
    if [ -f "$candidato" ]; then JAR_MONO="$candidato"; break; fi
done
JAR_BACKEND=""
for candidato in "$DIR/Restaurante_Ejecutable/RestauranteBackend.jar" "$DIR/dist/RestauranteBackend.jar"; do
    if [ -f "$candidato" ]; then JAR_BACKEND="$candidato"; break; fi
done
JAR_CLIENTE=""
for candidato in "$DIR/Restaurante_Ejecutable/RestauranteCliente.jar" "$DIR/dist/RestauranteCliente.jar"; do
    if [ -f "$candidato" ]; then JAR_CLIENTE="$candidato"; break; fi
done

classpath_de() {
    local jar="$1" base cp
    base="$(dirname "$jar")"
    cp="$jar"
    [ -d "$base/lib" ] && cp="$cp:$base/lib/*"
    [ -d "$DIR/librerias" ] && cp="$cp:$DIR/librerias/*"
    echo "$cp"
}

# ---- Arranque -----------------------------------------------------------------
# Detach: systemd-run --user deja el proceso fuera de esta terminal; si no hay
# systemd de usuario, cae a setsid + nohup con log en logs/.
UNIDAD="${RUN_UNIDAD:-restaurante-app}"
arrancar_detach() {
    local nombre="$1" dir_trabajo="$2" comando="$3"
    mkdir -p "$DIR/logs"
    local log="$DIR/logs/${nombre}-$(date +%Y%m%d-%H%M%S).log"
    if command -v systemd-run >/dev/null 2>&1 && systemctl --user show-environment >/dev/null 2>&1; then
        if systemctl --user is-active --quiet "$UNIDAD"; then
            echo "[ERROR] La unidad $UNIDAD ya esta activa. Detengala primero:" >&2
            echo "        systemctl --user stop $UNIDAD" >&2
            return 1
        fi
        systemctl --user reset-failed "$UNIDAD" 2>/dev/null || true
        # shellcheck disable=SC2086
        systemd-run --user --collect --unit="$UNIDAD" \
            --working-directory="$dir_trabajo" \
            --setenv=DISPLAY="${DISPLAY:-:0.0}" \
            --setenv=XAUTHORITY="${XAUTHORITY:-$HOME/.Xauthority}" \
            --property=StandardOutput=append:"$log" \
            --property=StandardError=append:"$log" \
            $comando >/dev/null
        echo "Lanzado en segundo plano (systemd --user): unidad $UNIDAD"
    else
        # shellcheck disable=SC2086
        setsid nohup env DISPLAY="${DISPLAY:-:0.0}" XAUTHORITY="${XAUTHORITY:-$HOME/.Xauthority}" \
            $comando >>"$log" 2>&1 < /dev/null &
        echo "Lanzado en segundo plano (setsid): PID $!"
    fi
    echo "Log: $log"
}

lanzar() { # lanzar <nombre> <dir-trabajo> <comando...>
    local nombre="$1" dir_trabajo="$2"; shift 2
    echo "== $nombre =="
    if [ "$DETACH" = "SI" ]; then
        set -f # el classpath lleva 'lib/*': que lo expanda java, no la shell
        arrancar_detach "$nombre" "$dir_trabajo" "$*"
        set +f
    else
        ( cd "$dir_trabajo" && exec "$@" )
    fi
}

case "$MODO" in
    mono)
        [ -n "$JAR_MONO" ] || { echo "[ERROR] No hay Restaurante.jar (raiz, Restaurante_Ejecutable/ o dist/)." >&2; exit 1; }
        echo "Iniciando aplicacion Swing (monolitico) con $JAR_MONO"
        lanzar "mono" "$(dirname "$JAR_MONO")" java -cp "$(classpath_de "$JAR_MONO")" restaurante.Restaurante
        ;;
    backend)
        [ -n "$JAR_BACKEND" ] || { echo "[ERROR] No hay RestauranteBackend.jar (Restaurante_Ejecutable/ o dist/)." >&2; exit 1; }
        if [ -f "$DIR/Restaurante_Ejecutable/.env" ]; then
            set -a; . "$DIR/Restaurante_Ejecutable/.env"; set +a
        elif [ -f "$DIR/.env" ]; then
            set -a; . "$DIR/.env"; set +a
        fi
        export API_HOST="${API_HOST:-0.0.0.0}" API_PORT="${API_PORT:-8080}"
        echo "Iniciando backend REST en ${API_HOST}:${API_PORT}"
        lanzar "backend" "$(dirname "$JAR_BACKEND")" java -jar "$JAR_BACKEND"
        ;;
    cliente)
        [ -n "$JAR_CLIENTE" ] || { echo "[ERROR] No hay RestauranteCliente.jar (Restaurante_Ejecutable/ o dist/)." >&2; exit 1; }
        echo "Iniciando cliente Swing (API: ${RESTAURANTE_API_URL:-<la del .env/por defecto>})"
        lanzar "cliente" "$(dirname "$JAR_CLIENTE")" java -jar "$JAR_CLIENTE"
        ;;
    separado)
        [ -n "$JAR_BACKEND" ] && [ -n "$JAR_CLIENTE" ] || { echo "[ERROR] Faltan jars de backend o cliente." >&2; exit 1; }
        DETACH="SI" lanzar "backend" "$(dirname "$JAR_BACKEND")" java -jar "$JAR_BACKEND"
        for _ in $(seq 1 40); do
            curl -sf "${RESTAURANTE_API_URL:-http://127.0.0.1:${API_PORT:-8080}}/api/v1/salud" >/dev/null 2>&1 && break
            sleep 0.5
        done
        echo "Backend arriba; abriendo cliente..."
        lanzar "cliente" "$(dirname "$JAR_CLIENTE")" java -jar "$JAR_CLIENTE"
        ;;
esac
