# Corrección de solapes, recortes y textos truncados en la UI Swing — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Antes de tocar UI lea también `java-concurrency-edt-audit` (nada de E/S en el EDT) y siga `test-driven-development` (rojo → verde → refactor).

**Goal:** Eliminar los 7 hallazgos (H1–H7) y los truncados omitidos de `auditoria.txt`, reorganizar el control `A− / % / A+` (`ControlEscalaTexto`) dentro de la barra de título de cada pantalla (liberando ancho en migas/Split y 34–51 px de alto en toda la app), y dejar un detector automático que impida regresiones a 100 % / 125 % / 150 % y a 1024×640, 1366×768 y maximizada.

**Architecture:** Primero se construye un detector reutilizable en tests (`DetectorSolapesUi`) que replica el método del auditor sin sus falsos positivos de `JTextArea` y añade detección de recorte vertical real. Luego se crean `WrapLayout` y `AjusteTextoUi` (P1–P4). La reorganización clave mueve `ControlEscalaTexto` al extremo `EAST` de `envolverConEncabezado` (las 13 pestañas, incluida *Acerca de*), fusiona/elimina la fila redundante `pnlBreadcrumbUbicacion` (que causaba todo H3) y quita el `ControlEscalaTexto` duplicado de Split. Después se corrigen H2 (*Acerca de*), H1 (*Login*), H4 (*Split*), H6/H7 (*cabecera y barra de estado*) y H5 (*sizing de botones tras `solidificarBotones` + migración de `Respaldos`/`Mesoneros` a layout real con scroll*). Se cierra con una matriz global (13 pestañas con scroll por pasos + diálogos no auditados) y evidencia visual antes/después.

**Tech Stack:** Java 21, Swing (`AbsoluteLayout`, `GroupLayout`, `BoxLayout`, `BorderLayout`, `FlowLayout`, `WrapLayout`), JUnit 5 + AssertJ + Mockito, Maven 4 módulos (`restaurante-swing` compila `../src`), JaCoCo, Ant legado.

**Spec:** [`docs/reporte-solapes-ui-2026-12-28.html`](../../reporte-solapes-ui-2026-12-28.html) · Evidencias: `evidencias/solapes-ui-2026-12-28/auditoria.txt` (708 líneas) y PNGs.

---

## Global Constraints

- Solo cliente Swing (`src/Vista/**`) y tests UI (`restaurante-swing/src/test/java/Vista/**` + ajustes mínimos en `test/` si aplica). Cero cambios de BD, DTOs, backend o lógica de negocio. Ningún texto de dominio cambia salvo los explícitamente indicados.
- `src/Vista/Sistema.java` se edita **a mano**; **nunca** regenerar desde Matisse/`Sistema.form` (AGENTS.md › Matisse).
- Todo layout debe pasar a escala **100 %, 125 % y 150 %** (`EscalaTexto.NIVEL_BASE/GRANDE/MUY_GRANDE`) y ser **idempotente** al subir/bajar escala.
- Tamaños objetivo: **1024×640**, **1366×768** y **2732×768** (maximizada nativa). Login además a **850×560** (mínimo) y **1350×728**.
- Todo en el EDT; prohibido JDBC/HTTP/E/S en layout. Tests usan `UiTestBase.enEdt/ejecutarEnEdt`.
- No introducir `setPreferredSize` con píxeles fijos nuevos sin `EscalaTexto.tamano(...)` o medición real (`FontMetrics`/natural).
- Truncado con «…» **solo** permitido si el componente tiene `putClientProperty(AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL, Boolean.TRUE)` **y** tooltip igual al texto completo.
- Preservar `lblTitulo.setName("uxTituloEncabezado")` en `envolverConEncabezado` (verificado por `test/Vista/UxAltoImpacto1a5Test.java:196,217`).
- Preservar `btnCobrar`/`btnEnviarCocina` con `preferredSize.height == 40` a 100 % (`PanelAtencionMesasSplitUiTest.java:50-51`) y `cbMesonero.preferredSize.width >= 200` a 150 % (`EscalaTexto150PantallasUiTest.java:133-135`).
- Commits directos a `main` (`git checkout main && git pull --ff-only origin main`). Nunca commitear scratch, `graphify-out/`, `Restaurante2026_DIAGNOSTICO_FALLO.log.txt`, capturas en raíz.
- JaCoCo: no bajar cobertura de líneas/ramas del paquete `Vista` respecto de la línea base de Task 0.
- Evidencia en `bitacora-contexto-produccion.md`: `comando → archivo → PASS/FAIL`.

## Review Focus (casos límite que deben tener test)

1. **Cambio de escala en caliente** (150 → 100 → 150 → 125 → 150): no acumula tamaños, no reaparecen solapes ni se pierde el tamaño por longitud de `jLabel38` (`PROP_BASE_FONT`).
2. **Nombre de restaurante largo** (45 chars, p. ej. `"Restaurante Las Delicias del Llano Venezolano"`) a 1024×640 y 150 %: ni el texto ni `/Img/titulo.png` (96×96) sobresalen ni tapan el conmutador de modo.
3. **Split con mesonero largo y totales de 7 cifras** (`USD $ 12345.67 | Bs. 11698765.43`) a 1024×640 / 150 %: sin solapes y `Cobrar [F12]` accesible completo tras scroll si no cabe en alto.
4. **Usuario sin permiso `OPERAR_MESAS`** en Split: `btnOperacionesMesa` invisible, fila de opciones limpia sin hueco ni solape.
5. **BD caída** (`notificarEstadoBd(false)` → `"🔴 BD: Error de enlace"`) + **usuario con nombre largo** en barra de estado a 1024×640 / 150 %: una sola fila, sin recorte vertical de `lblEstadoBd`.
6. **Cambio dinámico de texto de botón** (`btnEstadoUsuario`: `"Desactivar"` ↔ `"Reactivar"`, `Sistema.java:12731`): el botón se redimensiona al nuevo texto a 150 %.
7. **Textos largos en `tabConfigDerecha`**: verificar `RECORTE_VERTICAL` real de `txtInfoModos` (`:1174`) y `txtDesc` (`:11822`) a 150 % (no solo descartarlos como falsos positivos de `TEXTO_TRUNCADO`).

## Hallazgos de la revisión adversarial ya incorporados

