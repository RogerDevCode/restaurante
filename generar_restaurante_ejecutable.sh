#!/usr/bin/env bash
set -e

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

echo "================================================================================"
echo "  REGENERADOR Y EMPAQUETADOR DE RESTAURANTE_EJECUTABLE (LINUX / UNIX)          "
echo "================================================================================"

OUTPUT_DIR="$DIR/Restaurante_Ejecutable"
ZIP_FILE="$DIR/Restaurante_Ejecutable.zip"
DIST_JAR="$DIR/dist/Restaurante.jar"
DIST_BACKEND_JAR="$DIR/dist/RestauranteBackend.jar"
DIST_CLIENTE_JAR="$DIR/dist/RestauranteCliente.jar"
DIST_LAUNCHER_JAR="$DIR/restaurante-launcher/target/restaurante-launcher-2.0.0-SNAPSHOT.jar"
LIB_DIR="$DIR/librerias"
MANIFIESTO="ARTEFACTOS.sha256"
ZIP_STAGING=""
TEMP_ZIP=""
TEMP_ZIP_VERIF=""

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

cleanup_temporaries() {
    [ -z "$ZIP_STAGING" ] || rm -rf "$ZIP_STAGING"
    [ -z "$TEMP_ZIP" ] || rm -f "$TEMP_ZIP"
    [ -z "$TEMP_ZIP_VERIF" ] || rm -f "$TEMP_ZIP_VERIF"
}
trap cleanup_temporaries EXIT

# Guarda de árbol limpio: no se empaqueta código sin versionar.
if [ "${EMPAQUETAR_CON_ARBOL_SUCIO:-NO}" != "SI" ]; then
    if command -v git >/dev/null 2>&1 && git -C "$DIR" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
        CAMBIOS="$(git -C "$DIR" status --porcelain --untracked-files=no)"
        if [ -n "$CAMBIOS" ]; then
            echo "[ERROR] El árbol tiene cambios sin commitear; el artefacto de release debe nacer de un commit." >&2
            echo "$CAMBIOS" >&2
            echo "Commitee los cambios o exporte EMPAQUETAR_CON_ARBOL_SUCIO=SI (no recomendado para producción)." >&2
            exit 1
        fi
    fi
fi

if [ "${SKIP_COMPILE:-NO}" = "SI" ]; then
    for req_jar in "$DIST_JAR" "$DIST_BACKEND_JAR" "$DIST_CLIENTE_JAR"; do
        [ -f "$req_jar" ] || { echo "[ERROR] No existe $req_jar para empaquetar." >&2; exit 1; }
    done
    echo "[1/6] Usando JARs compilados previamente en dist/..."
else
    echo "[1/6] Compilando proyecto con Ant y empaquetando RestauranteLauncher..."
    ant jar
    ./mvnw -q -pl restaurante-launcher -am -DskipTests package
fi

echo "[2/6] Eliminando artefactos gestionados anteriores (evita archivos obsoletos)..."
mkdir -p "$OUTPUT_DIR/lib"
rm -f "$OUTPUT_DIR/Restaurante.jar" "$OUTPUT_DIR/RestauranteBackend.jar" "$OUTPUT_DIR/RestauranteCliente.jar" "$OUTPUT_DIR/RestauranteLauncher.jar"
for library in "${BIBLIOTECAS[@]}"; do
    rm -f "$OUTPUT_DIR/lib/$library"
done
for file in "${FILES[@]}"; do
    rm -f "$OUTPUT_DIR/$file"
done
rm -f "$OUTPUT_DIR/.env.example" "$OUTPUT_DIR/$MANIFIESTO"

echo "[3/6] Creando directorios limpios..."
mkdir -p "$OUTPUT_DIR/lib"
mkdir -p "$OUTPUT_DIR/logs"
mkdir -p "$OUTPUT_DIR/pdf"
mkdir -p "$OUTPUT_DIR/facturas"

echo "[4/6] Copiando archivos y dependencias..."
cp -f "$DIST_JAR" "$OUTPUT_DIR/Restaurante.jar"
cp -f "$DIST_BACKEND_JAR" "$OUTPUT_DIR/RestauranteBackend.jar"
cp -f "$DIST_CLIENTE_JAR" "$OUTPUT_DIR/RestauranteCliente.jar"
[ ! -f "$DIST_LAUNCHER_JAR" ] || cp -f "$DIST_LAUNCHER_JAR" "$OUTPUT_DIR/RestauranteLauncher.jar"
for library in "${BIBLIOTECAS[@]}"; do
    [ ! -f "$LIB_DIR/$library" ] || cp -f "$LIB_DIR/$library" "$OUTPUT_DIR/lib/"
done
for file in "${FILES[@]}"; do
    [ ! -f "$DIR/$file" ] || cp -f "$DIR/$file" "$OUTPUT_DIR/$file"
