#!/usr/bin/env python3
"""E2E tablet/mesonero contra la PWA del backend (Playwright, solo UI).

Flujo cubierto (sin tocar BD ni DAOs; la siembra previa es el fixture
BD-test.sql y el alta del mesonero/grupo de variantes va por la API pública
con token admin, igual que lo haría la estación de caja):

  1. Login PIN de mesonero en el keypad de la comandera (cédula como código).
  2. Selección de mesa libre y agregado de dos platos del catálogo.
  3. En la ronda: chip de indicación N1 y chip de variante N2 en el plato
     con cocina; desmarcar "Enviar a cocina" en el segundo plato.
  4. Confirmar despacho y verificar por la API/pantalla que la comanda
     enviada contiene solo el plato con cocina (con su indicación y variante).
  5. Reimprimir desde la vista de comandas enviadas: confirma el reenvío
     del incremento persistido de la ronda #1 sin crear una comanda nueva.
  6. Reenviar a cocina: la primera vez crea la marcha #2; la segunda es
     repetida y no duplica en cocina.

Marcador de éxito: TABLET_MESONERO_E2E_OK. Fallo: TABLET_MESONERO_E2E_FALLO(fase=N).
Requiere RESTAURANTE_API_URL (backend Javalin) ya levantado por el wrapper.
"""
import json
import os
import sys
import urllib.request
import urllib.error

BASE = os.environ["RESTAURANTE_API_URL"].rstrip("/")
CEDULA = "12345678"
PIN_MESONERO = "951753"
NOMBRE_PLATO_CON_COCINA = "E2ESEED-POLLO"
NOMBRE_PLATO_SIN_COCINA = "E2ESEED-USD-EXE-01"
NOMBRE_MESONERO = "Mesonero E2E Tablet"
NOMBRE_GRUPO = "Termino E2E"
NOMBRE_OPCION = "Termino medio E2E"
INDICACION = "Término medio"

fase = 0
alertas = []


def fallar(mensaje):
    print(f"TABLET_MESONERO_E2E_FALLO(fase={fase}): {mensaje}", flush=True)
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
    global fase
    fase = 1
    status, login = http("POST", "/api/v1/auth/login",
                         {"identificador": "admin", "clave": "E2EBootstrap2026X"})
    exigir(status == 200 and login.get("token"),
           f"login admin fallo: HTTP {status} {login}")
    token = login["token"]

    status, platos = http("GET", "/api/v1/platos", token=token)
    exigir(status == 200, f"listar platos fallo: HTTP {status} {platos}")
    lista = platos if isinstance(platos, list) else platos.get("platos", [])
    por_nombre = {p.get("nombre"): p.get("id") for p in lista}
    exigir(NOMBRE_PLATO_CON_COCINA in por_nombre,
           f"plato con cocina no esta en el catalogo: {sorted(por_nombre)[:5]}")
    id_con_cocina = por_nombre[NOMBRE_PLATO_CON_COCINA]
    exigir(NOMBRE_PLATO_SIN_COCINA in por_nombre,
           "plato sin cocina no esta en el catalogo")
    id_sin_cocina = por_nombre[NOMBRE_PLATO_SIN_COCINA]

    status, mesonero = http("POST", "/api/v1/mesoneros", {
        "nombreCompleto": NOMBRE_MESONERO, "cedula": CEDULA,
        "telefono": "", "activo": True, "pin": PIN_MESONERO}, token=token)
    exigir(status in (200, 201) and mesonero.get("ok") is not False,
           f"crear mesonero fallo: HTTP {status} {mesonero}")

    status, grupo = http("POST", "/api/v1/grupos-variantes", {
        "id": None, "idPlato": id_con_cocina, "nombre": NOMBRE_GRUPO,
        "seleccion": "UNICA", "orden": 1, "activo": True}, token=token)
    exigir(status in (200, 201) and isinstance(grupo, dict) and grupo.get("id"),
           f"crear grupo de variantes fallo: HTTP {status} {grupo}")
    status, opcion = http("POST", "/api/v1/opciones-variantes", {
        "id": None, "idGrupo": grupo["id"], "nombre": NOMBRE_OPCION,
        "orden": 1, "activo": True}, token=token)
    exigir(status in (200, 201) and isinstance(opcion, dict) and opcion.get("id"),
           f"crear opcion de variante fallo: HTTP {status} {opcion}")
    return token, id_con_cocina, id_sin_cocina


