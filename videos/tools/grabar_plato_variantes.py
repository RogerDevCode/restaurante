#!/usr/bin/env python3
"""Grabador del Acto 2 del episodio especial V1: comanda en la PWA.

El plato "Plato Video Variantes" (grupo Tamaño: Personal, Mediano,
Familiar) debe existir en la BD demo (lo crea el Acto 1 en Swing, ver
test/Vista/VideoPlatoVariantesE2EVirtual.java). Graba la comandera real
con Playwright/Chromium a 1920x1080, agrega el plato, elige la variante
Personal, duplica la línea con «Otra variante», elige Familiar en la
segunda línea y despacha. Verifica por API que la comanda enviada trae
el mismo plato en dos líneas, una por variante.

Uso:
  RESTAURANTE_API_URL=http://127.0.0.1:PUERTO python3 grabar_plato_variantes.py
Salida: $VIDEO_RAW_DIR/acto2/{video.webm,pasos.json}
"""
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE = os.environ["RESTAURANTE_API_URL"].rstrip("/")
RAW = os.path.join(os.environ.get("VIDEO_RAW_DIR", "/tmp/kilo/video-raw-v1"), "acto2")
CEDULA = "12345678"
NOMBRE_PLATO = "Plato Video Variantes"
GRUPO = "Tamaño"
OPCION_A = "Personal"
OPCION_B = "Familiar"

IDS = {}


def http(metodo, ruta, cuerpo=None, token=None):
    datos = json.dumps(cuerpo).encode("utf-8") if cuerpo is not None else None
    req = urllib.request.Request(BASE + ruta, data=datos, method=metodo)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            texto = resp.read().decode("utf-8")
            return resp.status, (json.loads(texto) if texto else {})
    except urllib.error.HTTPError as e:
        texto = e.read().decode("utf-8", errors="replace")
        try:
            cuerpo = json.loads(texto)
        except Exception:
            cuerpo = {"error": texto}
        return e.code, cuerpo


def preparar_por_api():
    status, login = http("POST", "/api/v1/auth/login",
                         {"identificador": "admin", "clave": "E2EBootstrap2026X"})
    assert status == 200 and login.get("token"), f"login admin FALLO {status} {login}"
    token = login["token"]
    IDS["token"] = token
    status, platos = http("GET", "/api/v1/platos", token=token)
    assert status == 200, f"listar platos FALLO {status}"
    lista = platos if isinstance(platos, list) else platos.get("platos", [])
    por = {p.get("nombre"): p.get("id") for p in lista}
    assert NOMBRE_PLATO in por, (
        f"falta el plato del Acto 1 ({NOMBRE_PLATO!r}); platos demo: {sorted(por)[:8]}...")
    IDS["plato"] = por[NOMBRE_PLATO]
    status, grupos = http("GET", f"/api/v1/platos/{IDS['plato']}/variantes", token=token)
    assert status == 200, f"listar variantes FALLO {status} {grupos}"
    grupo = next((g for g in grupos if g.get("nombre") == GRUPO), None)
    assert grupo, f"sin grupo {GRUPO!r}: {grupos}"
    nombres = {o.get("nombre") for o in grupo.get("opciones", [])}
    assert {OPCION_A, OPCION_B} <= nombres, f"opciones incompletas: {nombres}"
    # Tolerante a re-grabaciones sobre la misma BD demo.
    http("POST", "/api/v1/mesoneros", {
        "nombreCompleto": "Mesonero E2E Tablet", "cedula": CEDULA,
        "telefono": "", "activo": True}, token=token)
    print("PREPARAR_OK plato:", IDS["plato"], "grupo:", grupo.get("id"), flush=True)


BANNER_JS = """
(titulo) => {
  let b = document.getElementById('videoBanner');
  if (!b) {
    b = document.createElement('div');
    b.id = 'videoBanner';
    b.style.cssText = 'position:fixed;top:12px;left:50%;transform:translateX(-50%);' +
      'z-index:99999;background:rgba(15,23,42,0.94);color:#fff;padding:14px 26px;' +
      'border-radius:14px;font:600 27px/1.3 system-ui,sans-serif;text-align:center;' +
      'max-width:92%;pointer-events:none;box-shadow:0 8px 24px rgba(0,0,0,.45);';
    document.body.appendChild(b);
  }
  b.textContent = titulo;
}
"""