done
[ ! -f "$DIR/.env.example" ] || cp -f "$DIR/.env.example" "$OUTPUT_DIR/.env.example"
if [ ! -f "$OUTPUT_DIR/licencia.lic" ] && [ -f "$OUTPUT_DIR/licencia_demo.lic" ]; then
    cp -f "$OUTPUT_DIR/licencia_demo.lic" "$OUTPUT_DIR/licencia.lic"
fi
chmod +x "$OUTPUT_DIR/clean-db.sh" 2>/dev/null || true
chmod +x "$OUTPUT_DIR/eliminar_ventas_y_tickets.sh" 2>/dev/null || true
chmod +x "$OUTPUT_DIR/iniciar_restaurante.sh" 2>/dev/null || true
chmod +x "$OUTPUT_DIR/iniciar_backend.sh" 2>/dev/null || true
chmod +x "$OUTPUT_DIR/iniciar_cliente.sh" 2>/dev/null || true

echo "Normalizando terminaciones de linea Windows (CRLF) para scripts .bat, .cmd, .ps1, .vbs..."
for ext in bat cmd ps1 vbs; do
    find "$OUTPUT_DIR" -maxdepth 1 -name "*.$ext" -type f -exec sed -i 's/\r$//; s/$/\r/' {} +
done

echo "[5/6] Calculando inventario SHA-256 del artefacto..."
: > "$OUTPUT_DIR/$MANIFIESTO"
{
    echo "# Inventario SHA-256 de Restaurante_Ejecutable (compatible con sha256sum -c)"
    echo "# Generado por generar_restaurante_ejecutable.sh"
    echo "$(sha256sum "$OUTPUT_DIR/Restaurante.jar" | cut -d' ' -f1)  Restaurante.jar"
    echo "$(sha256sum "$OUTPUT_DIR/RestauranteBackend.jar" | cut -d' ' -f1)  RestauranteBackend.jar"
    echo "$(sha256sum "$OUTPUT_DIR/RestauranteCliente.jar" | cut -d' ' -f1)  RestauranteCliente.jar"
    [ ! -f "$OUTPUT_DIR/RestauranteLauncher.jar" ] || echo "$(sha256sum "$OUTPUT_DIR/RestauranteLauncher.jar" | cut -d' ' -f1)  RestauranteLauncher.jar"
    for library in "${BIBLIOTECAS[@]}"; do
        [ ! -f "$OUTPUT_DIR/lib/$library" ] || echo "$(sha256sum "$OUTPUT_DIR/lib/$library" | cut -d' ' -f1)  lib/$library"
    done
    for file in "${FILES[@]}"; do
        [ ! -f "$OUTPUT_DIR/$file" ] || echo "$(sha256sum "$OUTPUT_DIR/$file" | cut -d' ' -f1)  $file"
    done
    [ ! -f "$OUTPUT_DIR/.env.example" ] || echo "$(sha256sum "$OUTPUT_DIR/.env.example" | cut -d' ' -f1)  .env.example"
    [ ! -f "$OUTPUT_DIR/licencia_demo.lic" ] || echo "$(sha256sum "$OUTPUT_DIR/licencia_demo.lic" | cut -d' ' -f1)  licencia.lic"
} >> "$OUTPUT_DIR/$MANIFIESTO"
echo "  -> $(grep -c '  ' "$OUTPUT_DIR/$MANIFIESTO") archivos inventariados"

echo "[6/6] Comprimiendo y verificando el ZIP..."
construir_zip() {
    local destino="$1"
    ZIP_STAGING="$(mktemp -d)"
    mkdir -p "$ZIP_STAGING/Restaurante_Ejecutable/lib"
    cp -f "$OUTPUT_DIR/Restaurante.jar" "$ZIP_STAGING/Restaurante_Ejecutable/"
    cp -f "$OUTPUT_DIR/RestauranteBackend.jar" "$ZIP_STAGING/Restaurante_Ejecutable/"
    cp -f "$OUTPUT_DIR/RestauranteCliente.jar" "$ZIP_STAGING/Restaurante_Ejecutable/"
    [ ! -f "$OUTPUT_DIR/RestauranteLauncher.jar" ] || cp -f "$OUTPUT_DIR/RestauranteLauncher.jar" "$ZIP_STAGING/Restaurante_Ejecutable/"
    for library in "${BIBLIOTECAS[@]}"; do
        [ ! -f "$OUTPUT_DIR/lib/$library" ] || cp -f "$OUTPUT_DIR/lib/$library" "$ZIP_STAGING/Restaurante_Ejecutable/lib/"
    done
    for file in "${FILES[@]}"; do
        [ ! -f "$OUTPUT_DIR/$file" ] || cp -f "$OUTPUT_DIR/$file" "$ZIP_STAGING/Restaurante_Ejecutable/$file"
    done
    if [ -f "$OUTPUT_DIR/licencia_demo.lic" ]; then
        cp -f "$OUTPUT_DIR/licencia_demo.lic" "$ZIP_STAGING/Restaurante_Ejecutable/licencia.lic"
    fi
    cp -f "$OUTPUT_DIR/.env.example" "$ZIP_STAGING/Restaurante_Ejecutable/.env.example"
    if [ -d "$OUTPUT_DIR/runtime/cache" ] && [ -n "$(ls -A "$OUTPUT_DIR/runtime/cache" 2>/dev/null)" ]; then
        mkdir -p "$ZIP_STAGING/Restaurante_Ejecutable/runtime/cache"
        cp -rf "$OUTPUT_DIR/runtime/cache/." "$ZIP_STAGING/Restaurante_Ejecutable/runtime/cache/"
        echo "  -> Caché offline runtime/cache/ incluido en el ZIP."
    fi
    cp -f "$OUTPUT_DIR/$MANIFIESTO" "$ZIP_STAGING/Restaurante_Ejecutable/$MANIFIESTO"
    # Timestamps fijos + sin atributos extra: ZIP reproducible para los mismos insumos.
    TZ=UTC find "$ZIP_STAGING" -exec touch -t 198001010000.00 {} +
    (cd "$ZIP_STAGING" && zip -X -qr "$destino" "Restaurante_Ejecutable")
    rm -rf "$ZIP_STAGING"
    ZIP_STAGING=""
}

