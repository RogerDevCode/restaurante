#!/usr/bin/env bash
# ==============================================================================
# Script para Generar el Archivo ZIP de Producción/Demo - Restaurante 2026
# ==============================================================================
set -euo pipefail

DIR_ACTUAL="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR_ACTUAL"

resolver_version_app() {
    local v=""
    if [ -f "$DIR_ACTUAL/pom.xml" ]; then
        v="$(awk '/<artifactId>restaurante-parent<\/artifactId>/{f=1;next} f && /<version>/{gsub(/.*<version>|<\/version>.*/,""); gsub(/[[:space:]]/,""); print; exit}' "$DIR_ACTUAL/pom.xml")"
    fi
    echo "${v:-2.1.0}"
}

resolver_esquema_bd() {
    local s=""
    if [ -f "$DIR_ACTUAL/restaurante-shared/src/main/java/com/restaurante/shared/config/VersionSistema.java" ]; then
        s="$(grep -Eo 'VERSION_ESQUEMA_BD[[:space:]]*=[[:space:]]*[0-9]+' "$DIR_ACTUAL/restaurante-shared/src/main/java/com/restaurante/shared/config/VersionSistema.java" | grep -Eo '[0-9]+' | head -n1)"
    fi
    echo "${s:-27}"
}

resolver_launcher_jar() {
    if [ -f "$DIR_ACTUAL/dist/RestauranteLauncher.jar" ]; then
        echo "$DIR_ACTUAL/dist/RestauranteLauncher.jar"
        return 0
    fi
    local cand
    cand="$(find "$DIR_ACTUAL/restaurante-launcher/target" -maxdepth 1 -type f -name 'restaurante-launcher-*.jar' ! -name 'original-*' 2>/dev/null | sort | tail -n1)"
    echo "$cand"
}

APP_VERSION="$(resolver_version_app)"
DB_SCHEMA="$(resolver_esquema_bd)"
BUILD_DATE="${BUILD_DATE:-$(date -u +%Y-%m-%d)}"
BUILD_DATE_COMPACT="${BUILD_DATE//-/}"
GIT_COMMIT="$(git -C "$DIR_ACTUAL" rev-parse --short HEAD 2>/dev/null || echo local)"
BUILD_MODE="${BUILD_MODE:-PRODUCCION}"
INCLUIR_CACHE_OFFLINE="${INCLUIR_CACHE_OFFLINE:-SI}"
LIGERO="NO"

for arg in "$@"; do
    case "$arg" in
        --ligero)
            LIGERO="SI"
            INCLUIR_CACHE_OFFLINE="NO"
            ;;
        --demo)
            BUILD_MODE="DEMO"
            ;;
        --produccion)
            BUILD_MODE="PRODUCCION"
            ;;
    esac
done

MODE_TAG="PROD"
[ "$BUILD_MODE" = "DEMO" ] && MODE_TAG="DEMO"

if [ -z "${ARCHIVO_ZIP:-}" ]; then
    if [ "$LIGERO" = "SI" ]; then
        ARCHIVO_ZIP="${ARCHIVO_ZIP_LIGERO:-../Restaurante_2026_${MODE_TAG}_Ligero_v${APP_VERSION}_BD-V${DB_SCHEMA}_${BUILD_DATE_COMPACT}.zip}"
    else
        ARCHIVO_ZIP="../Restaurante_2026_${MODE_TAG}_v${APP_VERSION}_BD-V${DB_SCHEMA}_${BUILD_DATE_COMPACT}.zip"
    fi
fi

