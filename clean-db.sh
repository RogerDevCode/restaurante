#!/usr/bin/env bash
# ==============================================================================
# RESTAURANTE 2026 - CLEAN DB (LIMPIEZA DESDE 0 - LINUX / UNIX)
#
# Limpia pedidos, comandas, pagos, cierres, auditorias, movimientos de
# inventario e intentos de login, reinicia AUTO_INCREMENT a 1 y libera mesas.
# Conserva platos (incluido stock_actual), categorias, variantes, salas,
# mesoneros, clientes, usuarios, preferencias_tabla y configuracion.
#
# Uso:
#   ./clean-db.sh [--operativo|--total|--profundo] [--si|--forzar|-y] [--docker] [--no-prompt|--batch]
# ==============================================================================
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
FORZAR=0
FORZAR_DOCKER=0
NO_PROMPT=0
MODO=""

for arg in "$@"; do
    case "$arg" in
        --operativo) MODO="1" ;;
        --total) MODO="2" ;;
        --profundo) MODO="3" ;;
        --si|--forzar|-y|--yes) FORZAR=1 ;;
        --docker) FORZAR_DOCKER=1 ;;
        --no-prompt|--no-pause|--batch) NO_PROMPT=1 ;;
        -h|--help)
            cat <<'EOF'
Uso: ./clean-db.sh [--operativo|--total|--profundo] [--si|--forzar|-y] [--docker] [--no-prompt|--no-pause|--batch]

Modos:
  [1] --operativo       Borra pedidos, pagos, cierres y auditorias;
                        CONSERVA platos, salas, clientes, usuarios y config.
  [2] --total           BORRA TODO desde 0 (0 platos, 0 salas, 0 clientes,
                        0 ventas); deja UNICAMENTE el usuario admin/admin.
  [3] --profundo        DROP DATABASE + CREATE DATABASE + importa BD.sql limpio
                        (esquema completo desde 0, solo admin/admin; requiere root).

Opciones:
  --si, --forzar, -y    Omite las confirmaciones interactivas
  --docker              Fuerza la ejecucion via docker exec en CONTENEDOR
  --no-prompt, --no-pause, --batch  No solicita credenciales si fallan o faltan
  -h, --help            Muestra esta ayuda

Nota: --docker solo esta disponible en Linux; Windows usa el cliente MySQL local.

Variables de entorno opcionales:
  CONTENEDOR (por defecto: restaurante-db-1)
  DB_HOST / MYSQL_HOST, DB_PORT / MYSQL_PORT, DB_NAME / MYSQL_DATABASE,
  DB_USER / MYSQL_USER, DB_PASSWORD / MYSQL_PASSWORD / DB_PASS, DB_URL
EOF
            exit 0
            ;;
        *)
            echo "[ERROR] Opcion desconocida: $arg" >&2
            echo "Use --help para ver las opciones disponibles." >&2
            exit 2
            ;;
    esac
done

es_interactivo() {
    [ "$NO_PROMPT" -eq 0 ] && [ -t 0 ]
}

pedir_credenciales() {
    local nuevo_usuario="" nueva_clave=""
    echo ""
    echo "[CREDENCIALES] Ingrese las credenciales de MySQL para continuar (vacio en clave para cancelar)."
    read -r -p "  Usuario MySQL [${DB_USER}]: " nuevo_usuario || return 1
    if [ -n "$nuevo_usuario" ]; then
        DB_USER="$nuevo_usuario"
    fi
    read -r -s -p "  Clave MySQL (oculta): " nueva_clave || return 1
    echo ""
    if [ -z "$nueva_clave" ]; then
        echo "Operacion cancelada por el usuario."
        return 1
    fi
    DB_PASS="$nueva_clave"
    return 0
}

