#!/usr/bin/env bash
set -euo pipefail

# Linux arranque directo; no abre el menu UAC de Windows. Para instalar use
# la guia Linux y ./generar_restaurante_ejecutable.sh.
DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$DIR" || exit 1

echo "========================================================"
echo " Iniciando Sistema de Restaurante 2026"
echo "========================================================"

if ! command -v java &> /dev/null; then
    echo "[ERROR] No se encontró Java instalado o en el PATH."
    echo "Instale Java 21 LTS (o superior) y vuelva a ejecutar este script."
    exit 1
fi

if [ -f "$DIR/Restaurante.jar" ]; then
    JAR_PATH="$DIR/Restaurante.jar"
elif [ -f "$DIR/Restaurante_Ejecutable/Restaurante.jar" ]; then
    JAR_PATH="$DIR/Restaurante_Ejecutable/Restaurante.jar"
elif [ -f "$DIR/dist/Restaurante.jar" ]; then
    JAR_PATH="$DIR/dist/Restaurante.jar"
else
    echo "[ERROR] No se encontró Restaurante.jar ni dist/Restaurante.jar."
    echo "Ejecute ./generar_restaurante_ejecutable.sh o compile con Ant primero."
    exit 1
fi

LIB_DIR="$(dirname "$JAR_PATH")/lib"
CP="$JAR_PATH"
[ -d "$LIB_DIR" ] && CP="$CP:$LIB_DIR/*"
[ -d "$DIR/librerias" ] && CP="$CP:$DIR/librerias/*"

exec java -cp "$CP" restaurante.Restaurante "$@"