| ID | Problema encontrado en el borrador inicial | Corrección incorporada en este plan |
|---|---|---|
| C1 | `panelSplitScreen` **no** tiene `PanelScrollable` exterior (`Sistema.java:8129-8133` hace `return` temprano) y `:14983` es llamada muerta antes de `addTab` (`:14987`) | Task 5: eliminar `:14983`, quitar el `return` temprano en `:8129-8133` para envolver Split en `PanelScrollable` real |
| C2 | Bajar `cbMesonero` a `132×26` rompía `EscalaTexto150PantallasUiTest:133-135` (`>= 200 px` a 150 %) | Task 5: mantener `EscalaTexto.tamano(168)` (252 px a 150 %) |
| C3 | En `crearPanelMesonerosConfig` (`:12014-12023`), `componentResized` clava `scrollTabla` en `y=180`, tapando los botones escalados a `y=207..264` | Task 7: migrar `Mesoneros` (y `Respaldos`) a `BorderLayout` + layout real dentro de `JScrollPane`, igual que `Roles y accesos` |
| C4 | Requisito del usuario: mover `ControlEscalaTexto` al encabezado de pantalla (`envolverConEncabezado`) afecta `Acerca de` (no pasaba por `:8096`), `EscalaTexto150PantallasUiTest:157` y `PanelAtencionMesasSplitUiTest:71-73` | Task 3: nuevo alcance explícito que mueve el control a `envolverConEncabezado` (`EAST`) en las **13** pestañas, fusiona/elimina `pnlBreadcrumbUbicacion` (conservando el resaltado del menú lateral), quita el duplicado de Split y actualiza ambos tests |
| A1 | `/Img/titulo.png` mide **96×96 px** y `lblBannerTasa`+`panelConmutadorModoGlobal` ocupan 750/794 px a 1024; vaciar `jLabel38` deja 80 px recortados y `EscalaTexto.aplicar` pisa `setFont` por `PROP_BASE_FONT` | Task 6: acotar `wTasa`/`wModo` proporcionalmente a 1024, escalar/ocultar icono si `anchoDisp` no alcanza y actualizar `PROP_BASE_FONT` en `actualizarNombreRestaurante` |
| A2 | `pnlCentro` en barra de estado **ya** es `FlowLayout` (`:3016`) y siempre envuelve si falta ancho | Task 6: `BorderLayout` + `BoxLayout.X_AXIS` derecho (nunca envuelve), truncado intencional en `lblEstadoUsuario` y `reacomodarComponentes()` desde `notificarEstadoBd` |
| A3 | En *Acerca de*, las **4** tarjetas (`cardHero :9668`, `pnlFilaMedia :9714`, `cardTecnico :9871`, `cardMovil :9909`) tienen `setMaximumSize` fijo; faltaban `lblAppSubtitulo` (-30 px), `btnCopiarUrlMovil` (-46 px), `pnlMovilAcciones` y `lblGuiaMovil` | Task 4: helper dinámico para las 4 tarjetas + `lblAppSubtitulo` + `btnCopiarUrlMovil` + `WrapLayout` en `pnlMovilAcciones` |
| A4 | `solidificarBotones` (`:1383`) convierte fuentes a **BOLD** *después* de `aplicarMedidaEstandarBotones` (`:1332`); `BotonSolidoUI.paintText` (`:2875`) dibuja sin elipsis | Task 7: marcar en `:1332` sin congelar tamaño y reajustar **después** de `solidificarBotones` y `EscalaTexto.aplicar` |
| A5 | `wrappersBotonesEscala` en Split (`:1585-1605`) chocaba con `reajustarBotonesMarcados` | Task 5/7: excluir `wrappersBotonesEscala` de `reajustarBotonesMarcados` (un solo dueño por botón) |
| A6 | `SALON PRINCIPAL (P)` truncado -9 px en `PanelAtencionMesasSplit.java:1092` (ancho fijo `132×30`) | Task 5: usar `AjusteTextoUi.ajustarBotonAlTexto(btnTab, 110, 30)` |
| A7 | 2 `JTextArea` (`txtInfoModos :1174`, `txtDesc :11822`) reportaban 2305/3282 px en el auditor | Task 1/7: excluir `JTextArea` de `TEXTO_TRUNCADO` y validarlos por `RECORTE_VERTICAL` real |
| M3 | No existe `restaurante-swing/target/*Cliente*.jar` | Task 9: usar `restaurante-swing/target/restaurante-swing-2.0.0-SNAPSHOT.jar` (y `dist/RestauranteCliente.jar` tras Ant/script) |

---

## Mapa de archivos

| Archivo | Acción | Responsabilidad |
|---|---|---|
| `restaurante-swing/src/test/java/Vista/DetectorSolapesUi.java` | Crear | Detector reutilizable (solape, fuera-de-padre, texto truncado, recorte vertical) |
| `restaurante-swing/src/test/java/Vista/DetectorSolapesUiTest.java` | Crear | TDD del detector con paneles sintéticos |
| `restaurante-swing/src/test/java/Vista/SistemaUiFixture.java` | Crear | `crearSistema()` extraído de `EscalaTexto150PantallasUiTest` |
| `src/Vista/WrapLayout.java` | Crear | `FlowLayout` que calcula filas y alto reales |
| `src/Vista/AjusteTextoUi.java` | Crear | Utilidades P1/P3/P4: medir botones, `JTextArea` envolvente, truncado intencional, ajuste de fuente |
| `src/Vista/FrmLogin.java` | Modificar (`crearPanelBienvenida`, l. 99-183) | H1 |
| `src/Vista/Sistema.java` | Modificar (líneas indicadas por tarea) | Escala en encabezados, fusionar migas (H3), H2, H6, H7, H5 |
| `src/Vista/PanelAtencionMesasSplit.java` | Modificar (l. 300-335, 685-925, 1052/1090-1095/1483/1497/1573-1672/2638/2793) | Quitar `controlEscala` duplicado, H4, `btnTab` |
| `restaurante-swing/src/test/java/Vista/EscalaTexto150PantallasUiTest.java` | Modificar | Usar `SistemaUiFixture` y buscar `ControlEscalaTexto` en el encabezado de la pestaña activa |
| `restaurante-swing/src/test/java/Vista/PanelAtencionMesasSplitUiTest.java` | Modificar | Actualizar test del duplicado `controlEscala` (ver Task 3) |
| `restaurante-swing/src/test/java/Vista/SolapesUi*Test.java` | Crear (uno por tarea) | Regresión por hallazgo + matriz global |
| `docs/reporte-solapes-ui-2026-12-28.html` | Modificar (sección final) | Estado post-corrección + antes/después |

---

## Catálogo de patrones (para cualquier hallazgo nuevo)

| Síntoma medido | Causa típica | Patrón | Receta |
|---|---|---|---|
| Botón con «…» o desbordando borde (`BotonSolidoUI`) | Tamaño congelado antes de `solidificarBotones` / `EscalaTexto.aplicar`, o `setPreferredSize` fijo | **P1** | `AjusteTextoUi.ajustarBotonAlTexto(b, anchoBase, altoBase)` tras `solidificarBotones` y `EscalaTexto.aplicar` |
| Etiqueta con «…» en `null`/`AbsoluteLayout` | Panel no migrado ni registrado en `escalarContenedorCoordenadas`, o ancho base < texto a 100 % | **P1** | Preferir migrar a `BorderLayout`/`GridBagLayout` + `JScrollPane`; si queda en coords, ampliar ancho base y escalar listeners |
| Dos hijos de `BorderLayout` WEST+EAST se pisan | WEST/EAST no se encogen | **P2** | Fila con `WrapLayout` o CENTER que encoge + P3 |
| Texto descriptivo largo en barra fija | No hay ancho suficiente por diseño | **P3** | `JLabel` en `BorderLayout.CENTER` + `AjusteTextoUi.marcarTruncadoIntencional(lbl)` (tooltip completo) |
| Hijo SOUTH pinta sobre CENTER / tarjeta cortada | `setMaximumSize` o `preferredSize` fijo en alto | **P4** | `getMaximumSize()` dinámico (`alto = getPreferredSize().height`) o `JScrollPane` |
| HTML/`JTextArea` cortado verticalmente | Alto calculado a una sola línea | **P4** | `AjusteTextoUi.crearTextoEnvolvente(...)` (`View.setSize(anchoActual, 0)` + `componentResized` → `revalidate()`) |
| Componente fuera de su padre | `Math.max(N, disponible)` fuerza ancho mínimo mayor al hueco, o icono grande fijo | **P1/P3** | Acotar a `[0, disponible]`; ceder espacio de hermanos, escalar/ocultar icono y dejar tooltip |

---

### Task 0: Preparación y línea base

**Files:** ninguno (solo evidencia).

- [ ] **Step 1:** `git checkout main && git pull --ff-only origin main && GRAPHIFY_BACKEND=none graphify update .`
- [ ] **Step 2:** Línea base: `./mvnw -q -pl restaurante-swing -am test > /tmp/opencode/solapes_baseline.log 2>&1; echo $?` → exit `0`. Anotar en `bitacora-contexto-produccion.md` el resumen de líneas/ramas del paquete `Vista` tomado de `restaurante-swing/target/site/jacoco/jacoco.csv`.
- [ ] **Step 3:** Confirmar anclas de `Sistema.java` (`grep -n "aplicarEncabezados()\|envolverConEncabezado(\|inicializarBarraBreadcrumb\|reacomodarComponentes()\|aplicarMedidaEstandarBotones\|solidificarBotones\|pnlFilaMedia.setMaximumSize\|crearPanelMesonerosConfig\|crearPanelRespaldoConfig\|lblEstadoBd = \|initAcercaDe\|initPanelAtencionSplit" src/Vista/Sistema.java`). Si alguna se desplazó, usar la línea real.

