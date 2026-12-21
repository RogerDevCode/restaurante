#!/usr/bin/env python3
"""E2E anti-clipping para TODAS las pantallas PWA contra el backend real.

Cubre las tres pantallas web del sistema (la de la foto `mocho.jpeg` es la
comandera): Comandera (`/`), Cocina KDS (`/cocina`) y Gerencia (`/gerencia`),
incluidos sus estados de login (PIN de mesonero, credenciales KDS si aplica
y modal de acceso de gerencia).

En cada pantalla y en 6 viewports (320x640, 390x844, 768x1024, 900x600,
1024x600, 1280x800) valida geométricamente cero recorte horizontal:
  1. El documento no desborda horizontalmente.
  2. Todo elemento visible cabe dentro del ancho del viewport (tolerancia
     2.5 px), salvo descendientes de un contenedor con scroll horizontal
     real (alcanzables desplazando) y elementos animados por CSS.
  3. Ningún elemento con texto directo recorta su texto
     (`scrollWidth > clientWidth`), salvo ellipsis intencional (`…`).
  4. En la comandera, además, los hijos de las filas de salas/categorías/
     frecuentes quedan dentro de su contenedor (regresión de `mocho.jpeg`).

Estrés de nombres largos: en la comandera se inyectan categorías/frecuentes
largos (mismo criterio que `mesero_pwa_e2e.py`); en cocina el plato lleva
una nota de una sola palabra muy larga; en gerencia se inyecta un nombre de
empresa de una sola palabra muy larga. Captura por pantalla/viewport en
`efimero/clipping-todas-pantallas/` (fuera de git).

Marcador de éxito: CLIPPING_TODAS_PANTALLAS_E2E_OK.
Fallo: CLIPPING_TODAS_PANTALLAS_FALLO(fase=N).
Requiere RESTAURANTE_API_URL (backend Javalin) ya levantado por el wrapper:
  ./e2e_tablet_mesero_virtual.sh test/tablet/clipping_todas_pantallas_e2e.py
"""
import json
import os
import sys
import urllib.request
import urllib.error
import uuid
from pathlib import Path

BASE = os.environ["RESTAURANTE_API_URL"].rstrip("/")
CEDULA = "12345678"
PIN_MESONERO = "951753"
NOMBRE_PLATO = "E2ESEED-POLLO"
NOTA_LARGA = "SinCebollaExtraQuesoExtraPapasFritasPorFavorGracias"
VIEWPORTS = ((320, 640), (390, 844), (768, 1024), (800, 1280), (900, 600), (1024, 600), (1280, 800))
EVIDENCIA = Path(
    os.environ.get(
        "CLIPPING_EVIDENCIA_DIR",
        str(Path(__file__).resolve().parents[2] / "efimero" / "clipping-todas-pantallas"),
    )
)

fase = 0


def fallar(mensaje):
    print(f"CLIPPING_TODAS_PANTALLAS_FALLO(fase={fase}): {mensaje}", flush=True)
    sys.exit(1)


def exigir(condicion, mensaje):
    if not condicion:
        fallar(mensaje)


def http(metodo, ruta, cuerpo=None, token=None):
    datos = json.dumps(cuerpo).encode("utf-8") if cuerpo is not None else None
    req = urllib.request.Request(BASE + ruta, data=datos, method=metodo)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    if metodo == "POST" and ruta == "/api/v1/comandas":
        req.add_header("Idempotency-Key", str(uuid.uuid4()))
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            texto = resp.read().decode("utf-8")
            return resp.status, (json.loads(texto) if texto else {})
    except urllib.error.HTTPError as e:
        texto = e.read().decode("utf-8", errors="replace")
        try:
            cuerpo_err = json.loads(texto)
        except Exception:
            cuerpo_err = {"error": texto}
        return e.code, cuerpo_err