echo "========================================================================"
echo "          RESTAURANTE 2026  -  CLEAN DB  (MANTENIMIENTO DE BD)"
echo "========================================================================"
echo "  ANTES DE CONTINUAR:"
echo "    * Cierre Restaurante 2026 en todas las cajas."
echo "    * En los 3 modos se crea y valida un respaldo antes de modificar."
echo "------------------------------------------------------------------------"
echo ""
if [ -z "$MODO" ]; then
    if ! es_interactivo; then
        echo "[ERROR] En modo no interactivo debe indicar --operativo, --total o --profundo." >&2
        exit 2
    fi
    echo "  [1] LIMPIEZA OPERATIVA                      (Riesgo: BAJO)"
    echo "      Borra : pedidos, comandas, pagos, cierres y auditorias."
    echo "      Deja  : platos, precios, stock, salas, clientes, usuarios y config."
    echo "      Conf. : SI  |  Cuenta: normal (.env)"
    echo ""
    echo "  [2] REINICIO TOTAL DESDE 0                  (Riesgo: ALTO)"
    echo "      Borra : TODO (platos, categorias, variantes, salas, mesoneros,"
    echo "              clientes, preferencias, ventas y TODOS los usuarios)."
    echo "      Deja  : solo usuario  admin / admin  (esquema intacto)."
    echo "      Conf. : SI + BORRAR TODO  |  Cuenta: normal (.env)"
    echo ""
    echo "  [3] BORRADO PROFUNDO (DROP DATABASE)        (Riesgo: MAXIMO)"
    echo "      Borra : la base de datos completa (incluye tablas huerfanas)."
    echo "      Crea  : BD nueva desde BD.sql (0 platos/salas/ventas,"
    echo "              solo Consumidor Final, config base y admin / admin)."
    echo "      Conf. : SI + DESTRUIR BD  |  Cuenta: privilegiada (ej: root)"
    echo ""
    echo "  [0] Cancelar y salir"
    echo ""
    echo "------------------------------------------------------------------------"
    read -r -p "  Seleccione una opcion [1 / 2 / 3 / 0]: " OPC_MODO || exit 2
    case "$OPC_MODO" in
        1) MODO="1" ;;
        2) MODO="2" ;;
        3) MODO="3" ;;
        *) echo "Operacion cancelada por el usuario."; exit 2 ;;
    esac
    echo ""
fi

if [ "$MODO" = "3" ]; then
    SQL_NAME="BD.sql"
    MODO_LABEL="BORRADO PROFUNDO (DROP DATABASE + BD.sql limpio)"
    echo "  MODO [3]: BORRADO PROFUNDO (DROP DATABASE + REGENERACION)"
    echo "    - Respalda la BD actual antes de eliminarla."
    echo "    - Ejecuta DROP DATABASE + CREATE DATABASE (requiere root)."
    echo "    - Regenera esquema y datos minimos desde BD.sql (admin / admin)."
elif [ "$MODO" = "2" ]; then
    SQL_NAME="limpiar_total_desde_cero.sql"
    MODO_LABEL="REINICIO TOTAL DESDE 0 (solo admin/admin)"
    echo "  MODO [2]: REINICIO TOTAL DESDE 0"
    echo "    - Elimina pedidos, comandas, pagos, cierres y auditorias."
    echo "    - Elimina platos, categorias, variantes, salas, mesoneros y clientes."
    echo "    - Elimina todos los usuarios y deja solo: admin / admin."
    echo "    - Conserva esquema, schema_migrations, config y config base."
else
    SQL_NAME="limpiar_para_comenzar_hoy.sql"
    MODO_LABEL="LIMPIEZA OPERATIVA (conserva catalogo)"
    echo "  MODO [1]: LIMPIEZA OPERATIVA"
    echo "    - Elimina pedidos, detalle, comandas, pagos y cierres."
    echo "    - Elimina auditorias, intentos de login y mov. inventario."
    echo "    - Reinicia contadores AUTO_INCREMENT a 1 y libera las mesas."
    echo "    - Conserva platos (stock), salas, clientes, usuarios y config."
fi
echo ""
echo "========================================================================"
echo ""

# Resolver APP_DIR (raiz, carpeta padre si corre en mantenimiento_avanzado o subcarpeta Restaurante_Ejecutable)
APP_DIR="$DIR"
if [ ! -f "$APP_DIR/.env" ] && [ -f "$DIR/../.env" ]; then
    APP_DIR="$(cd "$DIR/.." && pwd)"
elif [ ! -f "$APP_DIR/.env" ] && [ -f "$DIR/Restaurante_Ejecutable/.env" ]; then
    APP_DIR="$DIR/Restaurante_Ejecutable"
fi
ENV_FILE="$APP_DIR/.env"

if [ -f "$DIR/$SQL_NAME" ]; then
    SQL_FILE="$DIR/$SQL_NAME"