---

### Task 1: Detector de solapes + fixture (TDD de la herramienta)

**Files:**
- Create: `restaurante-swing/src/test/java/Vista/DetectorSolapesUi.java`
- Create: `restaurante-swing/src/test/java/Vista/DetectorSolapesUiTest.java`
- Create: `restaurante-swing/src/test/java/Vista/SistemaUiFixture.java`
- Modify: `restaurante-swing/src/test/java/Vista/EscalaTexto150PantallasUiTest.java` (usar `SistemaUiFixture.crearSistema(this)`)

**Interfaces (Produces):**
```java
final class DetectorSolapesUi {
    // Tras Task 2, delegar/referenciar AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL ("ui.truncadoIntencional")
    static final String PROP_TRUNCADO_INTENCIONAL = "ui.truncadoIntencional";
    enum Tipo { SOLAPE, FUERA_DE_PADRE, TEXTO_TRUNCADO, RECORTE_VERTICAL }
    record Hallazgo(Tipo tipo, String descripcion, java.awt.Component a, java.awt.Component b, int area) {}
    /** Llamar siempre en el EDT. */
    static java.util.List<Hallazgo> analizar(java.awt.Container raiz);
    static String informe(java.awt.List<Hallazgo> hallazgos); // "" si vacío; 1 línea por hallazgo con ruta de padres
}
final class SistemaUiFixture {
    static Sistema crearSistema(UiTestBase base) throws Exception;
}
```

Reglas precisas del detector (evitando falsos positivos y negativos):
- Recolectar componentes con `isShowing() && isVisible()`, `w > 0 && h > 0`. Rect global = `getLocationOnScreen()` + tamaño, **recortado** por cada `JViewport` ancestro y por la ventana.
- **SOLAPE**: par no emparentado (`!SwingUtilities.isDescendingFrom`) cuya intersección recortada tiene área ≥ 24 px² y `w >= 2 && h >= 2`. Solo entre «hojas» (sin hijos visibles) o entre hoja y contenedor opaco. Ignorar: hijos internos de `JComboBox` / `JScrollBar` / `JTableHeader`, `BasicArrowButton`, `CellRendererPane`, `JViewport`, popups en `JLayeredPane`, separadores `h <= 3`, `JPanel` no opacos vacíos.
- **FUERA_DE_PADRE**: hijo con bounds fuera de `[0, 0, parent.w + 1, parent.h + 1]` salvo si su padre es `JViewport`. *(No ignorar ciegamente hijos dentro de un `JScrollPane`: si el contenedor hijo del `JViewport` tiene `preferredSize` menor que el rect de sus propios hijos en `null`/`AbsoluteLayout`, también reportarlo como `FUERA_DE_PADRE` porque el scroll nunca llegará a ellos.)*
- **TEXTO_TRUNCADO**: `JLabel` (no HTML) o `AbstractButton` (no HTML) con texto no vacío y sin `PROP_TRUNCADO_INTENCIONAL == TRUE`. Calcular `viewR` igual que `BasicButtonUI`/`BasicLabelUI` (descontando `insets` y, en botones si no lo incluye el borde, `margin`; verificar contra `BotonSolidoUI`) + icono + `iconTextGap`; comparar texto de `SwingUtilities.layoutCompoundLabel` contra el texto original (distinto ⇔ truncado). **Excluir `JTextArea`** (se valida por `RECORTE_VERTICAL`). Para `JLabel`/`AbstractButton` con HTML (`BasicHTML.propertyKey`), comprobar `view.getPreferredSpan(X_AXIS)` solo si no envuelve.
- **RECORTE_VERTICAL**: `JLabel` HTML, `JTextArea` sin `JScrollPane` propio (o con `preferredSize` menor al texto si es solo lectura sin scroll), y `JCheckBox`/`JTextField`/`JComboBox` cuyo `height + 1 < fontMetrics.height + insets.top + insets.bottom`. Para `JTextArea` con `lineWrap=true` y `JLabel` HTML, medir fijando `javax.swing.text.View.setSize(anchoActual, 0)` (o `modelToView2D`) y comparar `getPreferredSpan(Y_AXIS)` con `getHeight() + 1` (sin mutar la UI).

- [ ] **Step 1: Failing tests** (`DetectorSolapesUiTest`, `JFrame` sin decorar visible, en EDT):
  - `detectaBotonQueTapaEtiqueta()` (área exacta `100*10`)
  - `ignoraAncestroDescendiente()` (0 hallazgos)
  - `recortaPorViewport()` (0 `SOLAPE` fuera del área visible)
  - `detectaTextoTruncado()` y respeta `PROP_TRUNCADO_INTENCIONAL`
  - `detectaFueraDePadre()` incluyendo hijo fuera de un contenedor `null` dentro de un `JScrollPane`
  - `detectaRecorteVerticalHtml()` y `detectaRecorteVerticalTextAreaSinScroll()` (además `ignoraTextAreaComoTextoTruncadoUnaLinea()`)
  - `informeVacioSinHallazgos()`
- [ ] **Step 2:** `./mvnw -q -pl restaurante-swing -am test -Dtest=DetectorSolapesUiTest -Dsurefire.failIfNoSpecifiedTests=false` → FAIL.
- [ ] **Step 3:** Implementar `DetectorSolapesUi` y `SistemaUiFixture`; migrar `EscalaTexto150PantallasUiTest`.
- [ ] **Step 4:** `./mvnw -q -pl restaurante-swing -am test -Dtest='DetectorSolapesUiTest,EscalaTexto150PantallasUiTest' -Dsurefire.failIfNoSpecifiedTests=false` → PASS.
- [ ] **Step 5: Caracterización (debe reproducir el bug real):** `SolapesUiCaracterizacionTest#reproduceHallazgosDelAuditor()` — Sistema a 150 % / 1366×768, pestaña «Acerca de», hacer `scrollRectToVisible` a la tarjeta «Ventas y Soporte» → `analizar` contiene ≥1 `SOLAPE` con botón `"Copiar Correo"`. Marcar `@Disabled("se habilita en Task 4")` tras verlo fallar/reproducir correctamente y anotar el informe en el commit.
- [ ] **Step 6: Commit** `test(ui): detector de solapes reutilizable y fixture de Sistema`

---

### Task 2: Utilidades de layout (`WrapLayout`, `AjusteTextoUi`)

**Files:**
- Create: `src/Vista/WrapLayout.java`, `src/Vista/AjusteTextoUi.java`
- Test: `restaurante-swing/src/test/java/Vista/WrapLayoutTest.java`, `restaurante-swing/src/test/java/Vista/AjusteTextoUiTest.java`

**Interfaces (Produces):**
```java
public class WrapLayout extends java.awt.FlowLayout {
    public WrapLayout();
    public WrapLayout(int align);
    public WrapLayout(int align, int hgap, int vgap);
    // Usa target.getSize().width; si es 0, sube al primer ancestro con width > 0 antes de usar Integer.MAX_VALUE.
}
public final class AjusteTextoUi {
    public static final String PROP_TRUNCADO_INTENCIONAL = "ui.truncadoIntencional";
    public static final String PROP_MEDIDA_ESTANDAR = "ui.medidaEstandar"; // int[]{anchoBase, altoBase}
    public static void registrarMedidaEstandar(javax.swing.AbstractButton b, int anchoBase, int altoBase);
    /** Pone PROP_MEDIDA_ESTANDAR, mide natural (con icono/fuente/bold actuales) y fija pref=min=max(nat, tamano(base)). Idempotente. */
    public static void ajustarBotonAlTexto(javax.swing.AbstractButton b, int anchoBase, int altoBase);
    /** Igual que ajustarBotonAlTexto pero también limita maximumSize para BoxLayout. */
    public static void ajustarBotonAlTextoConTopeMax(javax.swing.AbstractButton b, int anchoBase, int altoBase);
    /** Re-mide todos los botones con PROP_MEDIDA_ESTANDAR, excluyendo los contenidos en `excluidos`. */
    public static void reajustarBotonesMarcados(java.awt.Container raiz, java.util.Set<java.awt.Component> excluidos);
    public static void marcarTruncadoIntencional(javax.swing.JComponent c);
    /** Helper P4: JTextArea no editable, transparente, con lineWrap, que calcula su preferredHeight real para su ancho actual y revalida en resize. */
    public static javax.swing.JTextArea crearTextoEnvolvente(String texto, java.awt.Font fuente, java.awt.Color color);
    /** Mayor tamaño en [min, max] cuyo texto (+ icono + gap) cabe en anchoDisponible; -1 si ni min cabe. */
    public static int tamanoFuenteQueCabe(javax.swing.JLabel lbl, java.awt.Font base, int min, int max, int anchoDisponible);
}
```