case "$ARCHIVO_ZIP" in
    /*) ;;
    *) ARCHIVO_ZIP="$DIR_ACTUAL/$ARCHIVO_ZIP" ;;
esac

echo "============================================================"
echo "  EMPAQUETANDO RESTAURANTE 2026 (${BUILD_MODE} v${APP_VERSION} / BD V${DB_SCHEMA})"
echo "============================================================"
echo ""

# Guarda de árbol limpio: el paquete de producción debe nacer de un commit.
if [ "${EMPAQUETAR_CON_ARBOL_SUCIO:-NO}" != "SI" ]; then
    if command -v git >/dev/null 2>&1 && git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
        CAMBIOS="$(git status --porcelain --untracked-files=no)"
        if [ -n "$CAMBIOS" ]; then
            echo "[ERROR] El árbol tiene cambios sin commitear; el paquete de producción debe nacer de un commit." >&2
            echo "$CAMBIOS" >&2
            echo "Commitee los cambios o exporte EMPAQUETAR_CON_ARBOL_SUCIO=SI (no recomendado)." >&2
            exit 1
        fi
    fi
fi

# 1. Cargar Java 21 si se usa SDKMAN
if [ -d "$HOME/.sdkman" ]; then
    export SDKMAN_DIR="$HOME/.sdkman"
    if [[ -s "$HOME/.sdkman/bin/sdkman-init.sh" ]]; then
        set +u
        source "$HOME/.sdkman/bin/sdkman-init.sh"
        set -u
    fi
fi

# 2. Reconstruir el JAR distribuible limpio
if [ "${SKIP_COMPILE:-NO}" = "SI" ]; then
    echo "[1/3] Usando JARs compilados previamente en dist/..."
else
    echo "[1/3] Compilando y empaquetando JARs con Java 21..."
    if command -v ant >/dev/null 2>&1; then
        ant clean jar
    else
        echo "[AVISO] Apache Ant no encontrado en el PATH; usando dist/ existente."
    fi
    if [ ! -f "$DIR_ACTUAL/dist/RestauranteLauncher.jar" ]; then
        ./mvnw -q -pl restaurante-launcher -am -DskipTests package
    fi
fi

DIST_LAUNCHER_JAR="$(resolver_launcher_jar)"
if [ -z "$DIST_LAUNCHER_JAR" ] || [ ! -f "$DIST_LAUNCHER_JAR" ]; then
    echo "[ERROR] Falta RestauranteLauncher.jar en dist/ o restaurante-launcher/target/." >&2
    exit 1
fi

if unzip -l "dist/RestauranteCliente.jar" | grep -q 'com/mysql/'; then
    echo "[ERROR] dist/RestauranteCliente.jar contiene clases com/mysql/. Empaquetado abortado." >&2
    exit 1
fi

# 3. Crear staging desde una lista blanca. Nunca se comprime el árbol del repositorio.
echo "[2/3] Preparando staging desde archivos permitidos..."
STAGING="$(mktemp -d)"
mkdir -p "$(dirname "$ARCHIVO_ZIP")"
TEMP_ZIP="$(mktemp "${ARCHIVO_ZIP}.tmp.XXXXXX")"
rm -f "$TEMP_ZIP"
cleanup() { rm -rf "$STAGING"; rm -f "$TEMP_ZIP"; }
trap cleanup EXIT
mkdir -p "$STAGING/Restaurante_Ejecutable/lib" "$STAGING/Restaurante_Ejecutable/mantenimiento_avanzado"

cp -f "dist/Restaurante.jar" "$STAGING/Restaurante_Ejecutable/Restaurante.jar"
cp -f "dist/RestauranteBackend.jar" "$STAGING/Restaurante_Ejecutable/RestauranteBackend.jar"
cp -f "dist/RestauranteCliente.jar" "$STAGING/Restaurante_Ejecutable/RestauranteCliente.jar"
cp -f "$DIST_LAUNCHER_JAR" "$STAGING/Restaurante_Ejecutable/RestauranteLauncher.jar"

BIBLIOTECAS=(
    "AbsoluteLayout.jar"
    "itextpdf-5.5.13.4.jar"
    "mysql-connector-j-8.0.31.jar"
    "pdfbox-2.0.31.jar"
    "fontbox-2.0.31.jar"
    "commons-logging-1.2.jar"
    "jackson-core-2.23.0.jar"
    "jackson-databind-2.23.0.jar"
    "jackson-annotations-2.23.jar"
)
for library in "${BIBLIOTECAS[@]}"; do
    if [ -f "librerias/$library" ]; then
        cp -f "librerias/$library" "$STAGING/Restaurante_Ejecutable/lib/$library"
    elif [ -f "Restaurante_Ejecutable/lib/$library" ]; then
        cp -f "Restaurante_Ejecutable/lib/$library" "$STAGING/Restaurante_Ejecutable/lib/$library"
    else
        echo "[ERROR] Falta libreria requerida en librerias/: $library" >&2
        exit 1
    fi
done

FILES_RAIZ=(
    "BD.sql" "BD-con-platos.sql" "actualizar_bd.sql"
    "iniciar_restaurante.bat" "iniciar_restaurante.sh"
    "iniciar_backend.bat" "iniciar_backend.sh"
    "iniciar_cliente.bat" "iniciar_cliente.sh"
    "configurar_mysql.ps1"
    "instalacion_completa_un_clic.bat" "instalacion_completa_un_clic_vzla.bat" "instalador_inteligente_1clic.ps1"
    "actualizar_sistema.bat" "actualizar_sistema.ps1"
    "revertir_actualizacion.bat" "revertir_actualizacion.ps1"
    "verificar_version_bd.bat"
    "iniciar_restaurante_silencioso.vbs" "icono_restaurante.ico" "icono_restaurante.png"
    "capip_publica.der" "licencia_demo.lic"
    "listar_impresoras.bat"
    "LEEME_INSTRUCCIONES.txt" "LEEME_ACTUALIZACION.txt" "RESUMEN_CAMBIOS_Y_USO.txt"
)
FILES_MANTENIMIENTO=(
    "limpiar_para_comenzar_hoy.sql" "limpiar_total_desde_cero.sql" "clean-db.bat" "clean-db.sh"
    "demo_7dias_windows.bat" "demo_7dias_windows.ps1"
    "eliminar_ventas_y_tickets.sql" "eliminar_ventas_y_tickets.bat" "eliminar_ventas_y_tickets.sh"
    "limpiar_sql_ventas.py"
    "actualizar_bd.bat"
    "configurar_tunel_remoto.bat"
)

for file in "${FILES_RAIZ[@]}"; do
    if [ -f "$DIR_ACTUAL/$file" ]; then
        cp -f "$DIR_ACTUAL/$file" "$STAGING/Restaurante_Ejecutable/$file"
    elif [ -f "Restaurante_Ejecutable/$file" ]; then
        cp -f "Restaurante_Ejecutable/$file" "$STAGING/Restaurante_Ejecutable/$file"
    fi
done
for file in "${FILES_MANTENIMIENTO[@]}"; do
    if [ -f "$DIR_ACTUAL/$file" ]; then
        cp -f "$DIR_ACTUAL/$file" "$STAGING/Restaurante_Ejecutable/mantenimiento_avanzado/$file"
    elif [ -f "Restaurante_Ejecutable/mantenimiento_avanzado/$file" ]; then
        cp -f "Restaurante_Ejecutable/mantenimiento_avanzado/$file" "$STAGING/Restaurante_Ejecutable/mantenimiento_avanzado/$file"
    elif [ -f "Restaurante_Ejecutable/$file" ]; then
        cp -f "Restaurante_Ejecutable/$file" "$STAGING/Restaurante_Ejecutable/mantenimiento_avanzado/$file"
    fi
done

if [ -f ".env.example" ]; then
    cp -f ".env.example" "$STAGING/Restaurante_Ejecutable/.env.example"
elif [ -f "Restaurante_Ejecutable/.env.example" ]; then
    cp -f "Restaurante_Ejecutable/.env.example" "$STAGING/Restaurante_Ejecutable/.env.example"
else
    echo "[ERROR] Falta .env.example en el paquete." >&2
    exit 1
fi

cat > "$STAGING/Restaurante_Ejecutable/VERSION.txt" <<EOF
APP_VERSION=${APP_VERSION}
BUILD_DATE=${BUILD_DATE}
GIT_COMMIT=${GIT_COMMIT}
DB_SCHEMA=${DB_SCHEMA}
BUILD_MODE=${BUILD_MODE}
EOF

chmod +x "$STAGING/Restaurante_Ejecutable/"*.sh 2>/dev/null || true
chmod +x "$STAGING/Restaurante_Ejecutable/mantenimiento_avanzado/"*.sh 2>/dev/null || true
for ext in bat cmd ps1 vbs; do
    find "$STAGING/Restaurante_Ejecutable" -maxdepth 2 -not -path '*/runtime/*' -name "*.$ext" -type f -exec sed -i 's/\r$//; s/$/\r/' {} +
done

# Manifiesto SHA-256 sin licencia.lic ni runtime/cache/*
MANIFIESTO="$STAGING/Restaurante_Ejecutable/ARTEFACTOS.sha256"
{
    echo "# Inventario SHA-256 de Restaurante_Ejecutable (compatible con sha256sum -c)"
    echo "# Generado por empaquetar_produccion.sh"
    echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/Restaurante.jar" | cut -d' ' -f1)  Restaurante.jar"
    echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/RestauranteBackend.jar" | cut -d' ' -f1)  RestauranteBackend.jar"
    echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/RestauranteCliente.jar" | cut -d' ' -f1)  RestauranteCliente.jar"
    echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/RestauranteLauncher.jar" | cut -d' ' -f1)  RestauranteLauncher.jar"
    for library in "${BIBLIOTECAS[@]}"; do
        echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/lib/$library" | cut -d' ' -f1)  lib/$library"
    done
    for file in "${FILES_RAIZ[@]}"; do
        [ ! -f "$STAGING/Restaurante_Ejecutable/$file" ] || echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/$file" | cut -d' ' -f1)  $file"
    done
    for file in "${FILES_MANTENIMIENTO[@]}"; do
        [ ! -f "$STAGING/Restaurante_Ejecutable/mantenimiento_avanzado/$file" ] || echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/mantenimiento_avanzado/$file" | cut -d' ' -f1)  mantenimiento_avanzado/$file"
    done
    echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/.env.example" | cut -d' ' -f1)  .env.example"
    echo "$(sha256sum "$STAGING/Restaurante_Ejecutable/VERSION.txt" | cut -d' ' -f1)  VERSION.txt"
} > "$MANIFIESTO"

for required in BD.sql actualizar_bd.sql Restaurante.jar RestauranteBackend.jar RestauranteCliente.jar RestauranteLauncher.jar iniciar_backend.sh iniciar_backend.bat iniciar_cliente.sh iniciar_cliente.bat actualizar_sistema.bat actualizar_sistema.ps1 revertir_actualizacion.bat revertir_actualizacion.ps1 verificar_version_bd.bat LEEME_ACTUALIZACION.txt VERSION.txt ARTEFACTOS.sha256 .env.example capip_publica.der licencia_demo.lic mantenimiento_avanzado/clean-db.bat; do
    [ -f "$STAGING/Restaurante_Ejecutable/$required" ] || {
        echo "[ERROR] Falta archivo requerido en el paquete: $required" >&2
        exit 1
    }
done

if [ "$INCLUIR_CACHE_OFFLINE" = "SI" ] && [ -d "Restaurante_Ejecutable/runtime/cache" ] && [ -n "$(ls -A "Restaurante_Ejecutable/runtime/cache" 2>/dev/null)" ]; then
    mkdir -p "$STAGING/Restaurante_Ejecutable/runtime/cache"
    cp -rf "Restaurante_Ejecutable/runtime/cache/." "$STAGING/Restaurante_Ejecutable/runtime/cache/"
    echo "  -> Caché offline runtime/cache/ incluido en staging."
else
    mkdir -p "$STAGING/Restaurante_Ejecutable/runtime/cache"
    echo "  -> Modo ligero: runtime/cache/ vacío (instaladores Java/MySQL se copian aparte)."
fi

echo "[3/3] Comprimiendo staging limpio..."
(cd "$STAGING" && zip -qr "$TEMP_ZIP" "Restaurante_Ejecutable")
if unzip -Z1 "$TEMP_ZIP" | rg -n '(^|/)\.env($|\.)|(^|/)licencia\.lic$|runtime/mysql-data/|privada|\.(key|pem|p12|jks)$|\.sql\.gz$|\.log$' | rg -v '/\.env\.example$'; then
    echo "[ERROR] El ZIP contiene un archivo prohibido o licencia.lic; se cancela la publicación." >&2
    exit 1
fi
mv -f "$TEMP_ZIP" "$ARCHIVO_ZIP"

sha256sum "$ARCHIVO_ZIP" > "$ARCHIVO_ZIP.sha256"

echo ""
echo "============================================================"
echo "  [OK] ARCHIVO ZIP GENERADO EXITOSAMENTE"
echo "============================================================"
ls -lh "$ARCHIVO_ZIP"
echo "Version  : v${APP_VERSION} (${BUILD_MODE} · ${GIT_COMMIT} · BD V${DB_SCHEMA})"
echo "SHA-256  : $(sha256sum "$ARCHIVO_ZIP" | cut -d' ' -f1)"
echo "Ubicacion: $(realpath "$ARCHIVO_ZIP")"
echo "============================================================"