def preparar_por_api():
    """Login admin, mesonero PIN y comanda de cocina con nota de palabra larga."""
    global fase
    fase = 1
    status, login = http("POST", "/api/v1/auth/login",
                         {"identificador": "admin", "clave": "E2EBootstrap2026X"})
    exigir(status == 200 and login.get("token"),
           f"login admin fallo: HTTP {status} {login}")
    token = login["token"]

    status, mesonero = http("POST", "/api/v1/mesoneros", {
        "nombreCompleto": "Mesonero E2E Clipping", "cedula": CEDULA,
        "telefono": "", "activo": True, "pin": PIN_MESONERO}, token=token)
    exigir(status in (200, 201) and mesonero.get("ok") is not False,
           f"crear mesonero fallo: HTTP {status} {mesonero}")

    status, platos = http("GET", "/api/v1/platos", token=token)
    exigir(status == 200, f"listar platos fallo: HTTP {status}")
    lista = platos if isinstance(platos, list) else platos.get("platos", [])
    por_nombre = {p.get("nombre"): p.get("id") for p in lista}
    exigir(NOMBRE_PLATO in por_nombre, f"plato no esta en el catalogo: {sorted(por_nombre)[:5]}")

    status, salas = http("GET", "/api/v1/salas", token=token)
    exigir(status == 200 and isinstance(salas, list) and salas, f"sin salas: HTTP {status} {salas}")
    status, comanda = http("POST", "/api/v1/comandas", {
        "idSala": salas[0]["id"], "numeroMesa": 2, "versionEsperada": 0,
        "items": [{"idPlato": por_nombre[NOMBRE_PLATO], "cantidad": 1,
                   "comentario": NOTA_LARGA, "idsOpcionesVariantes": [],
                   "enviarACocina": True}],
        "imprimirComanda": False}, token=token)
    exigir(status in (200, 201) and comanda.get("ok") is not False,
           f"crear comanda fallo: HTTP {status} {comanda}")
    print("OK   fase1: mesonero PIN + comanda cocina (nota palabra larga) por API", flush=True)
    return token


# Chequeo geométrico genérico: documento, elementos fuera del viewport y
# texto recortado dentro de su propio elemento.
CHEQUEO_GENERICO = """() => {
  const errs = [];
  const tol = 2.5;
  if (document.documentElement.scrollWidth > document.documentElement.clientWidth + 1) {
    errs.push(`document overflow ${document.documentElement.scrollWidth}>${document.documentElement.clientWidth}`);
  }
  const enScrollHorizontal = (el) => {
    let p = el.parentElement;
    while (p && p !== document.body) {
      const cs = getComputedStyle(p);
      if ((cs.overflowX === 'auto' || cs.overflowX === 'scroll') && p.scrollWidth > p.clientWidth + 1) return true;
      p = p.parentElement;
    }
    return false;
  };
  const nombre = (el) => el.tagName.toLowerCase()
    + (el.id ? '#' + el.id : '')
    + (el.className && typeof el.className === 'string' && el.className.trim()
        ? '.' + el.className.trim().split(/\\s+/).join('.') : '');
  for (const el of document.querySelectorAll('body *')) {
    const r = el.getBoundingClientRect();
    if (r.width === 0 || r.height === 0) continue;
    const cs = getComputedStyle(el);
    if (cs.display === 'none' || cs.visibility === 'hidden') continue;
    if (cs.animationName && cs.animationName !== 'none') continue;
    if (enScrollHorizontal(el)) continue;
    if (r.left < -tol || r.right > window.innerWidth + tol) {
      errs.push(`fuera-de-viewport ${nombre(el)} '${(el.textContent || '').trim().slice(0, 40)}' x=${r.left.toFixed(1)}..${r.right.toFixed(1)} inner=${window.innerWidth}`);
    }
    const tag = el.tagName.toLowerCase();
    if (!['input', 'select', 'textarea'].includes(tag) && cs.textOverflow !== 'ellipsis') {
      const textoDirecto = [...el.childNodes].some(n => n.nodeType === 3 && n.textContent.trim());
      if (textoDirecto && el.scrollWidth > el.clientWidth + 1
          && cs.overflowX !== 'auto' && cs.overflowX !== 'scroll') {
        errs.push(`texto-recortado ${nombre(el)} '${(el.textContent || '').trim().slice(0, 40)}' scrollW=${el.scrollWidth}>clientW=${el.clientWidth}`);
      }
    }
    if (errs.length >= 12) break;
  }
  return errs;
}"""