Notas clave:
- `WrapLayout` dentro de `BorderLayout.NORTH/SOUTH` o `BoxLayout`: si `target.getSize().width == 0` en el primer layout, consultar `target.getParent().getWidth()` (y si sigue 0, recorrer ancestros hasta `width > 0`) para no subestimar a 1 fila; añadir `ComponentListener` en quien lo use si su padre cambia de ancho (o doble `validate()`).
- `crearTextoEnvolvente`: anular `getPreferredSize()` calculando el alto mediante `getUI().getRootView(this).setSize(anchoEfectivo, 0)` + `getPreferredSpan(Y_AXIS)` (donde `anchoEfectivo = getWidth() > 0 ? getWidth() : (getParent()!=null && getParent().getWidth()>0 ? getParent().getWidth() : prefBase)`), evitando que `BoxLayout` Y_AXIS lo colapse o lo estire en una sola línea.
- Reutilizar `AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL` desde `DetectorSolapesUi` (eliminar el literal duplicado).

- [ ] **Step 1: Failing tests**:
  - `WrapLayoutTest#pasaASegundaFilaYReportaAltoReal()` (5 botones 100×40 en ancho 330 → 2 filas, `height == 92`, ningún hijo con `x + w > 330`)
  - `WrapLayoutTest#usaAnchoDelPadreSiTargetEsCero()` (primer layout antes de pintar → ya reporta 2 filas)
  - `WrapLayoutTest#unaFilaSiCabe()` (ancho 1000 → `height == 48`)
  - `AjusteTextoUiTest#botonCreceAlEscalarYNoAcumula()` (150 % idempotente; al bajar a 100 % encoge; al cambiar texto de `"Desactivar"` a `"Reactivar"` y reajustar, crece acorde)
  - `AjusteTextoUiTest#reajustarRespetaExcluidos()` (útil para `wrappersBotonesEscala` de Split)
  - `AjusteTextoUiTest#crearTextoEnvolventeCalculaAltoRealParaAncho()` (texto de 200 chars en ancho 180 → `pref.height > fm.getHeight() * 3`)
  - `AjusteTextoUiTest#tamanoFuenteQueCabe()` (nombre corto cabe; ancho 20 devuelve `-1`)
  - `AjusteTextoUiTest#marcarTruncadoPoneTooltip()`
- [ ] **Step 2:** `./mvnw -q -pl restaurante-swing -am test -Dtest='WrapLayoutTest,AjusteTextoUiTest' -Dsurefire.failIfNoSpecifiedTests=false` → FAIL.
- [ ] **Step 3:** Implementar ambas clases; apuntar `DetectorSolapesUi.PROP_TRUNCADO_INTENCIONAL` a `AjusteTextoUi.PROP_TRUNCADO_INTENCIONAL`.
- [ ] **Step 4:** Mismo comando → PASS. `ant -q compile` → PASS.
- [ ] **Step 5: Commit** `feat(ui): WrapLayout y AjusteTextoUi para layouts por escala`

---

### Task 3: Mover `ControlEscalaTexto` a los títulos de pantalla y fusionar migas (H3 + desduplicación Split)

**Files:**
- Modify: `src/Vista/Sistema.java`:
  - `envolverConEncabezado` (`:8096-8127`)
  - `aplicarEncabezados` (`:8414-8443`) — **añadir `panelAcercaDe`** (hoy se salta `envolverConEncabezado`, `:9963`)
  - `inicializarBarraBreadcrumb` (`:1710-1739`), `actualizarBreadcrumbYMenuLateral` (`:1742-1775`), `reacomodarComponentes` (`:3120-3130`), `aplicarEscalaTextoSistema` (`:1471-1474`)
  - `initPanelAtencionSplit` (`:14983`) — **eliminar la llamada muerta** previa a `addTab` (`:14987`)
- Modify: `src/Vista/PanelAtencionMesasSplit.java` (`:325-330`, quitar `controlEscala` duplicado y su uso en `:1574`)
- Modify: `restaurante-swing/src/test/java/Vista/EscalaTexto150PantallasUiTest.java` (`:157-161`, buscar `ControlEscalaTexto` en la cabecera de la pestaña visible)
- Modify: `restaurante-swing/src/test/java/Vista/PanelAtencionMesasSplitUiTest.java` (`:65-85`, probar escala vía `EscalaTexto.subir()/bajar()` o montando `Sistema` con su encabezado)
- Test: `restaurante-swing/src/test/java/Vista/SolapesUiEncabezadosTest.java`

**Por qué esta reorganización resuelve H3 de raíz y ayuda a H4:**
- `ControlEscalaTexto` hoy está **duplicado** (en `pnlBreadcrumbUbicacion`, culpable de todos los solapes H3, y dentro de `PanelAtencionMesasSplit`, robando ~183 px a `lblCabeceraMesa`).
- Los diálogos (`DialogoConfigurarVariantes:180`, `DialogoSeleccionVariantes:289`, `DialogoGuiaCobro:95`, `DialogoLibroVentas:208`, `FrmBootstrapInicial:72`) **ya** ponen `ControlEscalaTexto` en su cabecera.
- Al fusionar `lblBreadcrumbDesc` (truncable con tooltip) dentro del `header` pastel de `envolverConEncabezado` y retirar `pnlBreadcrumbUbicacion`, se elimina 100 % de H3 **y se ganan 34–51 px verticales** en todas las pantallas (oxígeno directo para Split a 1024×640).
- **NO borrar `actualizarBreadcrumbYMenuLateral(String titulo)`**: su `switch` actualiza el botón activo del menú lateral (`btnInicio`, `btnPedidoRapido`, etc., `:1752-1775`). Solo deja de pintar `pnlBreadcrumbUbicacion` y en su lugar actualiza el tooltip/texto del `lblDescEncabezado` del header activo (o lo omite si no aplica).

**Diseño exacto de `envolverConEncabezado`:**
- `header` cambia de `FlowLayout(LEFT, 15, 10)` a `BorderLayout(12, 0)` con `EmptyBorder(6, 12, 6, 12)` y fondo `bg`.
- `pnlIzq = new JPanel(new BorderLayout(8, 0))` opaco=false:
  - `WEST`: `pnlBtnYTitulo` (`FlowLayout.LEFT, 8, 0`, opaco=false) con `btnVolver` (si `accionVolver != null`) + `lblTitulo` (**conservar `lblTitulo.setName("uxTituloEncabezado")`**) + `extra` (si `extra != null`, p. ej. `panelCabeceraMesaDirecta` en *Platos*).
  - `CENTER`: `lblDesc` (subtítulo `obtenerTooltipTab(...)`, color `#475569`, fuente `Segoe UI 12`, `AjusteTextoUi.marcarTruncadoIntencional(lblDesc)`, tooltip = texto completo).
- `EAST`: `ControlEscalaTexto` (uno por encabezado; ya se auto-suscribe en `addNotify()`/`removeNotify()`, `ControlEscalaTexto.java:68-82` — sin reparenting ni parpadeo). Guardar la lista en `private final java.util.List<ControlEscalaTexto> controlesEscalaEncabezados` (o actualizar en `aplicarEscalaTextoSistema()`).