elif [ -f "$APP_DIR/$SQL_NAME" ]; then
    SQL_FILE="$APP_DIR/$SQL_NAME"
elif [ -f "$APP_DIR/mantenimiento_avanzado/$SQL_NAME" ]; then
    SQL_FILE="$APP_DIR/mantenimiento_avanzado/$SQL_NAME"
else
    echo "[ERROR] No se encontro $SQL_NAME en $DIR ni en $APP_DIR" >&2
    exit 1
fi

# Preservar overrides explicitos pasados por el entorno del proceso
OVR_DB_URL="${DB_URL:-}"
OVR_HOST="${DB_HOST:-${MYSQL_HOST:-}}"
OVR_PORT="${DB_PORT:-${MYSQL_PORT:-}}"
OVR_NAME="${DB_NAME:-${MYSQL_DATABASE:-}}"
OVR_USER="${DB_USER:-${MYSQL_USER:-}}"
OVR_PASS_SET=0
OVR_PASS=""
if [ -n "${DB_PASSWORD+x}" ]; then
    OVR_PASS_SET=1; OVR_PASS="$DB_PASSWORD"
elif [ -n "${MYSQL_PASSWORD+x}" ]; then
    OVR_PASS_SET=1; OVR_PASS="$MYSQL_PASSWORD"
elif [ -n "${DB_PASS+x}" ]; then
    OVR_PASS_SET=1; OVR_PASS="$DB_PASS"
fi

# Valores desde .env (parser seguro sin eval ni xargs)
ENV_DB_URL=""
ENV_HOST=""
ENV_PORT=""
ENV_NAME=""
ENV_USER=""
ENV_PASS=""
if [ -f "$ENV_FILE" ]; then
    while IFS= read -r raw_line || [ -n "$raw_line" ]; do
        line="${raw_line%$'\r'}"
        line="${line#$'\xef\xbb\xbf'}"
        line="${line#"${line%%[![:space:]]*}"}"
        line="${line%"${line##*[![:space:]]}"}"
        [ -z "$line" ] && continue
        [[ "$line" == \#* ]] && continue
        [[ "$line" != *=* ]] && continue
        key="${line%%=*}"
        val="${line#*=}"
        key="${key#"${key%%[![:space:]]*}"}"
        key="${key%"${key##*[![:space:]]}"}"
        val="${val#"${val%%[![:space:]]*}"}"
        val="${val%"${val##*[![:space:]]}"}"
        if [ "${#val}" -ge 2 ]; then
            first="${val:0:1}"
            last="${val: -1}"
            if { [ "$first" = '"' ] && [ "$last" = '"' ]; } || { [ "$first" = "'" ] && [ "$last" = "'" ]; }; then
                val="${val:1:${#val}-2}"
            fi
        fi
        case "$key" in
            DB_URL) ENV_DB_URL="$val" ;;
            MYSQL_HOST) [ -z "$ENV_HOST" ] && ENV_HOST="$val" ;;
            DB_HOST) ENV_HOST="$val" ;;
            MYSQL_PORT) [ -z "$ENV_PORT" ] && ENV_PORT="$val" ;;
            DB_PORT) ENV_PORT="$val" ;;
            MYSQL_DATABASE) [ -z "$ENV_NAME" ] && ENV_NAME="$val" ;;
            DB_NAME) ENV_NAME="$val" ;;
            MYSQL_USER) [ -z "$ENV_USER" ] && ENV_USER="$val" ;;
            DB_USER) ENV_USER="$val" ;;
            MYSQL_PASSWORD) [ -z "$ENV_PASS" ] && ENV_PASS="$val" ;;
            DB_PASS) [ -z "$ENV_PASS" ] && ENV_PASS="$val" ;;
            DB_PASSWORD) ENV_PASS="$val" ;;
        esac
    done < "$ENV_FILE"
fi

# Resolver configuracion final (entorno > .env > defaults seguros sin clave)
DB_HOST="127.0.0.1"
DB_PORT="3306"
DB_NAME="restaurante"
DB_USER="restaurante_app"
DB_PASS=""

