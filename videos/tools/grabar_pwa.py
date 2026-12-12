#!/usr/bin/env python3
"""Grabador de la serie de mesonero (M1-M6) del tutorial en video.

Graba la comandera PWA real (backend demo) con Playwright/Chromium a
1920x1080 y registra los pasos narrados (titulo en pantalla + frase de
narracion + instante) en pasos.json para la postproduccion (TTS, mezcla
y subtitulos). Reutiliza los selectores validados por el E2E de tablet
(test/tablet/mesero_pwa_e2e.py); la siembra inicial es el fixture
BD-test.sql y el alta del mesonero/grupo de variantes va por la API
publica con token admin (nunca aparece en pantalla).

Uso:
  RESTAURANTE_API_URL=http://127.0.0.1:PUERTO python3 grabar_pwa.py M1 M4
Salida (crudo): $VIDEO_RAW_DIR/<EP>/video.webm y pasos.json
"""
import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
import wave

BASE = os.environ["RESTAURANTE_API_URL"].rstrip("/")
RAW = os.environ.get("VIDEO_RAW_DIR", "/tmp/kilo/video-raw")
CEDULA = "12345678"
PLATO_CON = "E2ESEED-POLLO"
PLATO_SIN = "E2ESEED-USD-EXE-01"
INDICACION = "Término medio"

IDS = {}

_dur_cache = {}


