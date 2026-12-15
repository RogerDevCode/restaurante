#!/usr/bin/env python3
"""E2E de las pantallas PWA de Cocina (KDS) y Gerencia contra el backend real.

Flujo (datos sembrados por la API pública con token admin, igual que el
station de caja; verificación por la UI de cada pantalla):
  1. Login admin por API, catálogo, comanda de cocina en mesa 2 (API).
  2. Cocina: abre /cocina, la comanda aparece en Pendientes, clic en
     DESPACHAR COMANDA y la tarjeta sale de pendientes.
  3. Gerencia: abre /gerencia, responde los prompts de login (admin),
     los KPIs cargan (empresa, ventas USD/Bs, pedidos hoy).

Marcador de éxito: COCINA_GERENCIA_PWA_E2E_OK. Fallo: COCINA_GERENCIA_PWA_FALLO(fase=N).
Requiere RESTAURANTE_API_URL (backend Javalin) ya levantado por el wrapper.
"""
import json
import os
import sys
import urllib.request
import urllib.error

BASE = os.environ["RESTAURANTE_API_URL"].rstrip("/")
PLATO = "E2ESEED-POLLO"

fase = 0


def fallar(mensaje):
    print(f"COCINA_GERENCIA_PWA_FALLO(fase={fase}): {mensaje}", flush=True)
    sys.exit(1)


def exigir(condicion, mensaje):
    if not condicion:
        fallar(mensaje)


def http(metodo, ruta, cuerpo=None, token=None, idempotencia=False):
    datos = json.dumps(cuerpo).encode("utf-8") if cuerpo is not None else None
    req = urllib.request.Request(BASE + ruta, data=datos, method=metodo)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    if idempotencia:
        import uuid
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


def main():
    global fase
    fase = 1
    status, login = http("POST", "/api/v1/auth/login",
                         {"identificador": "admin", "clave": "E2EBootstrap2026X"})
    exigir(status == 200 and login.get("token"), f"login admin fallo: HTTP {status} {login}")
    token = login["token"]

    status, platos = http("GET", "/api/v1/platos", token=token)
    exigir(status == 200, f"listar platos fallo: HTTP {status}")
    lista = platos if isinstance(platos, list) else platos.get("platos", [])
    por_nombre = {p.get("nombre"): p.get("id") for p in lista}
    exigir(PLATO in por_nombre, f"plato no esta en el catalogo: {sorted(por_nombre)[:5]}")
    id_plato = por_nombre[PLATO]

    status, salas = http("GET", "/api/v1/salas", token=token)
    exigir(status == 200 and isinstance(salas, list) and salas, f"sin salas: HTTP {status}")
    id_sala = salas[0]["id"]

    status, comanda = http("POST", "/api/v1/comandas", {
        "idSala": id_sala, "numeroMesa": 2, "versionEsperada": 0,
        "items": [{"idPlato": id_plato, "cantidad": 1, "comentario": "E2E cocina",
                   "idsOpcionesVariantes": [], "enviarACocina": True}],
        "imprimirComanda": False}, token=token, idempotencia=True)
    exigir(status in (200, 201) and comanda.get("ok") is not False,
           f"crear comanda fallo: HTTP {status} {comanda}")
    id_pedido = comanda.get("idPedido") or comanda.get("id_pedido") or comanda.get("id")
    print(f"OK   comanda creada por API: pedido={id_pedido}", flush=True)

    from playwright.sync_api import sync_playwright

    fase = 2
    with sync_playwright() as pw:
        try:
            navegador = pw.chromium.launch()
        except Exception:
            navegador = pw.chromium.launch(channel="chrome")
        try:
            # --- Cocina KDS ---
            pagina = navegador.new_page(viewport={"width": 1280, "height": 800})
            pagina.add_init_script(
                f"localStorage.setItem('kds_bearer_token', {json.dumps(token)});")
            pagina.on("dialog", lambda d: d.accept())
            pagina.goto(BASE + "/cocina", wait_until="domcontentloaded", timeout=30000)
            pagina.locator(".kds-card").first.wait_for(timeout=20000)
            texto_cocina = pagina.locator("body").inner_text()
            exigir(PLATO in texto_cocina, "la comanda no se ve en la pantalla de cocina")
            pagina.locator(".btn-despachar").first.click()
            pagina.wait_for_function(
                "document.querySelectorAll('.kds-card').length === 0 "
                "|| !document.body.innerText.includes('DESPACHAR COMANDA')",
                timeout=20000)
            print("OK   cocina: comanda visible y despachada por UI", flush=True)
            pagina.close()

            # --- Gerencia ---
            fase = 3
            pagina = navegador.new_page(viewport={"width": 1280, "height": 800})

            def responder_prompt(dialogo):
                mensaje = dialogo.message
                if "Contraseña" in mensaje:
                    dialogo.accept("E2EBootstrap2026X")
                elif "Usuario" in mensaje:
                    dialogo.accept("admin")
                else:
                    dialogo.accept()

            pagina.on("dialog", responder_prompt)
            pagina.goto(BASE + "/gerencia", wait_until="domcontentloaded", timeout=30000)
            pagina.locator("#txtVentasUsd").filter(has_text="$").wait_for(timeout=20000)
            pagina.wait_for_function(
                "document.getElementById('txtPedidosHoy').textContent.includes('órdenes')",
                timeout=20000)
            texto_gerencia = pagina.locator("#txtEmpresa").inner_text()
            exigir("Cargando" not in texto_gerencia, "la empresa no cargó en gerencia")
            print(f"OK   gerencia: KPIs visibles ({texto_gerencia.strip()})", flush=True)
            pagina.close()
        finally:
            navegador.close()

    print("COCINA_GERENCIA_PWA_E2E_OK", flush=True)


if __name__ == "__main__":
    main()