EFF_URL="${OVR_DB_URL:-$ENV_DB_URL}"
if [[ "$EFF_URL" =~ ^jdbc:mysql://([^:/?#]+)(:([0-9]+))?/([^/?#]+) ]]; then
    DB_HOST="${BASH_REMATCH[1]}"
    [ -n "${BASH_REMATCH[3]}" ] && DB_PORT="${BASH_REMATCH[3]}"
    DB_NAME="${BASH_REMATCH[4]}"
fi

[ -n "$ENV_HOST" ] && DB_HOST="$ENV_HOST"
[ -n "$ENV_PORT" ] && DB_PORT="$ENV_PORT"
[ -n "$ENV_NAME" ] && DB_NAME="$ENV_NAME"
[ -n "$ENV_USER" ] && DB_USER="$ENV_USER"
[ -n "$ENV_PASS" ] && DB_PASS="$ENV_PASS"

[ -n "$OVR_HOST" ] && DB_HOST="$OVR_HOST"
[ -n "$OVR_PORT" ] && DB_PORT="$OVR_PORT"
[ -n "$OVR_NAME" ] && DB_NAME="$OVR_NAME"
[ -n "$OVR_USER" ] && DB_USER="$OVR_USER"
[ "$OVR_PASS_SET" -eq 1 ] && DB_PASS="$OVR_PASS"

if [ -z "$DB_PASS" ] || [ "$DB_PASS" = "CAMBIAR_POR_CLAVE_LOCAL_APP" ]; then
    if es_interactivo; then
        echo "[AVISO] No hay clave MySQL valida en $ENV_FILE."
        pedir_credenciales || exit 2
    else
        echo "[ERROR] No hay DB_PASSWORD / MYSQL_PASSWORD valida configurada (ni en entorno ni en $ENV_FILE)." >&2
        exit 1
    fi
fi

CONTENEDOR="${CONTENEDOR:-restaurante-db-1}"
RESPALDOS_DIR="$APP_DIR/respaldos"

puerto_abierto() {
    local host="$1" port="$2"
    if command -v timeout >/dev/null 2>&1; then
        timeout 2 bash -c "exec 3<>/dev/tcp/${host}/${port}" >/dev/null 2>&1
    else
        bash -c "exec 3<>/dev/tcp/${host}/${port}" >/dev/null 2>&1
    fi
}

docker_corriendo() {
    command -v docker >/dev/null 2>&1 && docker ps --format '{{.Names}}' 2>/dev/null | grep -qx "$CONTENEDOR"
}

USE_DOCKER=0
if [ "$FORZAR_DOCKER" -eq 1 ]; then
    if ! docker_corriendo; then
        echo "[ERROR] El contenedor Docker '$CONTENEDOR' no esta en ejecucion." >&2
        exit 1
    fi
    USE_DOCKER=1
elif command -v mysql >/dev/null 2>&1 && command -v mysqldump >/dev/null 2>&1 && puerto_abierto "$DB_HOST" "$DB_PORT"; then
    USE_DOCKER=0
elif docker_corriendo; then
    USE_DOCKER=1
elif ! command -v mysql >/dev/null 2>&1 || ! command -v mysqldump >/dev/null 2>&1; then
    echo "[ERROR] No se encontraron mysql/mysqldump en el host ni el contenedor Docker '$CONTENEDOR'." >&2
    if [ -f "$APP_DIR/RestauranteLauncher.jar" ]; then
        echo "[TIP] Puede usar el lanzador Java: java -jar \"$APP_DIR/RestauranteLauncher.jar\" --limpiar-hoy --si" >&2
    fi
    exit 1
else
    echo "[ERROR] MySQL no responde en ${DB_HOST}:${DB_PORT} y el contenedor '$CONTENEDOR' no esta activo." >&2
    exit 1
fi

echo "[1/4] Configuracion detectada:"
if [ "$USE_DOCKER" -eq 1 ]; then
    echo "  - Modo             : Docker ($CONTENEDOR)"
else
    echo "  - Modo             : Cliente local (${DB_HOST}:${DB_PORT})"
fi
echo "  - Base de datos    : $DB_NAME"
echo "  - Usuario          : $DB_USER"
echo "  - Archivo SQL      : $SQL_FILE"
echo "  - Carpeta respaldos: $RESPALDOS_DIR"
echo ""

if [ "$FORZAR" -ne 1 ]; then
    read -r -p "Escriba SI en mayusculas para confirmar la limpieza: " CONFIRMA
    if [ "$CONFIRMA" != "SI" ]; then
        echo "Operacion cancelada por el usuario. No se modifico la base de datos."
        exit 2
    fi
    if [ "$MODO" = "3" ]; then
        echo ""
        echo "[PELIGRO] Se ejecutara DROP DATABASE y se regenerara todo desde BD.sql."
        read -r -p "Escriba DESTRUIR BD en mayusculas para confirmar: " CONFIRMA2
        if [ "$CONFIRMA2" != "DESTRUIR BD" ]; then
            echo "Operacion cancelada por el usuario. No se modifico la base de datos."
            exit 2
        fi
    elif [ "$MODO" = "2" ]; then
        echo ""
        echo "[ATENCION] Se borraran TODOS los platos, salas, clientes y usuarios."
        read -r -p "Escriba BORRAR TODO en mayusculas para confirmar: " CONFIRMA2
        if [ "$CONFIRMA2" != "BORRAR TODO" ]; then
            echo "Operacion cancelada por el usuario. No se modifico la base de datos."
            exit 2
        fi
    fi
    echo ""
fi

esc_cnf() {
    local s="$1"
    s="${s//\\/\\\\}"
    s="${s//\"/\\\"}"
    s="${s//$'\r'/}"
    s="${s//$'\n'/}"
    printf '%s' "$s"
}

TMP_DIR="$(mktemp -d)"
CNF_HOST="$TMP_DIR/client.cnf"
ERR_DUMP="$TMP_DIR/dump.err"
ERR_MYSQL="$TMP_DIR/mysql.err"
DOCKER_CNF="/tmp/.clean-db-$$-${RANDOM}.cnf"

cleanup() {
    if [ "$USE_DOCKER" -eq 1 ] && docker_corriendo; then
        docker exec "$CONTENEDOR" rm -f "$DOCKER_CNF" >/dev/null 2>&1 || true
    fi
    rm -rf "$TMP_DIR"
}
trap cleanup EXIT

escribir_cnf() {
    umask 077
    {
        printf '[client]\n'
        printf 'user="%s"\n' "$(esc_cnf "$DB_USER")"
        printf 'password="%s"\n' "$(esc_cnf "$DB_PASS")"
        if [ "$USE_DOCKER" -eq 0 ]; then
            printf 'host=%s\n' "$(esc_cnf "$DB_HOST")"
            printf 'port=%s\n' "$(esc_cnf "$DB_PORT")"
        fi
    } > "$CNF_HOST"
    chmod 600 "$CNF_HOST"
    if [ "$USE_DOCKER" -eq 1 ]; then
        docker exec -i "$CONTENEDOR" sh -c "umask 077 && cat > '$DOCKER_CNF' && chmod 600 '$DOCKER_CNF'" < "$CNF_HOST"
    fi
}

echo "[2/4] Generando y verificando respaldo preventivo..."
mkdir -p "$RESPALDOS_DIR"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
BACKUP_FILE="$RESPALDOS_DIR/respaldo_antes_de_limpiar_${TIMESTAMP}.sql"

MAX_INTENTOS=1
if es_interactivo; then
    MAX_INTENTOS=3
fi

DUMP_RC=0
INTENTO=1
while [ "$INTENTO" -le "$MAX_INTENTOS" ]; do
    escribir_cnf
    : > "$ERR_DUMP"
    DUMP_RC=0
    if [ "$USE_DOCKER" -eq 1 ]; then
        docker exec "$CONTENEDOR" mysqldump --defaults-extra-file="$DOCKER_CNF" \
            --no-tablespaces --single-transaction --quick --default-character-set=utf8mb4 \
            "$DB_NAME" > "$BACKUP_FILE" 2>"$ERR_DUMP" || DUMP_RC=$?
    else
        mysqldump --defaults-extra-file="$CNF_HOST" \
            --no-tablespaces --single-transaction --quick --default-character-set=utf8mb4 \
            --result-file="$BACKUP_FILE" "$DB_NAME" 2>"$ERR_DUMP" || DUMP_RC=$?
    fi
    if [ "$DUMP_RC" -eq 0 ]; then
        break
    fi
    if es_interactivo && [ "$INTENTO" -lt "$MAX_INTENTOS" ] && grep -qiE "1045|Access denied|using password|authentication" "$ERR_DUMP"; then
        echo "[AVISO] Acceso denegado para usuario '${DB_USER}' (intento ${INTENTO}/${MAX_INTENTOS})." >&2
        rm -f "$BACKUP_FILE"
        pedir_credenciales || exit 2
        INTENTO=$((INTENTO + 1))
        continue
    fi
    break
done

if [ "$DUMP_RC" -ne 0 ]; then
    echo "[ERROR] Fallo mysqldump (codigo $DUMP_RC). Se aborta la limpieza para proteger sus datos." >&2
    [ -s "$ERR_DUMP" ] && cat "$ERR_DUMP" >&2
    rm -f "$BACKUP_FILE"
    exit 1
fi

if [ ! -s "$BACKUP_FILE" ] || [ "$(wc -c < "$BACKUP_FILE")" -lt 200 ] || ! grep -m1 -qE "CREATE TABLE|MySQL dump|MariaDB dump" "$BACKUP_FILE"; then
    echo "[ERROR] El respaldo generado esta vacio o no parece un volcado SQL valido. Se aborta la limpieza." >&2
    rm -f "$BACKUP_FILE"
    exit 1
fi
BACKUP_KB="$(du -k "$BACKUP_FILE" | cut -f1)"
echo "  - Respaldo verificado (${BACKUP_KB} KB): $BACKUP_FILE"

if [ "$MODO" = "3" ]; then
    if ! [[ "$DB_NAME" =~ ^[A-Za-z0-9_$-]+$ ]]; then
        echo "[ERROR] Nombre de base de datos invalido para DROP DATABASE: '$DB_NAME'" >&2
        exit 1
    fi
    if [ "$(wc -c < "$SQL_FILE")" -lt 1000 ] || ! grep -m1 -q "CREATE TABLE" "$SQL_FILE"; then
        echo "[ERROR] $SQL_FILE no parece un esquema SQL valido. Se aborta antes de tocar la BD." >&2
        exit 1
    fi
fi

echo "[3/4] Ejecutando limpieza..."
MYSQL_RC=0
if [ "$MODO" = "3" ]; then
    DROP_SQL="DROP DATABASE IF EXISTS \`${DB_NAME}\`; CREATE DATABASE \`${DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
    INTENTO=1
    while [ "$INTENTO" -le "$MAX_INTENTOS" ]; do
        : > "$ERR_MYSQL"
        MYSQL_RC=0
        if [ "$USE_DOCKER" -eq 1 ]; then
            printf '%s\n' "$DROP_SQL" | docker exec -i "$CONTENEDOR" mysql --defaults-extra-file="$DOCKER_CNF" \
                --default-character-set=utf8mb4 --batch 2>"$ERR_MYSQL" || MYSQL_RC=$?
        else
            printf '%s\n' "$DROP_SQL" | mysql --defaults-extra-file="$CNF_HOST" \
                --default-character-set=utf8mb4 --batch 2>"$ERR_MYSQL" || MYSQL_RC=$?
        fi
        if [ "$MYSQL_RC" -eq 0 ]; then
            break
        fi
        if es_interactivo && [ "$INTENTO" -lt "$MAX_INTENTOS" ] && grep -qiE "1045|1044|1142|Access denied|command denied|using password|authentication" "$ERR_MYSQL"; then
            echo "[AVISO] El usuario '${DB_USER}' no tiene privilegios DROP/CREATE DATABASE (intento ${INTENTO}/${MAX_INTENTOS}). Ingrese una cuenta privilegiada (ej: root)." >&2
            pedir_credenciales || exit 2
            escribir_cnf
            INTENTO=$((INTENTO + 1))
            continue
        fi
        break
    done
    if [ "$MYSQL_RC" -ne 0 ]; then
        echo "[ERROR] Fallo DROP/CREATE DATABASE (codigo $MYSQL_RC). Respaldo disponible en: $BACKUP_FILE" >&2
        [ -s "$ERR_MYSQL" ] && cat "$ERR_MYSQL" >&2
        exit 1
    fi
    echo "  - Base de datos '${DB_NAME}' eliminada y recreada."
fi

: > "$ERR_MYSQL"
MYSQL_RC=0
if [ "$USE_DOCKER" -eq 1 ]; then
    docker exec -i "$CONTENEDOR" mysql --defaults-extra-file="$DOCKER_CNF" \
        --default-character-set=utf8mb4 --batch "$DB_NAME" < "$SQL_FILE" 2>"$ERR_MYSQL" || MYSQL_RC=$?
else
    mysql --defaults-extra-file="$CNF_HOST" \
        --default-character-set=utf8mb4 --batch "$DB_NAME" < "$SQL_FILE" 2>"$ERR_MYSQL" || MYSQL_RC=$?
fi

if [ "$MYSQL_RC" -ne 0 ]; then
    echo "[ERROR] Fallo la ejecucion SQL (codigo $MYSQL_RC). Respaldo disponible en: $BACKUP_FILE" >&2
    [ -s "$ERR_MYSQL" ] && cat "$ERR_MYSQL" >&2
    exit 1
fi
echo "  - Script SQL ($SQL_NAME) ejecutado correctamente."

RESUMEN_SQL="SELECT CONCAT(t, ': ', c) FROM (SELECT 'pedidos' t, COUNT(*) c FROM pedidos UNION ALL SELECT 'detalle_pedidos', COUNT(*) FROM detalle_pedidos UNION ALL SELECT 'cierres_caja', COUNT(*) FROM cierres_caja UNION ALL SELECT 'platos', COUNT(*) FROM platos UNION ALL SELECT 'categorias', COUNT(*) FROM categorias UNION ALL SELECT 'salas', COUNT(*) FROM salas UNION ALL SELECT 'clientes', COUNT(*) FROM clientes UNION ALL SELECT 'usuarios', COUNT(*) FROM usuarios) s;"
echo "  - Resumen post-limpieza:"
if [ "$USE_DOCKER" -eq 1 ]; then
    docker exec "$CONTENEDOR" mysql --defaults-extra-file="$DOCKER_CNF" \
        --default-character-set=utf8mb4 -N -B "$DB_NAME" -e "$RESUMEN_SQL" 2>/dev/null | sed 's/^/      /' || true
else
    mysql --defaults-extra-file="$CNF_HOST" \
        --default-character-set=utf8mb4 -N -B "$DB_NAME" -e "$RESUMEN_SQL" 2>/dev/null | sed 's/^/      /' || true
fi

echo "[4/4] Validando migraciones de esquema con Restaurante.jar..."
APP_JAR=""
APP_LIB="$APP_DIR/lib"
if [ -f "$APP_DIR/Restaurante.jar" ]; then
    APP_JAR="$APP_DIR/Restaurante.jar"
elif [ -f "$DIR/dist/Restaurante.jar" ]; then
    APP_JAR="$DIR/dist/Restaurante.jar"
    [ -d "$DIR/dist/lib" ] && APP_LIB="$DIR/dist/lib"
fi

if [ -z "$APP_JAR" ]; then
    echo "  - [AVISO] No se encontro Restaurante.jar; se omitio --migrate-db."
elif ! command -v java >/dev/null 2>&1; then
    echo "[ERROR] No se encontro java para validar migraciones posteriores a la limpieza." >&2
    exit 1
else
    (
        cd "$APP_DIR"
        export DB_HOST DB_PORT DB_NAME DB_USER
        export DB_PASSWORD="$DB_PASS"
        export MYSQL_HOST="$DB_HOST" MYSQL_PORT="$DB_PORT" MYSQL_DATABASE="$DB_NAME" MYSQL_USER="$DB_USER" MYSQL_PASSWORD="$DB_PASS"
        java -cp "$APP_JAR:$APP_LIB/*" restaurante.Restaurante --migrate-db
    )
fi

echo ""
echo "================================================================================"
echo "  [OK] CLEAN DB COMPLETADO CON EXITO"
echo "  Modo ejecutado: $MODO_LABEL"
if [ "$MODO" = "3" ]; then
    echo "    - Base de datos eliminada y regenerada desde BD.sql."
    echo "    - Platos, salas y ventas en 0 (solo Consumidor Final y config base)."
    echo "    - Unico usuario activo: admin / admin."
elif [ "$MODO" = "2" ]; then
    echo "    - Platos, salas, clientes y ventas en 0."
    echo "    - Proximo pedido: #1."
    echo "    - Unico usuario activo: admin / admin."
else
    echo "    - Pedidos, comandas, pagos y cierres eliminados."
    echo "    - Proximo pedido: #1."
    echo "    - Mesas libres: 100%."
    echo "    - Catalogo, usuarios y configuracion conservados."
fi
echo "================================================================================"