- [ ] **Step 1: Failing tests** (`SolapesUiEncabezadosTest`):
  - `todasLas13PestanasTienenControlEscalaEnEncabezado()`: recorrer `jTabbedPane1` (0..12, incluida *Acerca de*), confirmar que su componente tiene `lblTitulo` (`uxTituloEncabezado`) y `btnEscalaTextoMenos`/`btnEscalaTextoMas`, y **no** existe `controlEscala` duplicado dentro de `PanelAtencionMesasSplit`.
  - `encabezadosSinSolapesEn1024_1366_max()`: para las 13 pestañas × `{(1024,640),(1366,768),(2732,768)}` × `{150,100}`, `DetectorSolapesUi.analizar` filtrado al `header` de la pestaña activa → `informe(...) == ""`.
  - `pnlBreadcrumbYaNoExisteYLiberaAltura()` (y el menú lateral sigue marcando el botón activo al cambiar de pestaña).
  - `platosConservaPanelCabeceraMesaDirectaSinSolape()`.
- [ ] **Step 2:** Correr → FAIL.
- [ ] **Step 3: Implementar:**
  - Rehacer `envolverConEncabezado` con el layout de arriba; pasar `obtenerTooltipTab(tituloPestana)` o leer `jTabbedPane1.getTitleAt(idx)`.
  - En `aplicarEncabezados()`, añadir `if (panelAcercaDe != null) envolverConEncabezado(panelAcercaDe, "ACERCA DE", new Color(226, 232, 240), null);`.
  - Eliminar `pnlBreadcrumbUbicacion` de `inicializarBarraBreadcrumb()` / `reacomodarComponentes()`; conservar en `actualizarBreadcrumbYMenuLateral(String)` la lógica de resaltado del menú lateral.
  - Eliminar la línea muerta `Sistema.java:14983`.
  - En `PanelAtencionMesasSplit`: quitar `controlEscala` de `pnlCabeceraEste` (dejar `btnAtajosSplit` — `PanelAtencionMesasSplitUiTest:52` lo exige por nombre; se puede evaluar quitarlo solo si en el futuro se actualiza ese test).
  - Actualizar `EscalaTexto150PantallasUiTest:157-161` y `PanelAtencionMesasSplitUiTest:65-85`.
  - Nota: en `envolverConEncabezado`, **no** tocar todavía el `return` temprano de `panelSplitScreen` (`:8129-8133`); se corrige en Task 5.
- [ ] **Step 4:** `./mvnw -q -pl restaurante-swing -am test -Dtest='SolapesUiEncabezadosTest,EscalaTexto150PantallasUiTest,PanelAtencionMesasSplitUiTest' -Dsurefire.failIfNoSpecifiedTests=false` → PASS. Verificar también `UxAltoImpacto1a5Test` si corre con `-Plegacy-tests` o confirmar manualmente que `uxTituloEncabezado` se mantiene intacto.
- [ ] **Step 5: Commit** `refactor(ui): mover ControlEscalaTexto a encabezados de pantalla y fusionar migas (H3)`

---

### Task 4: H2 — «Acerca de»: las 4 tarjetas sin tope de alto, textos envolventes y botones medidos

**Files:**
- Modify: `src/Vista/Sistema.java` (`initAcercaDe`, ≈ `:9653-9963`: `cardHero`, `lblAppSubtitulo`, `pnlFilaMedia`, `pnlLicenciaHeader`, `lblTitular`/`lblDerechos`/`lblTipoLic`/`lblProteccion`, `lblAtencion`, `pnlBotonesSoporte`, `cardTecnico`, `cardMovil`, `lblGuiaMovil`, `pnlMovilAcciones`, `btnCopiarUrlMovil`)
- Test: `restaurante-swing/src/test/java/Vista/SolapesUiAcercaDeTest.java`; habilitar `SolapesUiCaracterizacionTest`

**Causa raíz real:** Las **4** tarjetas de `initAcercaDe()` fijan `setMaximumSize(950, alto)` (`:9668` = 180, `:9714` = 240, `:9871` = 180, `:9909` = 295). A 150 % las tarjetas requieren más alto, `BoxLayout` Y_AXIS comprime `CENTER` y `pnlBotonesSoporte` (SOUTH) se pinta encima de `lblAtencion`. Además `lblAppSubtitulo` (`:9694`) pierde 30 px, `btnCopiarUrlMovil` (`:9934`) pierde 46 px y `badgeLicencia` roza `lblLicenciaTitulo` (96 px²).

- [ ] **Step 1: Failing test** `SolapesUiAcercaDeTest#acercaDeSinSolapesNiRecortes()`: tamaños `{(1024,640),(1366,768),(2732,768)}` × `{150,100}`, pestaña «Acerca de»; recorrer el `JScrollPane` vertical de `panelAcercaDe` en pasos de `viewport.height` (para auditar `cardHero`, `cardLicencia`, `cardSoporte`, `cardTecnico` **y** `cardMovil`) → `informe(...) == ""`.
- [ ] **Step 2:** Correr → FAIL (reproduce `Copiar Correo`, `Escribir Correo`, `Copiar URL Móvil`, `lblAppSubtitulo`).
- [ ] **Step 3: Implementar:**
  - Helper local `private static void limitarSoloAncho(JPanel p, int maxW)` que anula `getMaximumSize()` devolviendo `new Dimension(maxW, p.getPreferredSize().height)` — aplicarlo a `cardHero`, `pnlFilaMedia`, `cardTecnico` y `cardMovil`.
  - `pnlLicenciaHeader`: cambiar a `WrapLayout(FlowLayout.LEFT, 8, 4)` (el badge pasa abajo si no cabe).
  - `lblAppSubtitulo`, `lblProteccion` (poner `"Seguridad:"` en `JLabel` bold encima), `lblAtencion`, y si a 1024 también desbordan `lblTitular`/`lblDerechos`/`lblTipoLic`: usar `AjusteTextoUi.crearTextoEnvolvente(...)`.
  - `pnlBotonesSoporte` y `pnlMovilAcciones`: `WrapLayout(FlowLayout.LEFT, 8, 4)`.
  - `btnCopiarCorreo`, `btnContactar` y `btnCopiarUrlMovil`: `AjusteTextoUi.ajustarBotonAlTexto(b, 100, 34)` (se reajustarán tras `EscalaTexto.aplicar` en `aplicarEscalaTextoSistema`).
  - `lblGuiaMovil` (`:9929`): comprobar que dentro de `cardMovil` sin tope de alto no tenga `RECORTE_VERTICAL`; si lo tiene, usar `crearTextoEnvolvente` o HTML con `width` dinámico.
  - Si Task 7 aún no añadió `AjusteTextoUi.reajustarBotonesMarcados(getContentPane(), excluidosSplit)` al final de `aplicarEscalaTextoSistema()`, añadirlo aquí.
- [ ] **Step 4:** `SolapesUiAcercaDeTest` + quitar `@Disabled` de `SolapesUiCaracterizacionTest` (invertir a «0 solapes en Acerca de») → PASS.
- [ ] **Step 5: Commit** `fix(ui): Acerca de sin tope de alto ni botones sobre el texto (H2)`

---

### Task 5: H1 — Login: pie reservado y contenido desplazable

**Files:**
- Modify: `src/Vista/FrmLogin.java` (`crearPanelBienvenida`, l. 99-183)
- Test: `restaurante-swing/src/test/java/Vista/SolapesUiLoginTest.java`

**Causa raíz:** `contenido` está en `BorderLayout.NORTH` con struts 72/17/18 (632 px) y se pinta encima del pie (`SOUTH`, `"Una experiencia simple, cada día."`). `"Panel de administración"` pierde 6 px.

