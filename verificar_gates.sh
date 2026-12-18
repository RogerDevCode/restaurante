#!/usr/bin/env bash
set -euo pipefail

# Gate local consolidado (Fase 6 del plan de cobertura de pantallas):
#   1. Suite Maven 4 módulos + generación JaCoCo (sin BD, sin abrir visores externos)
#   2. Verificación de umbrales JaCoCo (informativo o estricto con --strict-coverage)
#   3. Compilación Ant + verificación de cero com/mysql/ en dist/RestauranteCliente.jar
#   4. Guardia RT-01 (-Plegacy-tests debe abortar si no apunta a restaurante_test:3307)
#
# Uso: ./verificar_gates.sh [--strict-coverage] [--with-e2e]

STRICT_COVERAGE=0
WITH_E2E=0
for arg in "$@"; do
  case "$arg" in
    --strict-coverage) STRICT_COVERAGE=1 ;;
    --with-e2e) WITH_E2E=1 ;;
    *) echo "Argumento desconocido: $arg" >&2; exit 2 ;;
  esac
done

echo "=== [1/4] Suite Maven 4 módulos + JaCoCo ==="
xvfb-run -a ./mvnw test

echo "=== [2/4] Reporte de cobertura JaCoCo ==="
python3 - "$STRICT_COVERAGE" <<'EOF'
import csv, sys
strict = sys.argv[1] == "1"
def leer(path):
    with open(path) as f:
        return list(csv.DictReader(f))
def pct(c, m):
    c, m = int(c), int(m)
    t = c + m
    return (100.0 * c / t, f"{c}/{t} ({100.0*c/t:.1f}%)") if t else (0.0, "0/0 (N/A)")
def pkg_sum(rows, pkg):
    lc=lm=bc=bm=0
    for r in rows:
        if r["PACKAGE"] == pkg:
            lc += int(r["LINE_COVERED"]); lm += int(r["LINE_MISSED"])
            bc += int(r["BRANCH_COVERED"]); bm += int(r["BRANCH_MISSED"])
    return lc, lm, bc, bm
def cls_sum(rows, pkg, cls):
    for r in rows:
        if r["PACKAGE"] == pkg and r["CLASS"] == cls:
            return int(r["LINE_COVERED"]), int(r["LINE_MISSED"]), int(r["BRANCH_COVERED"]), int(r["BRANCH_MISSED"])
    return 0,0,0,0

sw = leer("restaurante-swing/target/site/jacoco/jacoco.csv")
sh = leer("restaurante-shared/target/site/jacoco/jacoco.csv")
checks = [
    ("Vista (paquete)", pkg_sum(sw, "Vista"), 70, 60),
    ("DialogoCobroPedido", cls_sum(sw, "Vista", "DialogoCobroPedido"), 90, 80),
    ("DialogoAnulacionAsistida", cls_sum(sw, "Vista", "DialogoAnulacionAsistida"), 90, 80),
    ("PlanPagosCobro", cls_sum(sw, "Servicio", "PlanPagosCobro"), 90, 80),
    ("CalculadoraMonetariaPedido", cls_sum(sh, "com.restaurante.shared.finanzas", "CalculadoraMonetariaPedido"), 90, 80),
]
gaps = 0
for label, (lc, lm, bc, bm), ml, mb in checks:
    lp, ls = pct(lc, lm)
    bp, bs = pct(bc, bm)
    ok = lp >= ml and bp >= mb
    if not ok:
        gaps += 1
    print(f"  [{'PASS' if ok else 'GAP'}] {label}: lineas={ls} (meta>={ml}%) | ramas={bs} (meta>={mb}%)")
if strict and gaps > 0:
    print(f"ERROR: {gaps} umbral(es) JaCoCo por debajo de la meta.", file=sys.stderr)
    sys.exit(1)
EOF

echo "=== [3/4] Cliente Swing sin driver MySQL ==="
ant -q compile jar
if unzip -l dist/RestauranteCliente.jar | grep -q "com/mysql/"; then
  echo "FAIL_MYSQL_IN_CLIENT: dist/RestauranteCliente.jar contiene com/mysql/" >&2
  exit 1
fi
echo "PASS_NO_MYSQL_IN_CLIENT"

echo "=== [4/4] Guardia RT-01 fail-fast ==="
if ./mvnw -q -pl restaurante-swing -am validate -Plegacy-tests >/dev/null 2>&1; then
  echo "FAIL_RT01: legacy-tests no abortó sin propiedades 3307" >&2
  exit 1
fi
echo "PASS_RT01_GUARD_BLOCKS_EMPTY"

if [ "$WITH_E2E" -eq 1 ]; then
  echo "=== [OPCIONAL] E2E día completo + fase 6 remota ==="
  RESTAURANTE_NO_ABRIR_VISOR=true ./e2e_dia_completo_virtual.sh
  RESTAURANTE_NO_ABRIR_VISOR=true ./e2e_fase6_remota_virtual.sh
fi

echo "GATES_LOCALES_OK"