class Grabador:
    def __init__(self, pagina):
        self.p = pagina
        self.t0 = time.monotonic()
        self.pasos = []
        self.alertas = []

    def paso(self, titulo, narracion, espera_ms=1100):
        t = round(time.monotonic() - self.t0, 2)
        try:
            self.p.evaluate(BANNER_JS, titulo)
        except Exception:
            pass
        self.pasos.append({"t": t, "titulo": titulo, "narracion": narracion})
        print(f"[V1] t={t}s {titulo}", flush=True)
        espera = max(espera_ms, int(len(narracion) * 62) + 500)
        self.p.wait_for_timeout(espera)

    def guardar(self, carpeta):
        os.makedirs(carpeta, exist_ok=True)
        with open(os.path.join(carpeta, "pasos.json"), "w", encoding="utf-8") as f:
            json.dump({"codigo": "V1", "titulo": "Crear un plato con variantes y comandarlo",
                       "pasos": self.pasos}, f, ensure_ascii=False, indent=2)


def esperar_alerta(g, fragmento, orden=None):
    for _ in range(60):
        presentes = g.alertas if orden is None else g.alertas[orden:]
        if any(fragmento in a for a in presentes):
            return True
        g.p.wait_for_timeout(500)
    return False


def abrir_pin(g):
    p = g.p
    try:
        p.locator("#modalPin.open").wait_for(timeout=3000)
    except Exception:
        p.locator("button.btn-user").click()
        p.locator("#modalPin.open").wait_for(timeout=15000)


def ingresar_pin(g):
    p = g.p
    for digito in CEDULA:
        p.locator(f'.keypad-btn:text-is("{digito}")').click()
        p.wait_for_timeout(420)
    p.locator('.keypad-btn.action[onclick="confirmarPin()"]').click()
    p.wait_for_function(
        "document.getElementById('txtMesonero').textContent.includes('Mesonero E2E')",
        timeout=15000)
    p.locator(".mesa-card").first.wait_for(timeout=15000)


def seleccionar_mesa_libre(g):
    p = g.p
    libre = p.locator(".mesa-card.libre").first
    (libre if libre.count() > 0 else p.locator(".mesa-card").first).click()
    p.wait_for_timeout(1000)
    if p.locator("#modalMesaOcupada.open").count() > 0:
        p.get_by_role("button", name="Añadir Ronda").click()
        p.wait_for_timeout(1000)


def agregar_plato(g, nombre):
    p = g.p
    p.locator("#txtBuscar").fill(nombre)
    tarjeta = p.locator(".plato-card", has_text=nombre).first
    tarjeta.wait_for(timeout=15000)
    tarjeta.scroll_into_view_if_needed()
    tarjeta.locator(".btn-add").click()
    p.wait_for_timeout(600)
    p.locator("#txtBuscar").fill("")
    p.wait_for_timeout(500)


def abrir_ronda(g):
    p = g.p
    p.get_by_role("button", name="Ver Ronda").click()
    p.locator("#modalCarrito.open").wait_for(timeout=15000)
    p.wait_for_timeout(800)


def linea(g, indice):
    loc = g.p.locator(f'[data-item-id="{IDS["plato"]}"]').nth(indice)
    loc.wait_for(timeout=15000)
    return loc


def elegir_variante(g, indice, nombre_opcion):
    loc = linea(g, indice)
    chip = loc.locator(".variantes-wrap .chip[data-opcion-id]", has_text=nombre_opcion).first
    chip.wait_for(timeout=15000)
    chip.scroll_into_view_if_needed()
    chip.click()
    g.p.wait_for_timeout(600)


def verificar_por_api(g):
    token = IDS["token"]
    mesa = g.p.evaluate("state.mesaSeleccionada")
    sala = g.p.evaluate("state.salaActual && state.salaActual.id")
    status, mesas = http("GET", f"/api/v1/mesas?idSala={sala}", token=token)
    assert status == 200, f"listar mesas FALLO {status} {mesas}"
    ids_pedido = [m.get("idPedidoPendiente") or m.get("id_pedido")
                  for m in (mesas if isinstance(mesas, list) else [])
                  if (m.get("numMesa") or m.get("num_mesa")) == mesa]
    assert ids_pedido and ids_pedido[0], f"mesa {mesa} sin pedido pendiente: {mesas}"
    status, comandas = http("GET", f"/api/v1/pedidos/{ids_pedido[0]}/comandas", token=token)
    assert status == 200, f"listar comandas FALLO {status} {comandas}"
    assert comandas, "la comanda enviada no aparece en la API"
    ultima = comandas[-1]
    movimientos = ultima.get("movimientos") or ultima.get("items") or []
    del_plato = [m for m in movimientos if m.get("nombre") == NOMBRE_PLATO]
    textos = [str(m.get("variantes") or "") for m in del_plato]
    assert len(del_plato) >= 2, f"se esperaban >=2 lineas del plato en cocina: {movimientos}"
    assert any(OPCION_A in t for t in textos), f"falta la variante {OPCION_A}: {textos}"
    assert any(OPCION_B in t for t in textos), f"falta la variante {OPCION_B}: {textos}"
    print(f"API_CHECK_OK lineas={len(del_plato)} variantes={textos}", flush=True)


