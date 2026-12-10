#!/usr/bin/env bash
# ==============================================================================
# PREPARADOR DE PAQUETE HÍBRIDO EN MODO 100% OFFLINE (PENDRIVE / SIN INTERNET)
# Descarga en Restaurante_Ejecutable/runtime/cache/ los binarios oficiales x64
# de Windows (JDK 21 LTS, Visual C++ Redistributable x64 y MySQL 8.4 LTS).
# Si esta carpeta cache/ está poblada, instalador_inteligente_1clic.ps1 instala
# todo en Windows 10/11 en ~25 segundos sin conexión a Internet.
# ==============================================================================
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CACHE_DIR="$DIR/Restaurante_Ejecutable/runtime/cache"
mkdir -p "$CACHE_DIR"

echo "================================================================================"
echo "  DESCARGANDO RUNTIMES WINDOWS x64 PARA MODO OFFLINE (PENDRIVE)                 "
echo "  Destino: $CACHE_DIR"
echo "================================================================================"

download_if_missing() {
    local name="$1"
    local dest="$CACHE_DIR/$2"
    shift 2
    if [ -f "$dest" ] && [ "$(stat -c%s "$dest")" -gt 5000000 ]; then
        echo "[OK] Ya existe $name: $dest ($(du -h "$dest" | cut -f1))"
        if [ ! -f "$dest.sha256" ]; then
            sha256sum "$dest" | awk '{print $1}' > "$dest.sha256"
        fi
        return 0
    fi
    for url in "$@"; do
        echo "-> Descargando $name desde $url..."
        rm -f "$dest.part"
        if curl -fL --retry 3 --progress-bar "$url" -o "$dest.part"; then
            mv -f "$dest.part" "$dest"
            sha256sum "$dest" | awk '{print $1}' > "$dest.sha256"
            echo "[OK] Guardado: $dest ($(du -h "$dest" | cut -f1))"
            return 0
        fi
        echo "[WARN] Fallo espejo: $url" >&2
    done
    echo "[ERROR] No se pudo descargar $name desde ningun espejo." >&2
    return 1
}

download_if_missing \
    "Java 21 LTS (Windows x64)" \
    "jdk21-win-x64.zip" \
    "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk" \
    "https://corretto.aws/downloads/latest/amazon-corretto-21-x64-windows-jdk.zip" \
    "https://aka.ms/download-jdk/microsoft-jdk-21-windows-x64.zip" \
    "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jre/hotspot/normal/eclipse?project=jdk"

download_if_missing \
    "Microsoft Visual C++ Redistributable x64" \
    "vc_redist.x64.exe" \
    "https://aka.ms/vs/17/release/vc_redist.x64.exe"

download_if_missing \
    "Oracle MySQL Server 8.4/8.0 LTS Portable (Windows x64)" \
    "mysql-8.4.4-winx64.zip" \
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.4-winx64.zip" \
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.3-winx64.zip" \
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.2-winx64.zip" \
    "https://cdn.mysql.com/archives/mysql-8.4/mysql-8.4.0-winx64.zip" \
    "https://cdn.mysql.com/archives/mysql-8.0/mysql-8.0.40-winx64.zip" \
    "https://cdn.mysql.com/archives/mysql-8.0/mysql-8.0.39-winx64.zip"

echo ""
echo "================================================================================"
echo "  [LISTO] Paquete Offline preparado en: $CACHE_DIR"
echo "  Al copiar Restaurante_Ejecutable a un pendrive o ZIP, el instalador 1-Clic"
echo "  detectará automáticamente MODO OFFLINE sin requerir Internet en el cliente."
echo "================================================================================"
