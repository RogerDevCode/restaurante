#!/usr/bin/env bash
# ==============================================================================
# Script para Generar el Archivo ZIP de Producción - Sistema de Restaurante 2026
# ==============================================================================
set -euo pipefail

DIR_ACTUAL="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR_ACTUAL"

ARCHIVO_ZIP="${ARCHIVO_ZIP:-../Restaurante_2026_Produccion.zip}"
INCLUIR_CACHE_OFFLINE="${INCLUIR_CACHE_OFFLINE:-SI}"
for arg in "$@"; do
    case "$arg" in
        --ligero)
            INCLUIR_CACHE_OFFLINE="NO"
            ARCHIVO_ZIP="${ARCHIVO_ZIP_LIGERO:-../Restaurante_2026_Produccion_Ligero.zip}"
            ;;
    esac
done
case "$ARCHIVO_ZIP" in
    /*) ;;
    *) ARCHIVO_ZIP="$DIR_ACTUAL/$ARCHIVO_ZIP" ;;
esac

echo "============================================================"
echo "  EMPAQUETANDO SISTEMA DE RESTAURANTE 2026 PARA PRODUCCIÓN  "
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
echo "[1/3] Compilando y empaquetando dist/Restaurante.jar con Java 21..."
if command -v ant >/dev/null 2>&1; then
    ant clean jar
else
    echo "[AVISO] Apache Ant no encontrado en el PATH; usando dist/ existente."
fi

# 3. Crear staging desde una lista blanca. Nunca se comprime el árbol del repositorio.
echo "[2/3] Preparando staging desde archivos permitidos..."
if [ ! -d "Restaurante_Ejecutable" ]; then
    echo "[ERROR] Falta Restaurante_Ejecutable para tomar los recursos de runtime." >&2
    exit 1
fi
STAGING="$(mktemp -d)"
mkdir -p "$(dirname "$ARCHIVO_ZIP")"
TEMP_ZIP="$(mktemp "${ARCHIVO_ZIP}.tmp.XXXXXX")"
rm -f "$TEMP_ZIP"
cleanup() { rm -rf "$STAGING"; rm -f "$TEMP_ZIP"; }
trap cleanup EXIT
mkdir -p "$STAGING/Restaurante_Ejecutable/lib"

cp -f "dist/Restaurante.jar" "$STAGING/Restaurante_Ejecutable/Restaurante.jar"
cp -f "dist/RestauranteBackend.jar" "$STAGING/Restaurante_Ejecutable/RestauranteBackend.jar"
cp -f "dist/RestauranteCliente.jar" "$STAGING/Restaurante_Ejecutable/RestauranteCliente.jar"
for library in AbsoluteLayout.jar itextpdf-5.5.13.4.jar mysql-connector-j-8.0.31.jar pdfbox-2.0.31.jar fontbox-2.0.31.jar commons-logging-1.2.jar; do
    if [ -f "librerias/$library" ]; then
        cp -f "librerias/$library" "$STAGING/Restaurante_Ejecutable/lib/"
    elif [ -f "Restaurante_Ejecutable/lib/$library" ]; then
        cp -f "Restaurante_Ejecutable/lib/$library" "$STAGING/Restaurante_Ejecutable/lib/"
    fi
done
FILES=(
    "BD.sql" "BD-con-platos.sql" "actualizar_bd.sql"
    "limpiar_para_comenzar_hoy.sql" "limpiar_total_desde_cero.sql" "clean-db.bat" "clean-db.sh"
    "demo_7dias_windows.bat" "demo_7dias_windows.ps1"
    "eliminar_ventas_y_tickets.sql" "eliminar_ventas_y_tickets.bat" "eliminar_ventas_y_tickets.sh"
    "limpiar_sql_ventas.py"
    "iniciar_restaurante.bat" "iniciar_restaurante.sh" "actualizar_bd.bat"
    "iniciar_backend.bat" "iniciar_backend.sh"
    "iniciar_cliente.bat" "iniciar_cliente.sh"
    "configurar_mysql.ps1" "configurar_tunel_remoto.bat"
    "instalacion_completa_un_clic.bat" "instalacion_completa_un_clic_vzla.bat" "instalador_inteligente_1clic.ps1"
    "iniciar_restaurante_silencioso.vbs" "icono_restaurante.ico" "icono_restaurante.png"
    "capip_publica.der" "licencia_demo.lic"
    "listar_impresoras.bat" "verificar_version_bd.bat" "LEEME_INSTRUCCIONES.txt"
    "RESUMEN_CAMBIOS_Y_USO.txt"
)
for file in "${FILES[@]}"; do
    if [ -f "$DIR_ACTUAL/$file" ]; then
        cp -f "$DIR_ACTUAL/$file" "$STAGING/Restaurante_Ejecutable/$file"
    elif [ -f "Restaurante_Ejecutable/$file" ]; then
        cp -f "Restaurante_Ejecutable/$file" "$STAGING/Restaurante_Ejecutable/$file"
    fi
done
chmod +x "$STAGING/Restaurante_Ejecutable/"*.sh 2>/dev/null || true
for ext in bat cmd ps1 vbs; do
    find "$STAGING/Restaurante_Ejecutable" -maxdepth 1 -name "*.$ext" -type f -exec sed -i 's/\r$//; s/$/\r/' {} +
done
if [ -f ".env.example" ]; then
    cp -f ".env.example" "$STAGING/Restaurante_Ejecutable/.env.example"
elif [ -f "Restaurante_Ejecutable/.env.example" ]; then
    cp -f "Restaurante_Ejecutable/.env.example" "$STAGING/Restaurante_Ejecutable/.env.example"
else
    echo "[ERROR] Falta .env.example en el paquete." >&2
    exit 1
fi
if [ -f "$STAGING/Restaurante_Ejecutable/licencia_demo.lic" ]; then
    cp -f "$STAGING/Restaurante_Ejecutable/licencia_demo.lic" "$STAGING/Restaurante_Ejecutable/licencia.lic"
fi
for required in BD.sql actualizar_bd.sql Restaurante.jar RestauranteBackend.jar RestauranteCliente.jar iniciar_backend.sh iniciar_backend.bat iniciar_cliente.sh iniciar_cliente.bat .env.example capip_publica.der licencia_demo.lic licencia.lic; do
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
if unzip -Z1 "$TEMP_ZIP" | rg -n '(^|/)\.env($|\.)|runtime/mysql-data/|privada|\.(key|pem|p12|jks)$|\.sql\.gz$|\.log$' | rg -v '/\.env\.example$'; then
    echo "[ERROR] El ZIP contiene un archivo prohibido; se cancela la publicación." >&2
    exit 1
fi
mv -f "$TEMP_ZIP" "$ARCHIVO_ZIP"

sha256sum "$ARCHIVO_ZIP" > "$ARCHIVO_ZIP.sha256"

echo ""
echo "============================================================"
echo "  ✅ ARCHIVO ZIP GENERADO EXITOSAMENTE"
echo "============================================================"
ls -lh "$ARCHIVO_ZIP"
echo "SHA-256: $(sha256sum "$ARCHIVO_ZIP" | cut -d' ' -f1)"
echo "Ubicación: $(realpath "$ARCHIVO_ZIP")"
echo "============================================================"