def duracion_narracion(texto):
    """Duracion (s) de la frase narrada con el mismo TTS de la
    postproduccion (espeak es-la a 152 ppm): el paso espera esa
    duracion + margen antes de la accion siguiente, para que la voz
    nunca se solape con el paso siguiente."""
    if texto in _dur_cache:
        return _dur_cache[texto]
    ruta = os.path.join(tempfile.gettempdir(), f"video-tts-{abs(hash(texto))}.wav")
    subprocess.run(["espeak", "-v", "es-la", "-s", "152", "-w", ruta, texto],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    with wave.open(ruta, "rb") as w:
        dur = w.getnframes() / float(w.getframerate())
    _dur_cache[texto] = dur
    return dur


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
    status, platos = http("GET", "/api/v1/platos", token=token)
    assert status == 200, f"listar platos FALLO {status}"
    lista = platos if isinstance(platos, list) else platos.get("platos", [])
    por = {p.get("nombre"): p.get("id") for p in lista}
    IDS["con"] = por[PLATO_CON]
    IDS["sin"] = por[PLATO_SIN]
    # Tolerante a re-grabaciones sobre la misma BD demo: si ya existe, se sigue.
    http("POST", "/api/v1/mesoneros", {
        "nombreCompleto": "Mesonero E2E Tablet", "cedula": CEDULA,
        "telefono": "", "activo": True}, token=token)
    status, grupo = http("POST", "/api/v1/grupos-variantes", {
        "id": None, "idPlato": IDS["con"], "nombre": "Termino E2E",
        "seleccion": "UNICA", "orden": 1, "activo": True}, token=token)
    if isinstance(grupo, dict) and grupo.get("id"):
        http("POST", "/api/v1/opciones-variantes", {
            "id": None, "idGrupo": grupo["id"], "nombre": "Termino medio E2E",
            "orden": 1, "activo": True}, token=token)
    print("PREPARAR_OK ids:", IDS, flush=True)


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
    def __init__(self, pagina, codigo, titulo_ep):
        self.p = pagina
        self.codigo = codigo
        self.titulo_ep = titulo_ep
        self.t0 = time.monotonic()
        self.pasos = []
        self.alertas = []

    def paso(self, titulo_corto, narracion, espera_ms=1100):
        t = round(time.monotonic() - self.t0, 2)
        texto = f"{self.codigo} · {self.titulo_ep} — {titulo_corto}"
        try:
            self.p.evaluate(BANNER_JS, texto)
        except Exception:
            pass
        self.pasos.append({"t": t, "titulo": titulo_corto, "narracion": narracion})
        print(f"[{self.codigo}] t={t}s {titulo_corto}", flush=True)
        espera = max(espera_ms, int((duracion_narracion(narracion) + 0.6) * 1000))
        self.p.wait_for_timeout(espera)

    def guardar(self, carpeta):
        os.makedirs(carpeta, exist_ok=True)
        with open(os.path.join(carpeta, "pasos.json"), "w", encoding="utf-8") as f:
            json.dump({"codigo": self.codigo, "titulo": self.titulo_ep,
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


def ingresar_pin(g, narrar=True):
    p = g.p
    for digito in CEDULA:
        p.locator(f'.keypad-btn:text-is("{digito}")').click()
        p.wait_for_timeout(420)
    p.locator('.keypad-btn.action[onclick="confirmarPin()"]').click()
    p.wait_for_function(
        "document.getElementById('txtMesonero').textContent.includes('Mesonero E2E')",
        timeout=15000)
    p.locator(".mesa-card").first.wait_for(timeout=15000)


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


def seleccionar_mesa_libre(g):
    p = g.p
    libre = p.locator(".mesa-card.libre").first
    (libre if libre.count() > 0 else p.locator(".mesa-card").first).click()
    p.wait_for_timeout(1000)
    # Si la mesa ya estaba ocupada (re-grabacion sobre la misma BD), el
    # sistema abre el modal de cuenta: se entra por "Añadir Ronda".
    if p.locator("#modalMesaOcupada.open").count() > 0:
        p.get_by_role("button", name="Añadir Ronda").click()
        p.wait_for_timeout(1000)


def ep_m1(g):
    p = g.p
    g.paso("Ingreso con PIN y selección de mesa",
           "Bienvenido. En este video usted ingresa con su PIN y elige una mesa.", 1600)
    abrir_pin(g)
    g.paso("El PIN es su número de cédula",
           "Pulse su número de cédula en el teclado numérico. Ese número es su PIN.", 1400)
    ingresar_pin(g)
    g.paso("Mapa de mesas",
           "El sistema muestra las mesas. El color indica el estado de cada mesa.", 1600)
    g.paso("Mesa libre, ocupada y pre-cuenta",
           "Verde es libre. Rojo es ocupada. Azul indica pre-cuenta pedida.", 1600)
    seleccionar_mesa_libre(g)
    g.paso("Mesa seleccionada",
           "Pulse una mesa libre para atenderla. Ya puede agregar platos.", 1800)


def ep_m2(g):
    p = g.p
    abrir_pin(g)
    ingresar_pin(g)
    seleccionar_mesa_libre(g)
    g.paso("Armar una comanda",
           "En este video usted arma una comanda: busca platos y ajusta cantidades.", 1500)
    g.paso("Busque el plato por nombre",
           f"Escriba el nombre del plato en el buscador. Por ejemplo, {PLATO_CON}.", 1300)
    agregar_plato(g, PLATO_CON)
    g.paso("Agregue el plato con el botón más",
           "Pulse el botón más para agregar el plato a la ronda.", 1200)
    agregar_plato(g, PLATO_SIN)
    g.paso("Agregue un segundo plato",
           "Repita la búsqueda para agregar otro plato a la misma ronda.", 1200)
    abrir_ronda(g)
    g.paso("Ver Ronda muestra la comanda en curso",
           "Pulse Ver Ronda. Aquí ve los ítems, las cantidades y el total.", 1600)
    item = p.locator(f'[data-item-id="{IDS["con"]}"]')
    item.get_by_role("button", name="+", exact=True).click()
    p.wait_for_timeout(700)
    g.paso("Ajuste la cantidad con más y menos",
           "Use más y menos para ajustar la cantidad de cada ítem.", 1500)
    item.get_by_role("button", name="-", exact=True).click()
    p.wait_for_timeout(700)
    g.paso("Cantidad corregida",
           "Si la cantidad llega a cero, el ítem sale de la ronda.", 1700)


def ep_m3(g):
    p = g.p
    abrir_pin(g)
    ingresar_pin(g)
    seleccionar_mesa_libre(g)
    agregar_plato(g, PLATO_CON)
    abrir_ronda(g)
    g.paso("Indicaciones y variantes del plato",
           "En este video usted marca la indicación y la variante de un plato.", 1500)
    item = p.locator(f'[data-item-id="{IDS["con"]}"]')
    g.paso("Indicación de cocina (chip)",
           "Pulse el chip de indicación. Por ejemplo: Término medio.", 1600)
    item.locator(f'[data-indicacion="{INDICACION}"]').first.click()
    p.wait_for_timeout(700)
    g.paso("Variante del plato (chip)",
           "Pulse el chip de la variante elegida por el cliente.", 1600)
    chip = item.locator(".variantes-wrap .chip[data-opcion-id]").first
    chip.wait_for(timeout=15000)
    chip.scroll_into_view_if_needed()
    chip.click()
    p.wait_for_function(
        "document.querySelectorAll('.variantes-wrap .chip.active').length >= 1",
        timeout=15000)
    p.wait_for_timeout(700)
    g.paso("Resumen: la indicación y la variante viajan a cocina",
           "La comanda impresa muestra la indicación y la variante del plato.", 1900)


def ep_m4(g):
    p = g.p
    abrir_pin(g)
    ingresar_pin(g)
    seleccionar_mesa_libre(g)
    g.paso("Enviar la comanda a cocina",
           "En este video usted envía la ronda a cocina, ítem por ítem.", 1500)
    agregar_plato(g, PLATO_CON)
    agregar_plato(g, PLATO_SIN)
    abrir_ronda(g)
    g.paso("Revise la ronda antes de despachar",
           "Pulse Ver Ronda y revise los ítems. Cada ítem tiene su interruptor de cocina.", 1700)
    item_sin = p.locator(f'[data-item-id="{IDS["sin"]}"]')
    chk = item_sin.locator('input[type="checkbox"]').first
    assert chk.is_checked(), "el ítem debía nacer marcado para cocina"
    g.paso("Desmarque «Enviar a cocina» en el ítem que no va a cocina",
           "Este plato no lleva preparación de cocina. Desmarque su interruptor.", 1800)
    chk.uncheck()
    p.wait_for_timeout(800)
    g.paso("El globo de impresión queda activado",
           "Deje activado el globo de imprimir comanda. Solo salen los ítems marcados.", 1700)
    g.paso("Confirme y despache",
           "Pulse Confirmar y Despachar a Cocina.", 1400)
    orden = len(g.alertas)
    p.get_by_role("button", name="Confirmar y Despachar a Cocina").click()
    assert esperar_alerta(g, "enviada a cocina", orden), f"sin alerta de envío: {g.alertas}"
    p.locator("#modalCarrito.open").wait_for(state="hidden", timeout=15000)
    g.paso("Comanda enviada",
           "La comanda ya está en cocina. El ítem sin cocina no sale en la comanda impresa.", 1800)
    g.paso("Lo no enviado sigue en la cuenta",
           "Importante: ese ítem sí entra en la cuenta de la mesa y descuenta stock.", 1900)


def ep_m5(g):
    p = g.p
    abrir_pin(g)
    ingresar_pin(g)
    g.paso("Comandas ya enviadas: reimprimir y reenviar",
           "En este video usted recupera una comanda ya enviada, sin duplicarla.", 1600)
    p.locator(".mesa-card").first.click()
    p.locator("#modalMesaOcupada.open").wait_for(timeout=15000)
    p.get_by_role("button", name="Añadir Ronda").click()
    p.wait_for_timeout(1000)
    abrir_ronda(g)
    p.wait_for_function(
        f"document.getElementById('comandasEnviadas').textContent.includes('{PLATO_CON}')",
        timeout=15000)
    g.paso("Lista de comandas enviadas de la mesa",
           "La ronda muestra las comandas ya enviadas, con su número de marcha.", 1700)
    g.paso("Reimprimir: solo vuelve a salir el papel",
           "Pulse Reimprimir. Sale otra vez la misma comanda. La cuenta no cambia.", 1800)
    orden = len(g.alertas)
    p.locator('[data-acc-comanda="reimprimir"][data-secuencia="1"]').first.click()
    assert esperar_alerta(g, "reimpresa", orden), f"sin alerta de reimpresión: {g.alertas}"
    p.wait_for_timeout(900)
    g.paso("Reenviar: cocina recibe la comanda como nueva",
           "Pulse Reenviar a cocina. Cocina recibe la comanda como marcha nueva.", 1800)
    orden = len(g.alertas)
    p.locator('[data-acc-comanda="reenviar"][data-secuencia="1"]').first.click()
    assert esperar_alerta(g, "reenviada a cocina como", orden), f"sin alerta de reenvío: {g.alertas}"
    p.wait_for_timeout(900)
    g.paso("El segundo reenvío no duplica",
           "Si intenta reenviar otra vez, el sistema avisa que ya se reenvió. No duplica.", 2000)
    orden = len(g.alertas)
    p.locator('[data-acc-comanda="reenviar"][data-secuencia="1"]').first.click()
    assert esperar_alerta(g, "ya fue reenviada", orden), f"sin alerta anti-duplicado: {g.alertas}"
    p.wait_for_timeout(900)
    g.paso("Resumen anti-duplicado",
           "Reimprimir es solo papel. Reenviar crea una comanda nueva una sola vez.", 1900)


def ep_m6(g):
    p = g.p
    abrir_pin(g)
    ingresar_pin(g)
    g.paso("Mesa ocupada y pre-cuenta",
           "En este video usted ve una mesa ocupada y pide su pre-cuenta.", 1500)
    p.locator(".mesa-card").first.click()
    p.locator("#modalMesaOcupada.open").wait_for(timeout=15000)
    p.wait_for_timeout(1200)
    g.paso("La mesa ocupada muestra su cuenta",
           "Al pulsar una mesa ocupada, el sistema muestra la cuenta acumulada.", 1800)
    g.paso("Pedir Pre-cuenta es solo informativo",
           "Pulse Pedir Pre-cuenta. La comanda no se cobra aquí.", 1700)
    orden = len(g.alertas)
    p.get_by_role("button", name="Pedir Pre-cuenta").click()
    assert esperar_alerta(g, "Caja", orden), f"sin aviso de pre-cuenta: {g.alertas}"
    p.wait_for_timeout(900)
    g.paso("El cobro fiscal se hace en la caja",
           "Escuche el aviso: la pre-cuenta y el cobro fiscal se emiten desde Caja.", 1900)
    p.locator(".mesa-card").first.click()
    p.locator("#modalMesaOcupada.open").wait_for(timeout=15000)
    p.wait_for_timeout(800)
    g.paso("Añadir una ronda nueva a la misma mesa",
           "Pulse Añadir Ronda para seguir tomando el pedido en la misma mesa.", 1700)
    p.get_by_role("button", name="Añadir Ronda").click()
    p.wait_for_timeout(1000)
    agregar_plato(g, PLATO_CON)
    abrir_ronda(g)
    g.paso("Segunda ronda lista para enviar",
           "La nueva ronda queda en Ver Ronda, lista para despachar a cocina.", 1900)


EPISODIOS = {
    "M1": ("Ingreso con PIN y selección de mesa", ep_m1),
    "M2": ("Armar una comanda", ep_m2),
    "M3": ("Indicaciones y variantes", ep_m3),
    "M4": ("Enviar a cocina", ep_m4),
    "M5": ("Comandas enviadas: reimprimir y reenviar", ep_m5),
    "M6": ("Mesa ocupada y pre-cuenta", ep_m6),
}


def grabar_episodio(pw, codigo):
    titulo, funcion = EPISODIOS[codigo]
    salida = os.path.join(RAW, codigo)
    os.makedirs(salida, exist_ok=True)
    try:
        navegador = pw.chromium.launch()
    except Exception:
        navegador = pw.chromium.launch(channel="chrome")
    contexto = navegador.new_context(
        viewport={"width": 1920, "height": 1080},
        record_video_dir=salida,
        record_video_size={"width": 1920, "height": 1080},
        locale="es-ES", timezone_id="UTC")
    pagina = contexto.new_page()
    g = Grabador(pagina, codigo, titulo)
    pagina.on("dialog", lambda d: (g.alertas.append(d.message), d.accept()))
    pagina.goto(BASE + "/", wait_until="domcontentloaded", timeout=30000)
    pagina.wait_for_timeout(1200)
    funcion(g)
    pagina.wait_for_timeout(1500)
    g.guardar(salida)
    contexto.close()
    navegador.close()
    webm = None
    for nombre in os.listdir(salida):
        if nombre.endswith(".webm"):
            webm = os.path.join(salida, nombre)
    assert webm, f"Playwright no produjo video para {codigo}"
    destino = os.path.join(salida, "video.webm")
    if webm != destino:
        os.replace(webm, destino)
    print(f"VIDEO_{codigo}_OK: {destino} pasos={len(g.pasos)}", flush=True)


def main():
    codigos = [c.upper() for c in sys.argv[1:]] or list(EPISODIOS)
    for c in codigos:
        assert c in EPISODIOS, f"episodio desconocido: {c}"
    preparar_por_api()
    from playwright.sync_api import sync_playwright
    with sync_playwright() as pw:
        for codigo in codigos:
            grabar_episodio(pw, codigo)
    print("GRABACION_PWA_OK", flush=True)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"GRABACION_PWA_FALLO: {type(exc).__name__}: {exc}", flush=True)
        raise