def comandas_de_mesa1(token):
    status, salas = http("GET", "/api/v1/salas", token=token)
    exigir(status == 200, f"listar salas fallo: HTTP {status}")
    id_sala = salas[0]["id"] if isinstance(salas, list) and salas else 1
    status, mesas = http("GET", f"/api/v1/mesas?idSala={id_sala}", token=token)
    exigir(status == 200, f"listar mesas fallo: HTTP {status} {mesas}")
    for m in mesas if isinstance(mesas, list) else []:
        if (m.get("numMesa") or m.get("num_mesa")) == 1:
            id_pedido = m.get("idPedidoPendiente") or m.get("id_pedido")
            if id_pedido:
                status, comandas = http("GET", f"/api/v1/pedidos/{id_pedido}/comandas",
                                        token=token)
                exigir(status == 200,
                       f"listar comandas fallo: HTTP {status} {comandas}")
                if isinstance(comandas, dict):
                    return comandas.get("comandas", [])
                return comandas
    return []


def esperar_notificacion(pagina, fragmento, intentos=60):
    # Soporta tanto alert() heredado como toast no bloqueante (#pwaToast).
    for _ in range(intentos):
        if any(fragmento in a for a in alertas):
            return True
        try:
            toast = pagina.locator("#pwaToast").text_content(timeout=500) or ""
            if fragmento in toast:
                return True
        except Exception:
            pass
        pagina.wait_for_timeout(500)
    return any(fragmento in a for a in alertas)


def verificar_sin_clipping(pagina, viewports=((320, 640), (390, 844), (768, 1024), (900, 600), (1024, 600), (1280, 800))):
    """Valida geométricamente cero recorte horizontal dinámico en 6 viewports con estrés de nombres."""
    pagina.evaluate("""() => {
      const catWrap = document.getElementById('catChips');
      if (catWrap) {
        ['Bebidas', 'Entradas', 'Parrilla', 'Postres', 'Cafetería', 'Cocteles y Mocktails',
         'Comida Vegana', 'Desayunos Especiales de la Casa', 'Hamburguesas', 'Parrillas', 'Pizzas'].forEach(n => {
          const b = document.createElement('button');
          b.className = 'cat-chip';
          b.dataset.e2eStress = '1';
          b.textContent = n;
          catWrap.appendChild(b);
        });
      }
      const frecWrap = document.getElementById('frecuentesWrap');
      if (frecWrap) {
        frecWrap.dataset.e2ePrevDisplay = frecWrap.style.display;
        frecWrap.style.display = 'flex';
        ['CAFE CON LECHE $5.00', 'AREPA REINA PEPIADA $12.00', 'PARRILLA MIXTA FAMILIAR $55.00',
         'POLLO ASADO CON PAPAS FRITAS $45.00', 'TORTA DE CHOCOLATE $9.50', 'QUESILLO $6.00'].forEach(n => {
          const b = document.createElement('button');
          b.className = 'frecuente-pill';
          b.dataset.e2eStress = '1';
          b.textContent = '⚡ ' + n;
          frecWrap.appendChild(b);
        });
      }
    }""")
    try:
        for ancho, alto in viewports:
            pagina.set_viewport_size({"width": ancho, "height": alto})
            pagina.wait_for_timeout(120)
            problemas = pagina.evaluate("""() => {
              const errs = [];
              if (document.documentElement.scrollWidth > document.documentElement.clientWidth + 1) {
                errs.push(`document overflow ${document.documentElement.scrollWidth}>${document.documentElement.clientWidth}`);
              }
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
                    errs.push(`${sel} hijo '${(ch.textContent||'').trim()}' fuera de bounds (${r.left.toFixed(1)}..${r.right.toFixed(1)} vs ${pr.left.toFixed(1)}..${pr.right.toFixed(1)})`);
                  }
                }
              }
              return errs;
            }""")
            exigir(not problemas, f"clipping detectado en {ancho}x{alto}: {problemas}")
    finally:
        pagina.evaluate("""() => {
          document.querySelectorAll('[data-e2e-stress="1"]').forEach(el => el.remove());
          const frecWrap = document.getElementById('frecuentesWrap');
          if (frecWrap && 'e2ePrevDisplay' in frecWrap.dataset) {
            frecWrap.style.display = frecWrap.dataset.e2ePrevDisplay;
            delete frecWrap.dataset.e2ePrevDisplay;
          }
        }""")
    print("TABLET_SIN_CLIPPING_OK: 6 viewports (320x640..1280x800) sin recorte horizontal", flush=True)


