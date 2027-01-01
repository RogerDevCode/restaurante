#!/usr/bin/env bash
set -euo pipefail

RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
cd "$RAIZ"

rm -f restaurante-instalador/target/classes/payload.zip \
      restaurante-instalador/target/classes/payload.zip.sha256 \
      restaurante-instalador/target/classes/capip_publica.der

echo "[1/4] Compilando restaurante-instalador y dependencias..."
./mvnw -q -pl restaurante-instalador -am package -DskipTests

echo "[2/4] Generando payload.zip solo para Windows (sin .sh, sin .env.example, sin fuentes/docs/videos)..."
java -cp restaurante-instalador/target/InstaladorRestaurante.jar \
  com.restaurante.instalador.EmpaquetadorPayloadWindows \
  Restaurante_Ejecutable \
  restaurante-instalador/target/classes/payload.zip

sha256sum restaurante-instalador/target/classes/payload.zip | awk '{print $1}' > restaurante-instalador/target/classes/payload.zip.sha256
cp -f Restaurante_Ejecutable/capip_publica.der restaurante-instalador/target/classes/capip_publica.der

echo "[3/4] Re-empaquetando InstaladorRestaurante.jar con payload.zip embebido..."
./mvnw -q -pl restaurante-instalador package -DskipTests -Djacoco.skip=true
rm -f restaurante-instalador/target/classes/payload.zip \
      restaurante-instalador/target/classes/payload.zip.sha256 \
      restaurante-instalador/target/classes/capip_publica.der

echo "[4/4] Generando .exe con Launch4j (si esta disponible)..."
if command -v launch4jc >/dev/null 2>&1; then
  launch4jc installer/launch4j-config.xml
  echo "[OK] Generado Instalar_Restaurante_2026_v2.1.0.exe"
elif command -v launch4j >/dev/null 2>&1; then
  launch4j installer/launch4j-config.xml
  echo "[OK] Generado Instalar_Restaurante_2026_v2.1.0.exe"
else
  echo "[AVISO] Launch4j no esta instalado en este equipo."
  echo "        JAR autocontenido listo en: restaurante-instalador/target/InstaladorRestaurante.jar"
  echo "        Para generar el .exe, ejecute launch4jc installer/launch4j-config.xml en Windows o tras instalar Launch4j."
fi