# Chequeo específico de la foto (mocho.jpeg): hijos dentro de su fila.
CHEQUEO_COMANDERA = """() => {
  const errs = [];
  for (const sel of ['header', '.section-title', '.salas-nav', '.cat-chips', '.frecuentes-wrap', '.cart-bar']) {
    const cont = document.querySelector(sel);
    if (!cont) continue;
    if (cont.scrollWidth > cont.clientWidth + 1) {
      errs.push(`${sel} scrollWidth ${cont.scrollWidth}>${cont.clientWidth}`);
    }
    const pr = cont.getBoundingClientRect();
    if (pr.width === 0 || pr.height === 0) continue;
    for (const ch of cont.children) {
      const r = ch.getBoundingClientRect();
      if (r.width === 0 || r.height === 0) continue;
      if (r.left < pr.left - 1.5 || r.right > pr.right + 1.5) {
        errs.push(`${sel} hijo '${(ch.textContent || '').trim().slice(0, 40)}' fuera (${r.left.toFixed(1)}..${r.right.toFixed(1)} vs ${pr.left.toFixed(1)}..${pr.right.toFixed(1)})`);
      }
    }
  }
  return errs;
}"""


def capturar(pagina, pantalla, ancho, alto):
    ruta = EVIDENCIA / f"{pantalla}-{ancho}x{alto}.png"
    pagina.screenshot(path=str(ruta))
    return ruta


def verificar(pagina, pantalla, viewports=VIEWPORTS, chequeo_extra=None, contexto=""):
    for ancho, alto in viewports:
        pagina.set_viewport_size({"width": ancho, "height": alto})
        pagina.wait_for_timeout(150)
        problemas = pagina.evaluate(CHEQUEO_GENERICO)
        if chequeo_extra:
            problemas = problemas + pagina.evaluate(chequeo_extra)
        ruta = capturar(pagina, pantalla, ancho, alto)
        exigir(not problemas,
               f"clipping en {pantalla} {contexto} {ancho}x{alto}: {problemas} (captura {ruta})")
    print(f"CLIPPING_OK {pantalla} {contexto}: {len(viewports)} viewports sin recorte "
          f"({VIEWPORTS[0][0]}x{VIEWPORTS[0][1]}..{VIEWPORTS[-1][0]}x{VIEWPORTS[-1][1]})", flush=True)