- [ ] **Step 1: Failing test** `SolapesUiLoginTest#panelBienvenidaSinSolapes()`: tamaños `{(850,560),(980,620),(1350,728)}` × `{150,125,100}` → `analizar(login.getContentPane())` vacío; verificar que el pie queda debajo del viewport del contenido y que a `1350×728` / 150 % no aparece scrollbar vertical innecesaria (holgura ≥ 0).
- [ ] **Step 2:** Correr → FAIL.
- [ ] **Step 3: Implementar:**
  - `contenido` pasa a `BorderLayout.CENTER` dentro de un `JScrollPane` transparente (`VERTICAL_SCROLLBAR_AS_NEEDED`, `HORIZONTAL_SCROLLBAR_NEVER`, sin borde, viewport no opaco) usando una clase `private static final class PanelScrollableVertical extends JPanel implements Scrollable` (igual patrón que `PanelAtencionMesasSplit.java:3653`).
  - Reducir struts verticales: `72 → 40`, `17 → 12`, `18 → 12` (para evitar scrollbar innecesaria a 1350×728 / 150 %).
  - `descripcion`: `AjusteTextoUi.crearTextoEnvolvente("Administra tus mesas, pedidos y platos desde un solo lugar.", descripcion.getFont(), descripcion.getForeground())`.
  - Márgenes: `createEmptyBorder(54, 42, 42, 36)` → `createEmptyBorder(44, 30, 28, 22)` (+26 px horizontales para `"Panel de administración"`).
  - `pie`: `createEmptyBorder(10, 0, 0, 0)` para separarlo del área desplazable.
- [ ] **Step 4:** `SolapesUiLoginTest` + `FrmLoginYBootstrapUiTest` → PASS.
- [ ] **Step 5: Commit** `fix(ui): login sin pie sobre la descripción (H1)`

---

### Task 6: H4 — Atención Directa (Split): filas que envuelven, `btnTab` medido y scroll exterior real

**Files:**
- Modify: `src/Vista/Sistema.java` (`envolverConEncabezado`, líneas `:8129-8133` — quitar el `return` temprano que impedía `PanelScrollable` en Split)
- Modify: `src/Vista/PanelAtencionMesasSplit.java`:
  - `pnlFilaTotales`, `pnlFilaOpcionesComanda`, `pnlBotones` (`:685-925`)
  - `btnTab` en `mostrarSalasEnBarra` (`:1090-1095`, `SALON PRINCIPAL (P)` truncado -9 px)
  - Todos los **5** `lblCabeceraMesa.setText(...)` (`:1052, 1483, 1497, 2638, 2793`) + construcción (`:311`)
  - `aplicarEscalaTexto` (`:1573-1609`) y `alturaMinimaOperable()`
- Test: `restaurante-swing/src/test/java/Vista/SolapesUiSplitTest.java`

**Interfaces (Produces):**
- `int PanelAtencionMesasSplit#alturaMinimaOperable()` (package-private) = `pnlCabecera.pref.h + pnlAcciones.pref.h + EscalaTexto.tamano(160) + insets`.
- `java.util.Set<java.awt.Component> PanelAtencionMesasSplit#botonesConWrapperPropio()` (package-private) — para que Task 7 excluya `wrappersBotonesEscala` de `reajustarBotonesMarcados` (cero doble gestión).

- [ ] **Step 1: Failing tests** (`SolapesUiSplitTest`, Sistema vía fixture, pestaña Split, mesa ocupada seleccionada con 2 platos):
  - `splitSinSolapesEn1024_1366_max()`: tamaños × `{150,100}` (recorriendo scroll si aparece a 1024×640) → `informe(...) == ""`, `btnCobrar` visible íntegro tras `scrollRectToVisible`.
  - `botonesSalaSinTruncado()`: `"SALON PRINCIPAL (P)"` no truncado a 150 % en 1024/1366.
  - `totalesLargosYMesoneroLargoNoSePisan()`: mesonero `"María Alejandra Rodríguez de los Santos"`, `"USD $ 12345.67"`, `" | Bs. 11698765.43"` a 1024×640 / 150 % → 0 solapes, 0 truncados.
  - `sinPermisoOperarMesasNoDejaHueco()`: sin `OPERAR_MESAS` → `btnOperacionesMesa` invisible, 0 solapes.
  - `cabeceraMesaTruncaIntencionalmenteYActualizaTooltip()`: tras seleccionar mesa, tooltip == texto completo.
- [ ] **Step 2:** Correr → FAIL.
- [ ] **Step 3: Implementar:**
  - En `Sistema.envolverConEncabezado` (`:8129-8133`): eliminar el `return` temprano de `panelSplitScreen` para que pase por `PanelScrollable` + `JScrollPane` como el resto (cuando el viewport ≥ `alturaMinimaOperable()`, `getScrollableTracksViewportHeight()` devuelve `true` y **no** aparece scrollbar).
  - En `PanelAtencionMesasSplit`:
    - `pnlFilaTotales`: `WrapLayout(FlowLayout.LEFT, 8, 2)` con `pnlMesonero` y `pnlTotales`. **Mantener `cbMesonero.setPreferredSize(new Dimension(EscalaTexto.tamano(168), EscalaTexto.tamano(28)))`** (≥ 200 px a 150 %, exigido por `EscalaTexto150PantallasUiTest:133-135`).
    - `pnlFilaOpcionesComanda`: `WrapLayout(FlowLayout.LEFT, 8, 2)` con `chkImprimirComanda`, `btnOperacionesMesa`, `btnComandasEnviadas` (eliminar `pnlBotonesOpcionesEste`).
    - `pnlBotones`: reemplazar subclase anónima estimada por `new JPanel(new WrapLayout(FlowLayout.RIGHT, 6, 4))`. Conservar `wrappersBotonesEscala` (mantienen `height == 40` a 100 % y margen `+4` a 150 %).
    - `btnTab` (`:1092`): reemplazar `setPreferredSize(new Dimension(132, 30))` por `AjusteTextoUi.ajustarBotonAlTexto(btnTab, 110, 30)`.
    - En `lblCabeceraMesa` (`:311`) llamar `AjusteTextoUi.marcarTruncadoIntencional(lblCabeceraMesa)` y en las **5** líneas (`:1052, 1483, 1497, 2638, 2793`) actualizar `setToolTipText(...)` con el mismo texto.
    - Añadir `alturaMinimaOperable()` y anular `getPreferredSize()`/`getMinimumSize()` solo cuando `getParent() instanceof JViewport` (o en `PanelScrollable` delegando) con alto `alturaMinimaOperable()`.
    - En `aplicarEscalaTexto()`, llamar `AjusteTextoUi.reajustarBotonesMarcados(pnlPestanasSalas, Set.of())` (para `btnTab`).
    - Verificar a 1366×768 / 150 % que los 6 botones de acción siguen en **una sola fila** (regresión cubierta por `EscalaTexto150PantallasUiTest:139-142`).
- [ ] **Step 4:** `./mvnw -q -pl restaurante-swing -am test -Dtest='SolapesUiSplitTest,PanelAtencionMesasSplitUiTest,EscalaTexto150PantallasUiTest,DivisorComandaSplitTest' -Dsurefire.failIfNoSpecifiedTests=false` → PASS.
- [ ] **Step 5: Commit** `fix(ui): Split envuelve filas, mide btnTab y habilita scroll real (H4)`

---

### Task 7: H6 + H7 — Cabecera global (tasa / modo / nombre + icono) y barra de estado

**Files:**
- Modify: `src/Vista/Sistema.java`: barra de estado (`:3000-3060`), `notificarEstadoBd` (`:3063-3080`), `reacomodarComponentes` (`:3086-3135`), `actualizarNombreRestaurante` (`:8985-9003`), `EscalaTexto.java` (solo si se requiere client property de exclusión para `jLabel38`)
- Test: `restaurante-swing/src/test/java/Vista/SolapesUiCromoTest.java`