def main():
    global fase
    token, id_con_cocina, id_sin_cocina = preparar_por_api()

    from playwright.sync_api import sync_playwright

    fase = 2
    with sync_playwright() as pw:
        try:
            navegador = pw.chromium.launch()
        except Exception:
            navegador = pw.chromium.launch(channel="chrome")
        contexto = navegador.new_context(
            viewport={"width": 1280, "height": 800},
            service_workers="block",
        )
        pagina = contexto.new_page()
        # Deshabilitar caché HTTP del navegador vía CDP (pruebas siempre contra red fresca).
        try:
            cdp = contexto.new_cdp_session(pagina)
            cdp.send("Network.enable")
            cdp.send("Network.setCacheDisabled", {"cacheDisabled": True})
        except Exception:
            pass
        pagina.on("dialog", lambda d: (alertas.append(d.message), d.accept()))
        errores_consola = []
        pagina.on("pageerror", lambda e: errores_consola.append(str(e)))
        pagina.on("console", lambda m: errores_consola.append(m.text) if m.type == "error" else None)

        # Inyectar fallo offline 503 en la PRIMERA consulta de variantes del plato con cocina
        # para verificar que no se envenena variantesCache y aparece el botón Reintentar.
        fallo_var = {"activo": True, "hits": 0}
        patron_var = f"**/api/v1/platos/{id_con_cocina}/variantes"
        def interceptar_variantes(route):
            if fallo_var["activo"]:
                fallo_var["hits"] += 1
                route.fulfill(
                    status=503,
                    content_type="application/json",
                    body='{"ok":false,"error":"Sin conexión Wi-Fi","offline":true}',
                )
            else:
                route.continue_()
        pagina.route(patron_var, interceptar_variantes)

        pagina.goto(BASE + "/", wait_until="domcontentloaded", timeout=30000)
        # Sin sesión de mesonero la PWA abre el PIN pad al cargar; solo se pulsa
        # el botón de usuario si el modal aún no está abierto.
        try:
            pagina.locator("#modalPin.open").wait_for(timeout=3000)
        except Exception:
            pagina.locator("button.btn-user").click()
            pagina.locator("#modalPin.open").wait_for(timeout=15000)
        for digito in PIN_MESONERO:
            pagina.locator(f".keypad-btn:text-is(\"{digito}\")").click()
        pagina.locator('.keypad-btn.action[onclick="confirmarPin()"]').click()
        pagina.wait_for_function(
            "document.getElementById('txtMesonero').textContent.includes('Mesonero E2E')",
            timeout=15000)
        pagina.locator(".mesa-card").first.wait_for(timeout=15000)

        fase = 3
        verificar_sin_clipping(pagina)
        pagina.set_viewport_size({"width": 1280, "height": 800})
        libre = pagina.locator(".mesa-card.libre").first
        if libre.count() > 0:
            libre.click()
        else:
            pagina.locator(".mesa-card").first.click()

        fase = 3
        frecuentes = pagina.locator("#frecuentesWrap")
        pagina.wait_for_function("document.getElementById('frecuentesWrap').style.display === 'flex'", timeout=15000)
        pagina.locator(".cat-chip", has_text="E2ESEED-CAT").click()
        pagina.wait_for_function("document.getElementById('frecuentesWrap').style.display === 'none'", timeout=5000)
        exigir(frecuentes.locator(".frecuente-pill").count() == 0,
               "una categoría sin frecuencias no debe conservar platos frecuentes globales")
        pagina.locator(".cat-chip", has_text="Todos").click()
        pagina.wait_for_function("document.getElementById('frecuentesWrap').style.display === 'flex'", timeout=5000)

        def agregar(nombre_plato):
            pagina.locator("#txtBuscar").fill(nombre_plato)
            tarjeta = pagina.locator(".plato-card", has_text=nombre_plato).first
            tarjeta.wait_for(timeout=15000)
            tarjeta.locator(".btn-add").click()
            pagina.locator("#txtBuscar").fill("")

        fase = 4
        agregar(NOMBRE_PLATO_CON_COCINA)
        agregar(NOMBRE_PLATO_SIN_COCINA)
        pagina.get_by_role("button", name="Ver Ronda").click()
        pagina.locator("#modalCarrito.open").wait_for(timeout=15000)
        pagina.locator(f'[data-item-id="{id_con_cocina}"]').wait_for(timeout=15000)
        pagina.locator(f'[data-item-id="{id_sin_cocina}"]').wait_for(timeout=15000)

        fase = 5
        item_con = pagina.locator(f'[data-item-id="{id_con_cocina}"]')
        # Mientras la red falla con 503 offline, debe aparecer Reintentar y NO cachear []
        btn_reintentar = item_con.get_by_role("button", name="Reintentar")
        btn_reintentar.wait_for(timeout=15000)
        exigir(fallo_var["hits"] >= 1, "no se disparo la simulacion 503 de variantes")
        fallo_var["activo"] = False
        btn_reintentar.click()
        chip_variante = item_con.locator(".variantes-wrap .chip[data-opcion-id]").first
        chip_variante.wait_for(timeout=15000)
        chip_variante.click()
        pagina.wait_for_function(
            "document.querySelectorAll('.variantes-wrap .chip.active').length >= 1",
            timeout=15000)
        pagina.unroute(patron_var)
        print("TABLET_VARIANTES_RETRY_OK: 503 offline no enveneno cache y Reintentar cargo chips", flush=True)
        # Ingresar instrucción de cocina (chips N1 globales ya no se muestran por defecto)
        nota_input = item_con.locator('input[placeholder="Instrucción de cocina..."]').first
        nota_input.fill(INDICACION)

        fase = 6
        item_sin = pagina.locator(f'[data-item-id="{id_sin_cocina}"]')
        checkbox = item_sin.locator('input[type="checkbox"]').first
        exigir(checkbox.is_checked(), "el segundo item debia nacer marcado para cocina")
        checkbox.uncheck()

        fase = 7
        pagina.get_by_role("button", name="Confirmar y Despachar a Cocina").click()
        if not esperar_notificacion(pagina, "enviada a cocina"):
            try:
                diag = pagina.evaluate(
                    "({mesa: state.mesaSeleccionada, items: state.carrito.length,"
                    " modal: document.getElementById('modalCarrito').className,"
                    " sinCocina: state.carrito.map(i => i.enviarCocina)})")
            except Exception as exc_diag:
                diag = f"diagError={exc_diag}"
            fallar(f"no llego la alerta de comanda enviada: alertas={alertas} "
                   f"diag={diag} erroresConsola={errores_consola[:3]}")
        pagina.locator("#modalCarrito.open").wait_for(state="hidden", timeout=15000)

        fase = 8
        comandas = comandas_de_mesa1(token)
        exigir(len(comandas) >= 1, f"la mesa 1 no tiene comandas enviadas: {comandas}")
        primera = comandas[0]
        movimientos = primera.get("movimientos") or primera.get("items") or []
        nombres = [m.get("nombre") for m in movimientos]
        exigir(NOMBRE_PLATO_CON_COCINA in nombres,
               f"la comanda enviada no trae el plato con cocina: {nombres}")
        exigir(NOMBRE_PLATO_SIN_COCINA not in nombres,
               f"el plato sin cocina NO debia salir en la comanda: {nombres}")
        mov_con = next(m for m in movimientos if m.get("nombre") == NOMBRE_PLATO_CON_COCINA)
        exigir(INDICACION in (mov_con.get("comentario") or ""),
               f"la indicacion {INDICACION!r} no llego a cocina: {mov_con}")
        exigir(NOMBRE_OPCION in (mov_con.get("variantes") or ""),
               f"la variante no llego a cocina: {mov_con}")

        fase = 9
        pagina.get_by_role("button", name="Ver Ronda").click()
        pagina.locator("#modalCarrito.open").wait_for(timeout=15000)
        # cargarComandasEnviadas es asincrona: esperar a que pinte la marcha #1.
        pagina.wait_for_function(
            f"document.getElementById('comandasEnviadas').textContent.includes('{NOMBRE_PLATO_CON_COCINA}')",
            timeout=15000)
        det_comandas = pagina.locator("#detailsComandasEnviadas")
        if det_comandas.count() > 0 and det_comandas.get_attribute("open") is None:
            det_comandas.locator("summary").click()
        texto_vista = pagina.locator("#comandasEnviadas").inner_text(timeout=15000)
        exigir(NOMBRE_PLATO_CON_COCINA in texto_vista,
               f"la vista de comandas no muestra el plato enviado: {texto_vista!r}")
        exigir(NOMBRE_OPCION in texto_vista,
               f"la comanda enviada no muestra el detalle de variante/contorno: {texto_vista!r}")
        # Reimprimir NO debe crear una comanda nueva: reenvia solo el
        # incremento persistido de la ronda #1.
        fase = 10
        btn_reimprimir = pagina.locator(
            '[data-acc-comanda="reimprimir"][data-secuencia="1"]').first
        btn_reimprimir.wait_for(timeout=15000)
        btn_reimprimir.click()
        exigir(esperar_notificacion(pagina, "Comanda #1 reimpresa en cocina"),
               f"la reimpresion de la comanda #1 no confirmo: {alertas}")
        comandas_tras_reimprimir = comandas_de_mesa1(token)
        exigir(len(comandas_tras_reimprimir) == 1,
               f"reimprimir no debe crear comanda nueva: "
               f"{len(comandas_tras_reimprimir)} comandas")
        print("TABLET_REIMPRESION_OK: comanda #1 reimpresa sin crear marcha nueva", flush=True)
        fase = 11
        btn_reenviar = pagina.locator(
            '[data-acc-comanda="reenviar"][data-secuencia="1"]').first
        btn_reenviar.wait_for(timeout=15000)
        btn_reenviar.click()
        exigir(esperar_notificacion(pagina, "reenviada a cocina como #2"),
               f"el reenvio no creo la comanda #2: {alertas}")
        btn_reenviar.click()
        exigir(esperar_notificacion(pagina, "ya fue reenviada"),
               f"el segundo reenvio debio ser repetido sin duplicar: {alertas}")
        print("TABLET_REENVIO_OK: marcha #2 creada una sola vez", flush=True)
        pagina.locator("#modalCarrito button[onclick=\"cerrarModal('modalCarrito')\"]").click()
        pagina.locator("#modalCarrito.open").wait_for(state="hidden", timeout=5000)

        fase = 12
        # Segunda ronda real: la selección de variantes debe seguir disponible
        # después de cerrar la primera ronda y de reenviar su marcha.
        agregar(NOMBRE_PLATO_CON_COCINA)
        pagina.get_by_role("button", name="Ver Ronda").click()
        pagina.locator("#modalCarrito.open").wait_for(timeout=15000)
        segunda_ronda = pagina.locator(f'[data-item-id="{id_con_cocina}"]').last
        chip_segunda = segunda_ronda.locator(".variantes-wrap .chip[data-opcion-id]").first
        chip_segunda.wait_for(timeout=15000)
        exigir(NOMBRE_OPCION in chip_segunda.inner_text(),
               "la segunda ronda debe volver a mostrar el contorno/variante disponible")
        chip_segunda.click()
        pagina.get_by_role("button", name="Confirmar y Despachar a Cocina").click()
        exigir(esperar_notificacion(pagina, "enviada a cocina"),
               f"la segunda ronda real no se confirmó: {alertas}")
        pagina.locator("#modalCarrito.open").wait_for(state="hidden", timeout=15000)

        fase = 13
        comandas_final = comandas_de_mesa1(token)
        exigir(len(comandas_final) == 3,
               f"debian existir 3 comandas (primera, reenvio idempotente y segunda ronda): "
               f"{len(comandas_final)}")
        movimientos_finales = [m for c in comandas_final for m in (c.get("movimientos") or c.get("items") or [])]
        exigir(any(NOMBRE_OPCION in (m.get("variantes") or "") for m in movimientos_finales),
               f"la segunda ronda no persistió su contorno: {movimientos_finales}")
        contexto.close()
        navegador.close()

    print("TABLET_MESONERO_E2E_OK")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except SystemExit:
        raise
    except Exception as exc:  # incluye timeouts de Playwright
        fallar(f"{type(exc).__name__}: {exc}")