def main():
    global fase
    EVIDENCIA.mkdir(parents=True, exist_ok=True)
    token = preparar_por_api()

    from playwright.sync_api import sync_playwright

    fase = 2
    with sync_playwright() as pw:
        try:
            navegador = pw.chromium.launch()
        except Exception:
            navegador = pw.chromium.launch(channel="chrome")
        contexto = navegador.new_context(viewport={"width": 1280, "height": 800},
                                         service_workers="block")
        try:
            # ---------- Comandera (foto mocho.jpeg) ----------
            pagina = contexto.new_page()
            try:
                cdp = contexto.new_cdp_session(pagina)
                cdp.send("Network.enable")
                cdp.send("Network.setCacheDisabled", {"cacheDisabled": True})
            except Exception:
                pass
            pagina.on("dialog", lambda d: d.accept())
            pagina.goto(BASE + "/", wait_until="domcontentloaded", timeout=30000)
            try:
                pagina.locator("#modalPin.open").wait_for(timeout=3000)
            except Exception:
                pagina.locator("button.btn-user").click()
                pagina.locator("#modalPin.open").wait_for(timeout=15000)
            verificar(pagina, "comandera-pin", viewports=VIEWPORTS,
                      contexto="(modal PIN)")
            for digito in PIN_MESONERO:
                pagina.locator(f".keypad-btn:text-is(\"{digito}\")").click()
            pagina.locator('.keypad-btn.action[onclick="confirmarPin()"]').click()
            pagina.wait_for_function(
                "document.getElementById('txtMesonero').textContent.includes('Mesonero E2E')",
                timeout=15000)
            pagina.locator(".mesa-card").first.wait_for(timeout=15000)
            pagina.evaluate("""() => {
              const catWrap = document.getElementById('catChips');
              if (catWrap) {
                ['Bebidas', 'Entradas', 'Parrilla', 'Postres', 'Cafetería', 'Cocteles y Mocktails',
                 'Comida Vegana', 'Desayunos Especiales de la Casa', 'Hamburguesas', 'Parrillas', 'Pizzas'].forEach(n => {
                  const b = document.createElement('button');
                  b.className = 'cat-chip';
                  b.textContent = n;
                  catWrap.appendChild(b);
                });
              }
              const frecWrap = document.getElementById('frecuentesWrap');
              if (frecWrap) {
                frecWrap.style.display = 'flex';
                ['CAFE CON LECHE $5.00', 'AREPA REINA PEPIADA $12.00', 'PARRILLA MIXTA FAMILIAR $55.00',
                 'POLLO ASADO CON PAPAS FRITAS $45.00', 'TORTA DE CHOCOLATE $9.50', 'QUESILLO $6.00'].forEach(n => {
                  const b = document.createElement('button');
                  b.className = 'frecuente-pill';
                  b.textContent = '⚡ ' + n;
                  frecWrap.appendChild(b);
                });
              }
            }""")
            verificar(pagina, "comandera", chequeo_extra=CHEQUEO_COMANDERA)
            pagina.close()

            # ---------- Cocina KDS ----------
            fase = 3
            pagina = contexto.new_page()
            pagina.on("dialog", lambda d: d.accept())
            pagina.goto(BASE + "/cocina", wait_until="domcontentloaded", timeout=30000)
            try:
                pagina.locator("#formAuthKds").wait_for(state="visible", timeout=3000)
                verificar(pagina, "cocina-auth", viewports=VIEWPORTS,
                          contexto="(formulario de acceso)")
            except Exception:
                print("OK   cocina: sin formulario de acceso visible; se revisa el tablero", flush=True)
            pagina.evaluate(
                f"localStorage.setItem('kds_bearer_token', {json.dumps(token)}); "
                "location.reload();")
            pagina.locator(".kds-card").first.wait_for(timeout=20000)
            # .item-nota usa text-transform: uppercase; innerText devuelve mayúsculas.
            pagina.wait_for_function(
                f"document.body.innerText.includes({json.dumps(NOTA_LARGA.upper())})", timeout=15000)
            verificar(pagina, "cocina")
            pagina.close()

            # ---------- Gerencia ----------
            fase = 4
            pagina = contexto.new_page()
            pagina.on("dialog", lambda d: d.accept())
            pagina.goto(BASE + "/gerencia", wait_until="domcontentloaded", timeout=30000)
            pagina.locator("#modalAuthGerencia").wait_for(state="visible", timeout=20000)
            verificar(pagina, "gerencia-auth", viewports=VIEWPORTS,
                      contexto="(modal de acceso)")
            pagina.fill("#authGerenciaUsr", "admin")
            pagina.fill("#authGerenciaPwd", "E2EBootstrap2026X")
            pagina.click("#btnAuthGerenciaOk")
            pagina.wait_for_function(
                "document.getElementById('txtPedidosHoy').textContent.includes('órdenes')",
                timeout=20000)
            pagina.evaluate("""() => {
              const emp = document.getElementById('txtEmpresa');
              if (emp) emp.textContent = 'RestauranteParrillaMixtaFamiliarEspecialidadesDeLaCasaSiempreAbierto';
            }""")
            verificar(pagina, "gerencia")
            pagina.close()
        finally:
            contexto.close()
            navegador.close()

    print(f"CLIPPING_TODAS_PANTALLAS_E2E_OK evidencia={EVIDENCIA}", flush=True)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except SystemExit:
        raise
    except Exception as exc:
        fallar(f"{type(exc).__name__}: {exc}")