**Causas raíz verificadas:**
- **H6:** `/Img/titulo.png` mide **96×96 px**. A 1024×640 / 150 %, `wTasa=390` + `wModo=360` consumen **750 de 794 px** (94,5 %), dejando `16 px` reales para `jLabel38`. Vaciar el texto no arregla los 80 px recortados del icono. Además `actualizarNombreRestaurante` (`:9001`) hace `setFont(...)` sin actualizar `PROP_BASE_FONT`, así que `EscalaTexto.aplicar` lo pisa.
- **H7:** `pnlCentro` **ya es** `FlowLayout` (`:3016`) y siempre envuelve si falta ancho. `notificarEstadoBd` (`:3063`) no llama `reacomodarComponentes()`.

- [ ] **Step 1: Failing tests** (`SolapesUiCromoTest`):
  - `cabeceraNoSaleDelPanelConNombreCortoYLargo()`: `"Restaurante RedTeam"` y nombre de 45 chars en `{(1024,640),(1366,768),(2732,768)}` × `{150,100}` (tras subir/bajar escala 2 veces) → `jLabel38` sin `FUERA_DE_PADRE`, sin `SOLAPE` con `panelConmutadorModoGlobal`, icono oculto si `anchoDisp < iconWidth + 8`, y tooltip == nombre completo siempre.
  - `barraEstadoUnaSolaFilaInclusoConBdCaidaYUsuarioLargo()`: usuario `"Administradora Principal de Turno Nocturno"` + `notificarEstadoBd(false)` a 1024×640 / 150 % → `lblEstadoBd` íntegro con `y + h <= pnlBarraEstado.h`, 0 `FUERA_DE_PADRE`, `lblEstadoTasa` oculto solo si no cabe.
- [ ] **Step 2:** Correr → FAIL.
- [ ] **Step 3: Implementar:**
  - **H6 (cabecera responsive):** en `reacomodarComponentes`:
    - `disponibleCab = ancho - anchoBarra - 20`. Si `disponibleCab < 860`, repartir `wTasa` y `wModo` proporcionalmente con pisos `minWTasa = 210`, `minWModo = 220` (sin pisar sus textos clave), reservando espacio real para el título/icono cuando quepa; `xTitulo = xModo + wModo + 8`, `anchoDisp = Math.max(0, ancho - xTitulo - 10)`.
    - Guardar `iconoTituloOriginal` (96×96). Si `anchoDisp < 120`, ocultar icono (`setIcon(null)`) y texto (`setText("")`) — o mostrar una versión escalada `48×48` si `56 <= anchoDisp < 120`; cuando `setText("")` o fuente truncada, marcar `PROP_TRUNCADO_INTENCIONAL` y tooltip = nombre completo.
    - En `actualizarNombreRestaurante`: guardar nombre en `ui.tituloCompleto` y tamaño base por longitud en `ui.tamFuenteBaseTitulo`; actualizar `PROP_BASE_FONT` (o excluir `jLabel38` de `EscalaTexto.aplicar` con client property `escalaTexto.gestionPropia = TRUE`) y llamar `reacomodarComponentes()`. Tope de fuente: `Math.min(52, tamFuenteBase * EscalaTexto.factor())` (evita 72 pt en 110 px de alto).
    - Recalcular con `AjusteTextoUi.tamanoFuenteQueCabe(jLabel38, fuenteBase, 14, tope, anchoDispTexto)`.
  - **H7 (barra de estado sin envoltura):**
    - `pnlBarraEstado`: `BorderLayout(8, 0)` con `pnlIzq` en `CENTER` (conteniendo `lblEstadoUsuario` con `AjusteTextoUi.marcarTruncadoIntencional`) y `pnlDerechaUnificada` en `EAST` usando **`BoxLayout(X_AXIS)`** (jamás envuelve): `[lblEstadoTasa, strut(12), lblEstadoBd, strut(12), lblEstadoReloj, strut(8), btnCheatSheetAtajos]`.
    - En `reacomodarComponentes` (y al final de `notificarEstadoBd`): mostrar `lblEstadoTasa` solo si `anchoBarraEstado >= pnlDerechaConTasa.pref.w + 180`; en caso contrario ocultarlo (`setVisible(false)`).
- [ ] **Step 4:** `./mvnw -q -pl restaurante-swing -am test -Dtest='SolapesUiCromoTest,EscalaTexto150PantallasUiTest,HistorialPedidosUiTest' -Dsurefire.failIfNoSpecifiedTests=false` → PASS.
- [ ] **Step 5: Commit** `fix(ui): cabecera responsive (icono/fuente) y barra de estado en una fila (H6 H7)`

---

### Task 8: H5 — Textos truncados por escala + migración de `Respaldos` y `Mesoneros`

**Files:**
- Modify: `src/Vista/Sistema.java`:
  - `aplicarMedidaEstandarBotones` (`:1332`, `:3401-3420`)
  - `aplicarEscalaTextoSistema` (`:1471-1545`)
  - `crearPanelRespaldoConfig` (`:11813-11860`, añadir `JScrollPane` en `:1223-1225`)
  - `crearPanelMesonerosConfig` (`:11863-12025`, añadir `JScrollPane` en `:1226-1228`)
  - `btnEstadoUsuario.setText(...)` (`:12725-12736`) y cualquier otro `setText` dinámico de botones marcados (`grep -n "setText(" src/Vista/Sistema.java` para `btnGenerarPedido`, `btnEstadoUsuario`)
  - `txtInfoModos` (`:1174-1186`) — verificar `RECORTE_VERTICAL` a 150 % y ajustar alto si hace falta
- Test: `restaurante-swing/src/test/java/Vista/SolapesUiTextosTest.java`

**Causas raíz verificadas:**
- `:1332` `aplicarMedidaEstandarBotones` congela `setPreferredSize` con fuente **normal a 100 %**; `:1383` `solidificarBotones` la vuelve **BOLD**; `:1413` `aplicarEscalaTextoSistema` la escala a **150 %**. Además `BotonSolidoUI.paintText` (`:2875`) no elipsa, así que desborda el borde.
- `reorganizarTomaDePedido()` (`:1595`) ya sacó `btnGenerarPedido` («Realizar Pedido») del `GroupLayout` hacia `bloqueTotal` (`FlowLayout.RIGHT`), por lo que no hay que editar el `GroupLayout` para él — solo no congelar su ancho antes de escalar.
- `crearPanelMesonerosConfig` (`:12014-12023`) usa `null` layout con `scrollTabla.setBounds(15, 180, ...)` fijo en `componentResized`, y ni `Respaldos` ni `Mesoneros` están en `JScrollPane`.

- [ ] **Step 1: Failing test** `SolapesUiTextosTest#ningunTextoTruncadoNoIntencional()`: 13 pestañas + 5 subpestañas de *Datos de la Empresa* + 3 de *Dashboard*, tamaños `{(1366,768),(2732,768)}` × `{150,125,100}` → 0 `TEXTO_TRUNCADO` y 0 `RECORTE_VERTICAL`. Aserción explícita sobre los textos de `auditoria.txt`:
  `"Realizar Pedido"`, `"Cambiar contraseña"`, `"Limpiar Campos"`, `"Limpiar campos"`, `"Guardar cambios"`, `"Crear Respaldo Ahora (.sql)"`, `"Restaurar Copia (.sql)"`, `"Copiar Correo"`, `"Escribir Correo"`, `"Copiar URL Móvil"`, `"Aplicar al plato"`, `"Exportar PDF"`, `"Informe PDF"`, `"Por Producto"`, `"Ver Facturas"`, `"Vacaciones"`, `"Modificar"`, `"Guardar"`, `"Desactivar"`, `"Reactivar"`, `"Nombre Completo *:"`, `"Cédula / Documento *:"`, `"PIN PWA * (4-40 dígitos):"`, `"Gestión de Mesoneros / Personal de Atención"`, `"Copias de Seguridad y Restauración de Base de Datos"`, `"Sistema de Gestión Gastronómica & Punto de Venta (POS)"`.
  Añadir también verificación de `btnEstadoUsuario` al cambiar de `"Desactivar"` a `"Reactivar"` a 150 %, y de `txtInfoModos` / `txtDesc` por `RECORTE_VERTICAL`.
