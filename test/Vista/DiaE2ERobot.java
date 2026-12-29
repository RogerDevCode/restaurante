package Vista;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import javax.swing.JTabbedPane;
import javax.imageio.ImageIO;

/** Acciones humanas con Robot y observación de componentes Swing desde el EDT. */
public final class DiaE2ERobot {
    private final Robot robot;

    public DiaE2ERobot() throws Exception {
        robot = new Robot();
        robot.setAutoDelay(12);
        robot.setAutoWaitForIdle(true);
    }

    public void waitForIdle() {
        robot.waitForIdle();
    }

    public <T> T edt(Callable<T> tarea) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) return tarea.call();
        Object[] resultado = new Object[1];
        Throwable[] error = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try { resultado[0] = tarea.call(); }
            catch (Throwable ex) { error[0] = ex; }
        });
        if (error[0] != null) {
            if (error[0] instanceof Exception ex) throw ex;
            if (error[0] instanceof Error ex) throw ex;
            throw new RuntimeException(error[0]);
        }
        @SuppressWarnings("unchecked") T valor = (T) resultado[0];
        return valor;
    }

    public Object campo(Object ventana, String nombre) throws Exception {
        return edt(() -> {
            Field field = ventana.getClass().getDeclaredField(nombre);
            field.setAccessible(true);
            return field.get(ventana);
        });
    }

    public <T extends Window> T esperarVentana(Class<T> tipo) throws Exception {
        return esperarVentana(tipo, v -> true);
    }

    /** Espera la primera ventana visible del tipo y filtro dados (para sesiones concurrentes en misma JVM). */
    public <T extends Window> T esperarVentana(Class<T> tipo, java.util.function.Predicate<T> filtro) throws Exception {
        long limite = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < limite) {
            Optional<T> ventana = edt(() -> Arrays.stream(Window.getWindows())
                    .filter(Window::isShowing).filter(tipo::isInstance).map(tipo::cast)
                    .filter(filtro::test).findFirst());
            if (ventana.isPresent()) return ventana.get();
            Thread.sleep(100);
        }
        throw new AssertionError("No apareció una ventana visible de tipo " + tipo.getSimpleName());
    }

    public void clic(Component componente) throws Exception {
        // Desplazar primero: en paneles con scroll (p. ej. la ficha de plato, 750px)
        // el control puede estar fuera del viewport y nunca aparecer "showing"
        // sin desplazarlo.
        Point objetivo = null;
        for (int intento = 0; intento < 10; intento++) {
            desplazarAVista(componente, new java.awt.Rectangle(0, 0, componente.getWidth(), componente.getHeight()));
            robot.waitForIdle();
            robot.delay(intento == 0 ? 50 : 150);
            esperar(componente::isShowing, "Componente visible antes de interactuar: " + componente);
            Point punto = edt(componente::getLocationOnScreen);
            Dimension tamano = edt(componente::getSize);
            if (tamano.width <= 0 || tamano.height <= 0) {
                throw new AssertionError("El control no tiene área visible para clicar: " + componente);
            }
            java.awt.Dimension screen = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
            int targetX = Math.min(screen.width - 2, Math.max(2, punto.x + tamano.width / 2));
            int targetY = Math.min(screen.height - 2, Math.max(2, punto.y + tamano.height / 2));
            boolean alcanzable = edt(() -> componenteAlcanzableEn(componente, targetX, targetY));
            if (alcanzable) {
                objetivo = new Point(targetX, targetY);
                break;
            }
        }
        if (objetivo == null) {
            Point punto = edt(componente::getLocationOnScreen);
            Dimension tamano = edt(componente::getSize);
            throw new AssertionError("El componente no quedó visible/alcanzable tras scroll y re-layout: "
                    + componente.getClass().getSimpleName() + " bounds=" + componente.getBounds()
                    + " screen=" + punto + " size=" + tamano);
        }
        clicarPunto(objetivo, false);
    }

    private static boolean componenteAlcanzableEn(Component componente, int screenX, int screenY) {
        javax.swing.JRootPane root = javax.swing.SwingUtilities.getRootPane(componente);
        if (root == null) return true;
        java.awt.Point local = new java.awt.Point(screenX, screenY);
        javax.swing.SwingUtilities.convertPointFromScreen(local, root);
        Component profundo = javax.swing.SwingUtilities.getDeepestComponentAt(root, local.x, local.y);
        return profundo == componente
                || (profundo != null && javax.swing.SwingUtilities.isDescendingFrom(profundo, componente));
    }

    /**
     * Desplaza el JViewport ancestro para mostrar el rectángulo dado (en coordenadas
     * del componente). scrollRectToVisible sobre el componente profundo no garantiza
     * mover el viewport: debe llamarse sobre la vista del viewport.
     */
    public void desplazarAVista(Component componente, java.awt.Rectangle rectEnComponente) throws Exception {
        edt(() -> {
            boolean desplazado = false;
            java.awt.Container ancestro = componente.getParent();
            while (ancestro != null) {
                if (ancestro instanceof javax.swing.JViewport viewport
                        && viewport.getView() instanceof javax.swing.JComponent vista) {
                    java.awt.Point origen = javax.swing.SwingUtilities.convertPoint(
                            componente, rectEnComponente.x, rectEnComponente.y, vista);
                    vista.scrollRectToVisible(new java.awt.Rectangle(
                            origen.x, origen.y, rectEnComponente.width, rectEnComponente.height));
                    desplazado = true;
                }
                ancestro = ancestro.getParent();
            }
            if (!desplazado && componente instanceof javax.swing.JComponent jc) {
                jc.scrollRectToVisible(rectEnComponente);
            }
            return null;
        });
        robot.waitForIdle();
    }

    public void clicCelda(JTable tabla, int filaVista, int columnaVista) throws Exception {
        Point punto = puntoCeldaAlcanzable(tabla, filaVista, columnaVista);
        clicarPunto(punto, false);
    }

    private Point puntoCeldaAlcanzable(JTable tabla, int filaVista, int columnaVista) throws Exception {
        for (int intento = 0; intento < 10; intento++) {
            java.awt.Rectangle celdaPrevia = edt(() -> tabla.getCellRect(filaVista, columnaVista, true));
            desplazarAVista(tabla, celdaPrevia);
            robot.waitForIdle();
            robot.delay(intento == 0 ? 30 : 120);
            Point punto = edt(() -> {
                if (!tabla.isShowing() || filaVista < 0 || filaVista >= tabla.getRowCount()
                        || columnaVista < 0 || columnaVista >= tabla.getColumnCount()) {
                    throw new AssertionError("Celda no visible/valida: fila=" + filaVista + ", columna=" + columnaVista
                            + ", filas=" + tabla.getRowCount() + ", columnas=" + tabla.getColumnCount());
                }
                java.awt.Rectangle celda = tabla.getCellRect(filaVista, columnaVista, true);
                Point origen = tabla.getLocationOnScreen();
                return new Point(origen.x + celda.x + celda.width / 2, origen.y + celda.y + celda.height / 2);
            });
            if (edt(() -> componenteAlcanzableEn(tabla, punto.x, punto.y))) {
                return punto;
            }
        }
        java.awt.Rectangle celdaFinal = edt(() -> tabla.getCellRect(filaVista, columnaVista, true));
        Point origenFinal = edt(tabla::getLocationOnScreen);
        Point centroFinal = new Point(origenFinal.x + celdaFinal.x + celdaFinal.width / 2,
                origenFinal.y + celdaFinal.y + celdaFinal.height / 2);
        String diag = edt(() -> {
            javax.swing.JRootPane root = javax.swing.SwingUtilities.getRootPane(tabla);
            java.awt.Point local = new java.awt.Point(centroFinal);
            if (root != null) javax.swing.SwingUtilities.convertPointFromScreen(local, root);
            Component profundo = root == null ? null
                    : javax.swing.SwingUtilities.getDeepestComponentAt(root, local.x, local.y);
            Component padre = tabla.getParent();
            StringBuilder cols = new StringBuilder();
            for (int i = 0; i < tabla.getColumnModel().getColumnCount(); i++) {
                javax.swing.table.TableColumn col = tabla.getColumnModel().getColumn(i);
                cols.append(i).append(':').append(col.getHeaderValue()).append("{w=").append(col.getWidth())
                        .append(",pref=").append(col.getPreferredWidth()).append(",min=").append(col.getMinWidth())
                        .append(",max=").append(col.getMaxWidth()).append("} ");
            }
            return "tablaScreen=" + tabla.getLocationOnScreen() + " size=" + tabla.getSize()
                    + " pref=" + tabla.getPreferredSize()
                    + " visibleRect=" + tabla.getVisibleRect() + " celda=" + celdaFinal
                    + " centro=" + centroFinal + " root=" + (root == null ? "null" : root.getSize())
                    + " profundo=" + (profundo == null ? "null" : profundo.getClass().getName()
                            + " bounds=" + profundo.getBounds())
                    + " padre=" + (padre == null ? "null" : padre.getClass().getName())
                    + " columnas=[" + cols + "]";
        });
        throw new AssertionError("La celda no quedó visible/alcanzable en (" + filaVista + "," + columnaVista
                + ") de " + tabla.getClass().getSimpleName() + "; " + diag);
    }

    /** Doble clic real (historial: la cuenta se carga con doble clic en la fila). */
    public void dobleClicCelda(JTable tabla, int filaVista, int columnaVista) throws Exception {
        Point punto = puntoCeldaAlcanzable(tabla, filaVista, columnaVista);
        clicarPunto(punto, true);
    }

    public void arrastrarBordeColumna(JTable tabla, int colVista, int dx) throws Exception {
        esperar(tabla::isShowing, "Tabla debe estar visible para arrastrar columna");
        Point puntoInicial = edt(() -> {
            Rectangle r = tabla.getTableHeader().getHeaderRect(colVista);
            Point pt = new Point(r.x + r.width - 2, r.y + r.height / 2);
            SwingUtilities.convertPointToScreen(pt, tabla.getTableHeader());
            return pt;
        });

        robot.mouseMove(puntoInicial.x, puntoInicial.y);
        robot.delay(100);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.delay(100);

        for (int i = 1; i <= 10; i++) {
            robot.mouseMove(puntoInicial.x + (dx * i / 10), puntoInicial.y);
            robot.delay(30);
        }
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        robot.waitForIdle();
        robot.delay(200);
    }

    public void seleccionarPestaña(JTabbedPane tabs, int indice) throws Exception {
        esperar(tabs::isShowing, "JTabbedPane debe estar visible");
        Point punto = edt(() -> {
            Rectangle r = tabs.getBoundsAt(indice);
            Point origen = tabs.getLocationOnScreen();
            return new Point(origen.x + r.x + r.width / 2, origen.y + r.y + r.height / 2);
        });
        clicarPunto(punto, false);
        robot.waitForIdle();
        esperar(() -> tabs.getSelectedIndex() == indice, "Pestaña " + indice + " seleccionada");
    }

    public void seleccionarPestaña(JTabbedPane tabs, String titulo) throws Exception {
        esperar(tabs::isShowing, "JTabbedPane debe estar visible");
        int idx = edt(() -> tabs.indexOfTab(titulo));
        if (idx < 0) {
            throw new IllegalArgumentException("No se encontró pestaña con título: " + titulo);
        }
        seleccionarPestaña(tabs, idx);
    }

    public void reemplazarCelda(JTable tabla, int fila, int columna, String valor) throws Exception {
        AssertionError ultimo = null;
        for (int intento = 1; intento <= 3; intento++) {
            String antes = edt(() -> String.valueOf(tabla.getValueAt(fila, columna)));
            Point punto = puntoCelda(tabla, fila, columna);
            clicarPunto(punto, true);
            robot.waitForIdle();
            // El doble clic puede caer antes de que el editor de la celda exista
            // (diálogo cargando, revalidación o primer clic consumido por foco).
            // Esperar isEditing separa "no abrió el editor" de "el modelo rechazó el valor".
            if (!esperarEditorCelda(tabla, 2_000)) {
                String diag = diagnosticoCelda(tabla, fila, columna, valor, antes, intento);
                System.out.println("E2E_DIAG celda sin editor (intento " + intento + "): " + diag);
                ultimo = new AssertionError("La celda no abrió editor de texto; " + diag);
                continue;
            }
            edt(() -> {
                Component editor = tabla.getEditorComponent();
                if (editor != null) editor.requestFocusInWindow();
                return null;
            });
            seleccionarTodoYEscribir(valor);
            String textoEditor = edt(() -> {
                Component editor = tabla.getEditorComponent();
                if (editor instanceof javax.swing.text.JTextComponent t) return t.getText();
                return editor == null ? "<sin editor>" : String.valueOf(editor);
            });
            tecla(KeyEvent.VK_ENTER);
            robot.waitForIdle();
            try {
                esperar(() -> {
                    try {
                        return edt(() -> !tabla.isEditing()
                                && valor.equals(String.valueOf(tabla.getValueAt(fila, columna))));
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                }, "Celda '" + valor + "' editada con teclado real (fila=" + fila + ", col=" + columna + ")",
                        5_000);
                if (intento > 1) {
                    System.out.println("E2E_REINTENTO_CELDA OK tras " + intento + " intentos; antes='" + antes
                            + "', textoEditor='" + textoEditor + "', valorFinal='"
                            + edt(() -> String.valueOf(tabla.getValueAt(fila, columna))) + "'");
                }
                return;
            } catch (AssertionError ex) {
                String diag = diagnosticoCelda(tabla, fila, columna, valor, antes, intento)
                        + ", textoEditorTrasTecleo='" + textoEditor + "'";
                System.out.println("E2E_DIAG fallo celda (intento " + intento + "): " + diag);
                ultimo = new AssertionError(ex.getMessage() + " | " + diag);
            }
        }
        throw ultimo;
    }

    private boolean esperarEditorCelda(JTable tabla, long millis) throws Exception {
        long limite = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < limite) {
            if (edt(tabla::isEditing)) return true;
            Thread.sleep(25);
        }
        return false;
    }

    /** Estado observable de la celda para distinguir fallo de UI/test de un dato inesperado. */
    private String diagnosticoCelda(JTable tabla, int fila, int columna, String esperado,
            String antes, int intento) throws Exception {
        String estado = edt(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append("intento=").append(intento)
                    .append(", fila=").append(fila).append(", col=").append(columna)
                    .append(", esperado='").append(esperado).append('\'')
                    .append(", antes='").append(antes).append('\'')
                    .append(", modeloValor='").append(tabla.getValueAt(fila, columna)).append('\'')
                    .append(", editando=").append(tabla.isEditing())
                    .append(", editandoFila=").append(tabla.getEditingRow())
                    .append(", editandoCol=").append(tabla.getEditingColumn())
                    .append(", seleccion=").append(tabla.getSelectedRow()).append('/').append(tabla.getSelectedColumn())
                    .append(", filas=").append(tabla.getRowCount())
                    .append(", columnas=").append(tabla.getColumnCount())
                    .append(", showing=").append(tabla.isShowing())
                    .append(", enabled=").append(tabla.isEnabled())
                    .append(", bounds=").append(tabla.getBounds())
                    .append(", screen=").append(tabla.getLocationOnScreen())
                    .append(", size=").append(tabla.getSize());
            Rectangle celda = tabla.getCellRect(fila, columna, true);
            sb.append(", celdaRect=").append(celda)
                    .append(", celdaVisible=").append(tabla.getVisibleRect().intersects(celda));
            Component editor = tabla.getEditorComponent();
            sb.append(", editor=").append(editor == null ? "<null>" : editor.getClass().getSimpleName());
            if (editor instanceof javax.swing.text.JTextComponent t) sb.append("['").append(t.getText()).append("']");
            Component foco = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            sb.append(", foco=").append(foco == null ? "<null>" : foco.getClass().getSimpleName());
            if (foco != null) {
                sb.append('#').append(foco.getName());
                Container padreFoco = foco.getParent();
                sb.append(", focoPadre=").append(padreFoco == null ? "<null>"
                        : padreFoco.getClass().getSimpleName() + "#" + padreFoco.getName());
            }
            Container ancestro = tabla.getParent();
            while (ancestro != null) {
                if (ancestro instanceof javax.swing.JViewport vp) {
                    sb.append(", viewport[vista=")
                            .append(vp.getView() == null ? "-" : vp.getView().getClass().getSimpleName())
                            .append(", pos=").append(vp.getViewPosition())
                            .append(", extent=").append(vp.getExtentSize()).append(']');
                }
                ancestro = ancestro.getParent();
            }
            for (Window ventana : Window.getWindows()) {
                if (!ventana.isShowing()) continue;
                sb.append(", ventana=").append(ventana.getClass().getSimpleName()).append('[')
                        .append(ventana instanceof JDialog d ? d.getTitle() : ventana.getName()).append(']');
            }
            return sb.toString();
        });
        Path captura = capturarPantalla("celda-fallo-" + System.currentTimeMillis() + ".png");
        return estado + ", captura=" + (captura == null ? "<no>" : captura);
    }

    /** Captura de pantalla para diagnóstico; nunca debe tumbar el E2E. */
    private Path capturarPantalla(String nombre) {
        try {
            Path directorio = Path.of(System.getenv().getOrDefault(
                    "E2E_DIAG_DIR", "/tmp/opencode/redteam-e2e-diag"));
            Files.createDirectories(directorio);
            Path archivo = directorio.resolve(nombre);
            ImageIO.write(robot.createScreenCapture(new Rectangle(
                    java.awt.Toolkit.getDefaultToolkit().getScreenSize())), "png", archivo.toFile());
            return archivo;
        } catch (Exception ex) {
            return null;
        }
    }

    public void seleccionarMedioPago(JTable tabla, int fila, String metodo) throws Exception {
        int indice = switch (metodo) {
            case "EFECTIVO_BS" -> 0;
            case "EFECTIVO_USD" -> 1;
            case "TRANSFERENCIA" -> 2;
            case "TARJETA" -> 3;
            case "PAGO_MOVIL" -> 4;
            case "CORTESIA" -> 5;
            default -> throw new IllegalArgumentException("Medio E2E no implementado: " + metodo);
        };
        Point punto = puntoCelda(tabla, fila, 0);
        clicarPunto(punto, true);
        robot.waitForIdle();
        robot.delay(120);
        // El editor de la celda es un combo; su popup pesado ignora el teclado
        // del Robot en Xvfb sin WM, así que se marca el ítem con el mouse.
        boolean elegidoPorMouse = false;
        AssertionError falloEditor = null;
        for (int intento = 0; intento < 3 && !elegidoPorMouse; intento++) {
            falloEditor = null;
            try {
                JComboBox<?> editor = edt(() -> {
                    if (!tabla.isEditing()) return null;
                    if (tabla.getEditorComponent() instanceof JComboBox<?> c) return c;
                    return null;
                });
                if (editor == null) {
                    throw new AssertionError("La celda de pago no abrió su combo editor (fila=" + fila + ")");
                }
                clic(editor);
                esperar(editor::isPopupVisible, "popup del combo de medio de pago abierto", 4_000);
                Point item = puntoDelItem(editor, indice);
                if (item == null) {
                    throw new AssertionError("No se ubicó el ítem " + indice + " dentro del popup del editor");
                }
                clicarPunto(item, false);
                robot.waitForIdle();
                robot.delay(60);
                elegidoPorMouse = edt(() -> !tabla.isEditing());
            } catch (AssertionError errorEditor) {
                falloEditor = errorEditor;
                // Reingresa a edición de la celda para el siguiente intento.
                clicarPunto(puntoCelda(tabla, fila, 0), true);
                robot.waitForIdle();
                robot.delay(100);
            }
        }
        if (!elegidoPorMouse) throw falloEditor;
        robot.waitForIdle();
        esperar(() -> {
            try {
                return edt(() -> !tabla.isEditing()
                        && metodo.equals(String.valueOf(tabla.getValueAt(fila, 0))));
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        }, "Medio de pago '" + metodo + "' elegido con teclado real");
    }

    public void seleccionarCombo(JComboBox<?> combo, String valor) throws Exception {
        int indice = edt(() -> {
            for (int i = 0; i < combo.getItemCount(); i++) {
                if (valor.equalsIgnoreCase(String.valueOf(combo.getItemAt(i)))) return i;
            }
            return -1;
        });
        if (indice < 0) throw new AssertionError("La opción '" + valor + "' no existe en el selector.");
        seleccionarComboPorIndice(combo, indice);
    }

    public void seleccionarComboPorIndice(JComboBox<?> combo, int indice) throws Exception {
        int total = edt(combo::getItemCount);
        if (indice < 0 || indice >= total) {
            throw new AssertionError("Índice de combo fuera de rango: " + indice + " (total=" + total + ")");
        }
        clic(combo);
        boolean abierta = false;
        for (int intento = 0; intento < 3 && !abierta; intento++) {
            robot.delay(140);
            abierta = edt(combo::isPopupVisible);
            if (!abierta && intento == 1) {
                clic(combo);
            }
        }
        if (!abierta) {
            throw new AssertionError("El combo no abrió su lista desplegable con entradas reales.");
        }
        // El clic directo sobre el ítem del popup es estable en cualquier LAF
        // (GTK/Metal paina moitos popups pesados ignoran el teclado del Robot).
        Point item = puntoDelItem(combo, indice);
        if (item != null) {
            robot.waitForIdle();
            try {
                clicarPunto(item, false);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            } finally {
                robot.waitForIdle();
            }
        } else {
            tecla(KeyEvent.VK_HOME);
            for (int i = 0; i < indice; i++) tecla(KeyEvent.VK_DOWN);
            tecla(KeyEvent.VK_ENTER);
            robot.waitForIdle();
        }
        esperar(() -> {
            try {
                return edt(() -> combo.getSelectedIndex() == indice && !combo.isPopupVisible());
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        }, "Opción índice " + indice + " del combo elegida con teclado real");
    }

    /** Coordenada de pantalla del centro del índice pedido dentro de la lista desplegable. */
    private Point puntoDelItem(JComboBox<?> combo, int indice) throws Exception {
        return edt(() -> {
            try {
                javax.swing.plaf.basic.ComboPopup popup =
                        (javax.swing.plaf.basic.ComboPopup) combo.getUI().getAccessibleChild(combo, 0);
                javax.swing.JList<?> lista = popup.getList();
                java.awt.Rectangle rect = lista.getCellBounds(indice, indice);
                if (rect == null) return null;
                Point origen = lista.getLocationOnScreen();
                return new Point(origen.x + rect.x + rect.width / 2,
                        origen.y + rect.y + rect.height / 2);
            } catch (Exception ex) {
                return null;
            }
        });
    }

    public void reemplazarTexto(Component componente, String valor) throws Exception {
        AssertionError fallo = null;
        for (int intento = 0; intento < 3; intento++) {
            clic(componente);
            seleccionarTodo();
            if (valor.isEmpty()) {
                tecla(KeyEvent.VK_BACK_SPACE);
            } else {
                escribir(valor);
            }
            robot.waitForIdle();
            if (!(componente instanceof javax.swing.text.JTextComponent tc)) return;
            final javax.swing.text.JTextComponent campo = tc;
            boolean ok = edt(() -> valor.equals(campo.getText()));
            if (ok) return;
            Thread.sleep(500);
            // Segunda vía: pedir foco dentro del EDT (el clic puede perderlo
            // bajo Xvfb sin gestor de ventanas).
            edt(() -> campo.requestFocusInWindow());
            seleccionarTodo();
            if (valor.isEmpty()) {
                tecla(KeyEvent.VK_BACK_SPACE);
            } else {
                escribir(valor);
            }
            robot.waitForIdle();
            if (edt(() -> valor.equals(campo.getText()))) return;
            String residuo = edt(campo::getText);
            fallo = new AssertionError("Texto '" + valor + "' tecleado con teclado real (residuo='"
                    + residuo + "', intento=" + intento + ")");
        }
        throw fallo;
    }

    public void escribir(String valor) {
        if (valor.chars().allMatch(c -> c < 128)) {
            for (char caracter : valor.toCharArray()) escribirCaracter(caracter);
        } else {
            // El Robot no sabe teclear acentos; un usuario real pega el texto con Ctrl+V.
            java.awt.datatransfer.StringSelection seleccion =
                    new java.awt.datatransfer.StringSelection(valor);
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(seleccion, null);
            robot.delay(60);
            robot.keyPress(KeyEvent.VK_CONTROL);
            robot.keyPress(KeyEvent.VK_V);
            robot.keyRelease(KeyEvent.VK_V);
            robot.keyRelease(KeyEvent.VK_CONTROL);
            robot.delay(120);
        }
    }

    public void tecla(int keyCode) {
        robot.keyPress(keyCode);
        robot.keyRelease(keyCode);
        robot.delay(35);
    }

    public void esperar(BooleanSupplier condicion, String mensaje) throws Exception {
        esperar(condicion, mensaje, 15_000);
    }

    public void esperar(BooleanSupplier condicion, String mensaje, long millis) throws Exception {
        long limite = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < limite) {
            if (edt(condicion::getAsBoolean)) return;
            Thread.sleep(100);
        }
        throw new AssertionError("Timeout: " + mensaje);
    }

    public void mostrarSalaEnMapa(Sistema sistema, String nombreSala) throws Exception {
        clic(sistema.getBtnAtencionDirecta());
        JTabbedPane tabs = sistema.getJTabbedPane1();
        esperar(() -> tabs.indexOfTab("Mesas") >= 0 && tabs.getSelectedIndex() == tabs.indexOfTab("Mesas"),
                "Atención directa muestra el mapa de mesas");

        JPanel panelSalas = (JPanel) campo(sistema, "panelTabsSalasDirecto");
        esperar(() -> buscarBoton(panelSalas,
                b -> b.getText() != null && b.getText().startsWith(nombreSala + " (")) != null,
                "sala de la jornada visible en las pestañas");
    }

    public void seleccionarMesa(Sistema sistema, String nombreSala, int numeroMesa) throws Exception {
        seleccionarMesa(sistema, nombreSala, numeroMesa, false);
    }

    public void seleccionarMesa(Sistema sistema, String nombreSala, int numeroMesa, boolean ocupada) throws Exception {
        // Seleccionar desde los controles visibles del mapa evita depender de
        // coordenadas calculadas para pestañas que pueden quedar fuera del área
        // visible en Xvfb. El test debe probar la ruta real del usuario.
        mostrarSalaEnMapa(sistema, nombreSala);
        JPanel panelSalas = (JPanel) campo(sistema, "panelTabsSalasDirecto");
        JButton botonSala = edt(() -> {
            JButton boton = buscarBoton(panelSalas,
                    b -> b.isShowing() && b.getText() != null
                            && b.getText().startsWith(nombreSala + " ("));
            if (boton == null) throw new AssertionError("La sala no está visible en el mapa: " + nombreSala);
            return boton;
        });
        String prefijo = edt(() -> {
            String texto = botonSala.getText();
            int apertura = texto.lastIndexOf(" (");
            int cierre = texto.lastIndexOf(')');
            if (apertura < 0 || cierre <= apertura) {
                throw new AssertionError("La pestaña de sala no muestra su código: " + texto);
            }
            return texto.substring(apertura + 2, cierre).trim();
        });
        clic(botonSala);

        JPanel panelMesas = (JPanel) campo(sistema, "PanelMesas");
        String codigoMesa = prefijo + "-" + numeroMesa;
        esperar(() -> buscarBoton(panelMesas, b -> botonRepresentaMesa(b, codigoMesa, ocupada)) != null,
                "mesa " + codigoMesa + (ocupada ? " ocupada" : " libre") + " visible en el mapa");
        JButton botonMesa = edt(() -> buscarBoton(panelMesas,
                b -> botonRepresentaMesa(b, codigoMesa, ocupada)));
        if (botonMesa == null) throw new AssertionError("No se encontró la mesa " + codigoMesa + " en el mapa.");
        clic(botonMesa);

        JTabbedPane vista = sistema.getJTabbedPane1();
        String numero = String.valueOf(numeroMesa);
        JTextField mesaSeleccionada = (JTextField) campo(sistema, "txtTempNumMesa");
        JTextField mesaCuenta = (JTextField) campo(sistema, "txtNumMesaFinalizar");
        int tabPedido = vista.indexOfTab("Platos");
        int tabCuenta = vista.indexOfTab("Finalizar Pedido");
        if (tabPedido < 0 || tabCuenta < 0) throw new AssertionError("Faltan pestañas de pedido/cuenta.");
        if (ocupada) {
            esperar(() -> vista.getSelectedIndex() == tabCuenta && numero.equals(mesaCuenta.getText().trim()),
                    "la mesa ocupada " + numeroMesa + " abre su cuenta");
        } else {
            try {
                esperar(() -> vista.getSelectedIndex() == tabPedido && numero.equals(mesaSeleccionada.getText().trim()),
                        "la mesa libre " + numeroMesa + " abre la toma nueva");
            } catch (AssertionError fallo) {
                String diagnostico = edt(() -> {
                    StringBuilder estado = new StringBuilder("tab=").append(vista.getSelectedIndex())
                            .append('/').append(vista.getTitleAt(vista.getSelectedIndex()))
                            .append(", mesaSeleccionada=").append(mesaSeleccionada.getText())
                            .append(", mesaCuenta=").append(mesaCuenta.getText())
                            .append(", idPedido=").append(((JTextField) campo(sistema, "txtIdPedido")).getText());
                    for (Window ventana : Window.getWindows()) {
                        if (ventana.isShowing() && ventana != sistema) {
                            estado.append(", ventana=").append(ventana.getClass().getSimpleName());
                            if (ventana instanceof JDialog dialogo) estado.append('(').append(dialogo.getTitle()).append(')');
                        }
                    }
                    return estado.toString();
                });
                String ruta = System.getenv("E2E_DIAG_SCREENSHOT");
                if (ruta != null && !ruta.isBlank()) {
                    Path captura = Path.of(ruta).resolveSibling(Path.of(ruta).getFileName() + ".mesa.png");
                    if (captura.getParent() != null) Files.createDirectories(captura.getParent());
                    ImageIO.write(robot.createScreenCapture(new Rectangle(
                            java.awt.Toolkit.getDefaultToolkit().getScreenSize())), "png", captura.toFile());
                    diagnostico += ", captura=" + captura;
                }
                throw new AssertionError(fallo.getMessage() + "; " + diagnostico, fallo);
            }
        }
    }

    private static boolean botonRepresentaMesa(JButton boton, String codigoMesa, boolean ocupada) {
        if (!boton.isShowing()) return false;
        String tooltip = boton.getToolTipText();
        String texto = boton.getText();
        if (tooltip == null || texto == null || !tooltip.contains("(" + codigoMesa + ")")) return false;
        return ocupada ? tooltip.startsWith("Mesa Ocupada (")
                : tooltip.startsWith("Mesa ") && tooltip.endsWith("Disponible");
    }

    public void seleccionarPlato(Sistema sistema, String nombrePlato) throws Exception {
        JTextField buscar = (JTextField) campo(sistema, "txtBuscarPlato");
        JTable menu = (JTable) campo(sistema, "tblTemPlatos");
        reemplazarTexto(buscar, nombrePlato);
        esperar(() -> indiceFilaPorTexto(menu, 1, nombrePlato) >= 0, "plato visible en el menú: " + nombrePlato);
        int fila = edt(() -> indiceFilaPorTexto(menu, 1, nombrePlato));
        // La tabla del menú es el control de usuario que agrega el producto.
        clicCelda(menu, fila, 0);
        JTable carrito = (JTable) campo(sistema, "tableMenu");
        esperar(() -> indiceFilaPorTexto(carrito, 1, nombrePlato) >= 0, "plato agregado al carrito: " + nombrePlato);
    }

    public int filaTablaModelo(JTable tabla, int columnaModelo, String valor) throws Exception {
        return edt(() -> indiceFilaPorTexto(tabla, columnaModelo, valor));
    }

    // Fila de VISTA donde se ve actualmente el valor buscado (re-derivable tras refrescos).
    public int filaVistaDeTexto(JTable tabla, int columnaModelo, String valor) throws Exception {
        return edt(() -> indiceFilaPorTexto(tabla, columnaModelo, valor));
    }

    public void irAHistorialPedidos(Sistema sistema) throws Exception {
        int tabHistorial = edt(() -> sistema.getJTabbedPane1().indexOfTab("Historial Pedidos"));
        if (tabHistorial < 0) tabHistorial = 5;
        final int targetTab = tabHistorial;
        Component btnVentas = (Component) campo(sistema, "btnVentas");
        long limite = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < limite) {
            if (edt(() -> sistema.getJTabbedPane1().getSelectedIndex() == targetTab)) {
                return;
            }
            clic(btnVentas);
            Thread.sleep(250);
        }
        String diagnostico = edt(() -> {
            javax.swing.JTabbedPane tabs = sistema.getJTabbedPane1();
            StringBuilder estado = new StringBuilder("tab=")
                    .append(tabs.getSelectedIndex()).append('/')
                    .append(tabs.getTitleAt(tabs.getSelectedIndex()))
                    .append(", btnVentas.enabled=").append(btnVentas.isEnabled())
                    .append(", historial.enabled=").append(tabs.isEnabledAt(targetTab))
                    .append(", btnVentas.showing=").append(btnVentas.isShowing())
                    .append(", btnVentas.bounds=").append(btnVentas.getBounds())
                    .append("@screen=").append(btnVentas.getLocationOnScreen())
                    .append(", screen=").append(java.awt.Toolkit.getDefaultToolkit().getScreenSize());
            for (Window ventana : Window.getWindows()) {
                if (!ventana.isShowing() || ventana == sistema) continue;
                estado.append(", ventana=");
                if (ventana instanceof JDialog dialogo) estado.append(dialogo.getTitle());
                else estado.append(ventana.getClass().getSimpleName());
                java.util.ArrayDeque<Component> pendientes = new java.util.ArrayDeque<>();
                if (ventana instanceof java.awt.Container contenedor) pendientes.add(contenedor);
                while (!pendientes.isEmpty()) {
                    Component actual = pendientes.removeFirst();
                    if (actual instanceof JLabel etiqueta && etiqueta.getText() != null) {
                        estado.append('[').append(etiqueta.getText()).append(']');
                    }
                    if (actual instanceof java.awt.Container contenedor) {
                        java.util.Collections.addAll(pendientes, contenedor.getComponents());
                    }
                }
            }
            return estado.toString();
        });
        String rutaCaptura = System.getenv("E2E_DIAG_SCREENSHOT");
        if (rutaCaptura != null && !rutaCaptura.isBlank()) {
            Path captura = Path.of(rutaCaptura);
            if (captura.getParent() != null) Files.createDirectories(captura.getParent());
            ImageIO.write(robot.createScreenCapture(new Rectangle(
                    java.awt.Toolkit.getDefaultToolkit().getScreenSize())), "png", captura.toFile());
            diagnostico += ", captura=" + captura;
        }
        throw new AssertionError("No se pudo navegar a la pestaña Historial Pedidos; " + diagnostico);
    }

    public void abrirPedidoEnHistorial(Sistema sistema, int idPedido, int mesa) throws Exception {
        irAHistorialPedidos(sistema);
        JTable tabla = sistema.getTablePedidos();
        esperar(() -> indiceFilaPorTexto(tabla, 0, String.valueOf(idPedido)) >= 0,
                "pedido #" + idPedido + " aparece en el historial");
        if (tabla.getColumnCount() == 0) throw new AssertionError("El historial no tiene columnas visibles.");
        String numeroMesa = String.valueOf(mesa);
        JTextField campoMesa = (JTextField) campo(sistema, "txtNumMesaFinalizar");
        // El doble clic Robot es intermitente bajo carga: reintentar hasta
        // que la cuenta quede cargada en la pantalla de caja (tab 4).
        AssertionError ultimoFallo = null;
        for (int intento = 0; intento < 3; intento++) {
            int fila = edt(() -> indiceFilaPorTexto(tabla, 0, String.valueOf(idPedido)));
            if (fila >= 0) dobleClicCelda(tabla, fila, 0);
            try {
                esperar(() -> sistema.getJTabbedPane1().getSelectedIndex() == 4
                                && numeroMesa.equals(campoMesa.getText().trim()),
                        "pedido #" + idPedido + " cargado en pantalla de cuenta para mesa " + mesa, 6_000);
                return;
            } catch (AssertionError e) {
                ultimoFallo = e;
            }
        }
        throw ultimoFallo;
    }

    public void clicarBotonEnDialogo(String titulo, String textoBoton) throws Exception {
        JDialog dialogo = esperarDialogo(titulo);
        esperar(() -> {
            JButton b = buscarBoton(dialogo,
                    btn -> btn.getText() != null && btn.getText().contains(textoBoton));
            return b != null && b.isShowing() && b.getWidth() > 0 && b.getHeight() > 0;
        }, "botón '" + textoBoton + "' visible en diálogo '" + titulo + "'");
        JButton boton = edt(() -> buscarBoton(dialogo,
                b -> b.getText() != null && b.getText().contains(textoBoton)));
        if (boton == null) throw new AssertionError("No se encontró el botón '" + textoBoton + "' en '" + titulo + "'.");
        clic(boton);
    }

    public JDialog esperarDialogo(String tituloParcial) throws Exception {
        return esperarDialogo(tituloParcial, 10_000);
    }

    public JDialog esperarDialogo(String tituloParcial, long millis) throws Exception {
        long limite = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < limite) {
            Optional<JDialog> dialogo = edt(() -> Arrays.stream(Window.getWindows())
                    .filter(Window::isShowing).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                    .filter(d -> d.getTitle() != null && d.getTitle().contains(tituloParcial)).findFirst());
            if (dialogo.isPresent()) return dialogo.get();
            Thread.sleep(100);
        }
        java.util.List<String> abiertas = edt(() -> Arrays.stream(Window.getWindows())
                .filter(Window::isShowing)
                .map(w -> w.getClass().getSimpleName() + "[title=" + (w instanceof java.awt.Dialog d ? d.getTitle() : (w instanceof java.awt.Frame f ? f.getTitle() : "?")) + "]")
                .toList());
        throw new AssertionError("No apareció el diálogo: " + tituloParcial + ". Ventanas visibles: " + abiertas);
    }

    public void llenarDialogoInput(String titulo, String texto) throws Exception {
        JDialog dialogo = esperarDialogo(titulo);
        JTextField entrada = edt(() -> buscarComponente(dialogo, JTextField.class));
        if (entrada == null) throw new AssertionError("No se encontró el campo de entrada en el diálogo " + titulo);
        reemplazarTexto(entrada, texto);
        tecla(KeyEvent.VK_ENTER);
    }

    public void confirmarDialogo(String titulo) throws Exception {
        esperarDialogo(titulo);
        tecla(KeyEvent.VK_ENTER);
    }

    // Acepta el diálogo si aparece; si no (p.ej. la tasa ya coincidía y el
    // asistente no pregunta), sigue sin fallar.
    public void confirmarDialogoSiExiste(String titulo, long millis) throws Exception {
        try {
            esperarDialogo(titulo, millis);
            tecla(KeyEvent.VK_ENTER);
        } catch (AssertionError sinDialogo) {
            System.out.println("[DIALOGO] " + titulo + " no apareció (estado ya correcto): " + sinDialogo.getMessage());
        }
    }

    public String texto(Component componente) throws Exception {
        return edt(() -> {
            if (componente instanceof javax.swing.text.JTextComponent t) return t.getText();
            if (componente instanceof JLabel l) return l.getText();
            if (componente instanceof JButton b) return b.getText();
            if (componente instanceof Window w) return w.getName();
            return componente.toString();
        });
    }

    private void seleccionarTodoYEscribir(String valor) {
        seleccionarTodo();
        escribir(valor);
    }

    private void seleccionarTodo() {
        robot.keyPress(KeyEvent.VK_CONTROL);
        robot.keyPress(KeyEvent.VK_A);
        robot.keyRelease(KeyEvent.VK_A);
        robot.keyRelease(KeyEvent.VK_CONTROL);
        robot.delay(40);
    }

    private void escribirCaracter(char caracter) {
        boolean shift = Character.isUpperCase(caracter) || caracter == '_';
        int codigo;
        if (caracter == '_') codigo = KeyEvent.VK_MINUS;
        else if (caracter == '.') codigo = KeyEvent.VK_PERIOD;
        else if (caracter == '-') codigo = KeyEvent.VK_MINUS;
        else if (caracter == ' ') codigo = KeyEvent.VK_SPACE;
        else switch (caracter) {
            case '+': shift = true; codigo = KeyEvent.VK_EQUALS; break;
            case ':': shift = true; codigo = KeyEvent.VK_SEMICOLON; break;
            case '/': shift = false; codigo = KeyEvent.VK_SLASH; break;
            case '#': shift = true; codigo = KeyEvent.VK_3; break;
            case '%': shift = true; codigo = KeyEvent.VK_5; break;
            case '(': shift = true; codigo = KeyEvent.VK_9; break;
            case ')': shift = true; codigo = KeyEvent.VK_0; break;
            case '*': shift = true; codigo = KeyEvent.VK_8; break;
            case ',': shift = false; codigo = KeyEvent.VK_COMMA; break;
            case '@': shift = true; codigo = KeyEvent.VK_2; break;
            default: codigo = KeyEvent.getExtendedKeyCodeForChar(Character.toUpperCase(caracter));
        }
        if (codigo == KeyEvent.VK_UNDEFINED) throw new IllegalArgumentException("Carácter no soportado por Robot: " + caracter);
        if (shift) robot.keyPress(KeyEvent.VK_SHIFT);
        robot.keyPress(codigo);
        robot.keyRelease(codigo);
        if (shift) robot.keyRelease(KeyEvent.VK_SHIFT);
        robot.delay(10);
    }

    public static <T extends Component> void recolectarComponentes(Container raiz, Class<T> tipo, java.util.List<T> lista) {
        for (Component c : raiz.getComponents()) {
            if (tipo.isInstance(c)) lista.add(tipo.cast(c));
            if (c instanceof Container cont) recolectarComponentes(cont, tipo, lista);
        }
    }

    public void llenarDialogoPassword(String tituloParcial, String clave1, String clave2) throws Exception {
        JDialog dialogo = esperarDialogo(tituloParcial);
        java.util.List<JPasswordField> campos = new java.util.ArrayList<>();
        edt(() -> {
            recolectarComponentes(dialogo, JPasswordField.class, campos);
            return null;
        });
        if (campos.size() < 2) throw new AssertionError("No se encontraron los 2 campos de clave en diálogo " + tituloParcial);
        reemplazarTexto(campos.get(0), clave1);
        reemplazarTexto(campos.get(1), clave2);
        tecla(KeyEvent.VK_ENTER);
    }

    private Point puntoCelda(JTable tabla, int fila, int columna) throws Exception {
        java.awt.Rectangle celdaPrevia = edt(() -> tabla.getCellRect(fila, columna, true));
        desplazarAVista(tabla, celdaPrevia);
        return edt(() -> {
            if (!tabla.isShowing() || fila < 0 || fila >= tabla.getRowCount()
                    || columna < 0 || columna >= tabla.getColumnCount()) {
                throw new AssertionError("Celda no visible/valida: fila=" + fila + ", columna=" + columna);
            }
            java.awt.Rectangle celda = tabla.getCellRect(fila, columna, true);
            Point origen = tabla.getLocationOnScreen();
            return new Point(origen.x + celda.x + celda.width / 2, origen.y + celda.y + celda.height / 2);
        });
    }

    private void clicarPunto(Point punto, boolean doble) {
        robot.mouseMove(punto.x, punto.y);
        robot.delay(50);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        if (doble) {
            robot.delay(70);
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        }
        robot.waitForIdle();
        robot.delay(90);
    }

    private static int indiceFilaPorTexto(JTable tabla, int columnaModelo, String valor) {
        for (int filaVista = 0; filaVista < tabla.getRowCount(); filaVista++) {
            int filaModelo = tabla.convertRowIndexToModel(filaVista);
            Object celda = tabla.getModel().getValueAt(filaModelo, columnaModelo);
            if (valor.equalsIgnoreCase(String.valueOf(celda))) return filaVista;
        }
        return -1;
    }

    private static JButton buscarBoton(Container raiz, java.util.function.Predicate<JButton> criterio) {
        for (Component componente : raiz.getComponents()) {
            if (componente instanceof JButton boton && criterio.test(boton)) return boton;
            if (componente instanceof Container contenedor) {
                JButton encontrado = buscarBoton(contenedor, criterio);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }

    private static <T extends Component> T buscarComponente(Container raiz, Class<T> tipo) {
        for (Component componente : raiz.getComponents()) {
            if (tipo.isInstance(componente)) return tipo.cast(componente);
            if (componente instanceof Container contenedor) {
                T encontrado = buscarComponente(contenedor, tipo);
                if (encontrado != null) return encontrado;
            }
        }
        return null;
    }
}