TEMP_ZIP="$(mktemp "$DIR/Restaurante_Ejecutable.zip.tmp.XXXXXX")"
rm -f "$TEMP_ZIP"
construir_zip "$TEMP_ZIP"
if unzip -Z1 "$TEMP_ZIP" | rg -n '(^|/)\.env($|\.)|runtime/mysql-data/|privada|\.(key|pem|p12|jks)$|\.sql\.gz$|\.log$' | rg -v '/\.env\.example$'; then
    echo "[ERROR] El ZIP contiene un archivo sensible; no se reemplazó el archivo anterior." >&2
    exit 1
fi
for requerido_zip in Restaurante.jar RestauranteBackend.jar RestauranteCliente.jar iniciar_backend.sh iniciar_cliente.sh BD.sql actualizar_bd.sql .env.example capip_publica.der licencia_demo.lic licencia.lic ARTEFACTOS.sha256; do
    if ! unzip -Z1 "$TEMP_ZIP" | grep -qx "Restaurante_Ejecutable/$requerido_zip"; then
        echo "[ERROR] Falta Restaurante_Ejecutable/$requerido_zip dentro del ZIP." >&2
        exit 1
    fi
done
mv -f "$TEMP_ZIP" "$ZIP_FILE"

if [ "${VERIFICAR_ZIP_REPRODUCIBLE:-SI}" = "SI" ]; then
    TEMP_ZIP_VERIF="$(mktemp "$DIR/Restaurante_Ejecutable.zip.verif.XXXXXX")"
    rm -f "$TEMP_ZIP_VERIF"
    construir_zip "$TEMP_ZIP_VERIF"
    if [ "$(sha256sum "$ZIP_FILE" | cut -d' ' -f1)" != "$(sha256sum "$TEMP_ZIP_VERIF" | cut -d' ' -f1)" ]; then
        echo "[ERROR] El ZIP no es reproducible: dos empaquetados con los mismos insumos difieren." >&2
        exit 1
    fi
    rm -f "$TEMP_ZIP_VERIF"
    TEMP_ZIP_VERIF=""
    echo "  -> ZIP reproducible verificado (mismo SHA-256 en dos empaquetados)"
fi

sha256sum "$ZIP_FILE" > "$ZIP_FILE.sha256"

ZIP_PROYECTO="$(cd "$DIR/.." && pwd)/Restaurante.zip"
echo "Empaquetando archivo del proyecto: $ZIP_PROYECTO (sin carpeta test/)..."
rm -f "$ZIP_PROYECTO"
(cd "$DIR/.." && zip -qr "$ZIP_PROYECTO" "Restaurante" -x "Restaurante/test/*" "Restaurante/Restaurante_Ejecutable/runtime/*" "Restaurante/media/*" "Restaurante/media" "Restaurante/efimero/*" "Restaurante/efimero" "*.jpeg" "*.ogg" "*.zip")
echo "  -> ZIP del proyecto generado con éxito."

echo "================================================================================"
echo "  [OK] Restaurante_Ejecutable, Restaurante_Ejecutable.zip y Restaurante.zip generados con éxito."
echo "  SHA-256 JAR: $(sha256sum "$OUTPUT_DIR/Restaurante.jar" | cut -d' ' -f1)"
echo "  SHA-256 ZIP EJECUTABLE: $(sha256sum "$ZIP_FILE" | cut -d' ' -f1)"
echo "  SHA-256 ZIP PROYECTO:   $(sha256sum "$ZIP_PROYECTO" | cut -d' ' -f1)"
echo "================================================================================"