- [ ] **Step 2:** Correr → FAIL.
- [ ] **Step 3: Implementar:**
  - `aplicarMedidaEstandarBotones`: en lugar de fijar `setPreferredSize/setMinimumSize`, solo llamar `AjusteTextoUi.registrarMedidaEstandar(boton, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR)`. Incluir también botones con icono (excluir glifos `len <= 2` y `excluidos`, pasando `panelSplitScreen.botonesConWrapperPropio()` o excluyendo `panelSplitScreen` y usando sus propias llamadas).
  - `aplicarEscalaTextoSistema`: al final (después de `solidificarBotones`, `EscalaTexto.aplicar` y `escalarContenedorCoordenadas`), llamar `AjusteTextoUi.reajustarBotonesMarcados(getContentPane(), excluidosSplit)`.
  - En los `setText(...)` dinámicos de `btnEstadoUsuario` (`:12725-12736`) y `btnGenerarPedido` (`:6202, 6882, 8794, 13476`), llamar `AjusteTextoUi.ajustarBotonAlTexto(btn, ANCHO_BOTON_ESTANDAR, ALTO_BOTON_ESTANDAR)` tras cambiar el texto.
  - **`crearPanelRespaldoConfig()`** (`:11813-11860`): migrar de `null` layout a `BorderLayout` + `BoxLayout.Y_AXIS` (`lblTitulo`, `AjusteTextoUi.crearTextoEnvolvente(desc, ...)`, fila `WrapLayout` con `btnCrear` y `btnRestaurar` medidos con `ajustarBotonAlTexto`, y `lblRuta` envolvente). Envolver en `JScrollPane` (`tabConfigDerecha.addTab("Base de Datos y Respaldos", ..., crearScrollVerticalLimpio(...))`).
  - **`crearPanelMesonerosConfig()`** (`:11863-12025`): migrar de `null` layout a `BorderLayout(0, 8)` (`NORTH`: título + formulario `GridBagLayout` o `WrapLayout` con campos y sus etiquetas completas + `txtHint` envolvente + fila `WrapLayout` de botones; `CENTER`: `scrollTabla`). **Eliminar el `componentResized` que clavaba `y=180`**. Envolver el panel en `JScrollPane` en `tabConfigDerecha` (igual que `Impresión y Cocina` y `Logo e Ícono`).
  - Nota sobre `txtInfoModos` (`:1174`): si `SolapesUiTextosTest` detecta `RECORTE_VERTICAL` a 150 %, aumentar su alto base de `110` a lo medido y reubicar `lblModoCobroTit` (`:1189`) hacia abajo en `panelImpresionConfig`.
- [ ] **Step 4:** `./mvnw -q -pl restaurante-swing -am test` → PASS.
- [ ] **Step 5: Commit** `fix(ui): botones medidos tras bold+escala y Respaldos/Mesoneros con layout real (H5)`

---

### Task 9: Gate global — matriz de pantallas (scroll por pasos) + diálogos no auditados

**Files:**
- Create: `restaurante-swing/src/test/java/Vista/SolapesUiMatrizTest.java`
- Modify (solo si el test halla defectos): `src/Vista/Dialogo*.java`

- [ ] **Step 1: Test matriz de pestañas** `todasLasPestanasSinHallazgos()`: 13 pestañas + 5 subtabs de *Empresa* + 3 de *Dashboard* × `{(1024,640),(1366,768),(2732,768)}` × `{150,100}`. Para cada `JScrollPane` vertical de la pestaña, **recorrer en pasos de `viewport.height`** hasta el final (cubre la mitad y el pie, no solo arriba y abajo) y acumular todos los hallazgos en una sola aserción.
- [ ] **Step 2: Test matriz de diálogos** `dialogosSinHallazgos()`: reutilizar el armado mock de cada `*UiTest` existente en `restaurante-swing/src/test/java/Vista/` (`DialogoCobroPedido`, `DialogoSeleccionVariantes`, `DialogoConfigurarVariantes`, `DialogoInventario`, `DialogoCambiarMesa`, `DialogoUnirMesas`, `DialogoTransferirItems`, `DialogoDividirCuenta`, `DialogoReasignarMesonero`, `DialogoAnulacionAsistida`, `DialogoVentasPorProducto`, `DialogoCredencialesMysql`, `DialogoAtajosTeclado`, `DialogoGuiaCobro`), no modales (`setModal(false)`), en tamaño por defecto y `1024×640` (si aplica) × `{150,100}` (scroll por pasos si tienen `JScrollPane`).
- [ ] **Step 3:** Por cada hallazgo real, aplicar el patrón P1–P4 del catálogo; **un commit por diálogo**: `fix(ui): <Dialogo> sin solapes a 150 %`.
- [ ] **Step 4:** `./mvnw -q -pl restaurante-swing -am test -Dtest=SolapesUiMatrizTest -Dsurefire.failIfNoSpecifiedTests=false` → PASS **3 corridas seguidas**.
- [ ] **Step 5: Commit** `test(ui): matriz global anti-solapes (pestañas y diálogos)`

---

### Task 10: Verificación integral, evidencia visual y cierre

**Files:**
- Modify: `docs/reporte-solapes-ui-2026-12-28.html` (sección «Estado post-corrección» + antes/después)
- Modify: `bitacora-contexto-produccion.md` (snapshot nuevo)
- Modify: `AGENTS.md` (si cambia el conteo de tests)
- Create: `evidencias/solapes-ui-2026-12-28/post/*.png`

- [ ] **Step 1:** `./mvnw test > /tmp/opencode/solapes_mvn_full.log 2>&1; echo $?` → `0`. Verificar en `restaurante-swing/target/site/jacoco/jacoco.csv` que líneas y ramas del paquete `Vista` son ≥ la línea base de Task 0.
- [ ] **Step 2:**
  - `ant -q compile jar && cp -f dist/Restaurante.jar Restaurante_Ejecutable/Restaurante.jar` → OK.
  - `./mvnw -q -DskipTests package && unzip -l restaurante-swing/target/restaurante-swing-2.0.0-SNAPSHOT.jar | grep -c com/mysql/` → `0`.
  - Si se genera cliente Ant/ejecutable: `unzip -l dist/RestauranteCliente.jar | grep -c com/mysql/` → `0`.
- [ ] **Step 3: Evidencia visual** en Xvfb `:99` contra BD desechable (`restaurante_test` en 3307, nunca la operativa): capturas a 1024×640 y maximizada de login, Acerca de, Split (con mesa ocupada), Historial, Empresa→Mesoneros, Empresa→Respaldos y Usuarios.
- [ ] **Step 4:** Añadir al reporte HTML la tabla `H1–H7 + ControlEscalaTexto + btnTab → estado, commit, test` y las capturas «antes/después». Registrar snapshot en `bitacora-contexto-produccion.md`.
- [ ] **Step 5:** Revisión adversarial final del diff (`git diff`) verificando: EDT, idempotencia de escala, Split en una sola fila a 1366, `uxTituloEncabezado` intacto, cero cambios de lógica de negocio/BD.
- [ ] **Step 6:** `git status --short` + `git ls-files | grep -iE "env|respaldo|log|key|hmac|cred|sql"` limpios; commit `docs(ui): cierre de solapes H1-H7 y escala en encabezados` y `git push origin main`; `GRAPHIFY_BACKEND=none graphify update .`.

---

## Orden y dependencias

```
Task 0 → Task 1 (detector) → Task 2 (WrapLayout + AjusteTextoUi)
        → Task 3 (ControlEscalaTexto en encabezados / H3)
        → Task 4 (H2 Acerca de) → Task 5 (H1 Login) → Task 6 (H4 Split)
        → Task 7 (H6 Cabecera + H7 Barra de estado) → Task 8 (H5 Textos + Respaldos/Mesoneros)
        → Task 9 (matriz + diálogos) → Task 10 (cierre y evidencia)
```
Tasks 3–8 comparten `Sistema.java`: ejecutarlas **en serie**.