def main():
    preparar_por_api()
    from playwright.sync_api import sync_playwright
    os.makedirs(RAW, exist_ok=True)
    with sync_playwright() as pw:
        try:
            navegador = pw.chromium.launch()
        except Exception:
            navegador = pw.chromium.launch(channel="chrome")
        contexto = navegador.new_context(
            viewport={"width": 1920, "height": 1080},
            record_video_dir=RAW,
            record_video_size={"width": 1920, "height": 1080},
            locale="es-ES", timezone_id="UTC")
        pagina = contexto.new_page()
        g = Grabador(pagina)
        pagina.on("dialog", lambda d: (g.alertas.append(d.message), d.accept()))
        pagina.goto(BASE + "/", wait_until="domcontentloaded", timeout=30000)
        pagina.wait_for_timeout(1200)

        abrir_pin(g)
        g.paso("La comandera del mesonero",
               "Ahora, en la comandera, ingrese con su PIN y elija una mesa libre.")
        ingresar_pin(g)
        seleccionar_mesa_libre(g)

        g.paso("Busque el plato recién creado",
               "Busque el plato por nombre y agréguelo con el botón más.")
        agregar_plato(g, NOMBRE_PLATO)

        g.paso("Abra Ver Ronda y elija la variante",
               "Abra Ver Ronda y pulse el chip Personal, del grupo Tamaño.")
        abrir_ronda(g)
        elegir_variante(g, 0, OPCION_A)

        g.paso("El mismo plato, otra variante",
               "Pulse Otra variante: se crea una segunda línea del mismo plato. Ahora elija Familiar en esa segunda línea.")
        linea(g, 0).get_by_role("button", name="Otra variante").click()
        pagina.wait_for_timeout(800)
        elegir_variante(g, 1, OPCION_B)

        g.paso("Dos líneas, dos variantes",
               "La ronda muestra dos líneas del mismo plato: una Personal y una Familiar. Cada línea lleva su variante.")
        estado = pagina.evaluate(
            "state.carrito.filter(i => i.id === %d).map(i => ({cantidad: i.cantidad,"
            " idsVariantes: i.idsVariantes}))" % IDS["plato"])
        assert len(estado) == 2, f"el carrito no tiene 2 líneas del plato: {estado}"
        assert estado[0]["idsVariantes"] and estado[1]["idsVariantes"] \
            and estado[0]["idsVariantes"] != estado[1]["idsVariantes"], \
            f"las líneas no tienen variantes distintas: {estado}"
        print("CARRITO_CHECK_OK", estado, flush=True)
        pagina.wait_for_timeout(900)

        g.paso("Confirme y despache a cocina",
               "Pulse Confirmar y Despachar a Cocina. Cada línea sale con su variante en la comanda.")
        orden = len(g.alertas)
        pagina.get_by_role("button", name="Confirmar y Despachar a Cocina").click()
        assert esperar_alerta(g, "enviada a cocina", orden), f"sin alerta de envío: {g.alertas}"
        pagina.locator("#modalCarrito.open").wait_for(state="hidden", timeout=15000)

        g.paso("Comanda enviada con dos variantes",
               "La comanda llegó a cocina con el mismo plato en dos líneas, cada una con su variante.")
        verificar_por_api(g)

        pagina.wait_for_timeout(1200)
        g.guardar(RAW)
        contexto.close()
        navegador.close()

    webm = None
    for nombre in os.listdir(RAW):
        if nombre.endswith(".webm"):
            webm = os.path.join(RAW, nombre)
    assert webm, "Playwright no produjo video"
    destino = os.path.join(RAW, "video.webm")
    if webm != destino:
        os.replace(webm, destino)
    print(f"VIDEO_V1_ACTO2_OK: {destino} pasos={len(g.pasos)}", flush=True)


if __name__ == "__main__":
    main()
