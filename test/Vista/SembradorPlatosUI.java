package Vista;

import java.awt.Component;
import java.awt.Window;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Locale;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/** Sesión y fichas reutilizables para los E2E de catálogo (solo mouse/teclado).

 Extraído de Platos70IvaMonedaE2EVirtual para compartirla con los seeds
 (SeedBaseE2EVirtual, SeedPlatosCombinatoriaE2EVirtual). Regla inquebrantable:
 todas las operaciones tocan la aplicación por sus controles visibles con
 DiaE2ERobot; jamas DAOs, servicios ni SQL. */
public final class SembradorPlatosUI {

    /** Sesión ya autenticada y maximizada. */
    public record Sesion(DiaE2ERobot robot, Sistema sistema) {}

    /** Ficha de un producto tal como la muestra la UI. incluyeEsperado exige IVA activo. */
    public record Spec(int numero, String nombre, String moneda, boolean aplicaIva,
            boolean incluyeIva, BigDecimal precio, String categoria) {

        public boolean incluyeEsperado() {
            return aplicaIva && incluyeIva;
        }
    }

    /** Manejador de la pestaña Platos abierta en la ventana principal. */
    public static final class FichaPlatos {
        public final Sistema sistema;
        public final DiaE2ERobot robot;
        public final JTable tabla;
        public final JTextField nombre;
        public final JTextField precio;
        public final JComboBox<String> moneda;
        public final JComboBox<?> categoria;
        public final javax.swing.JCheckBox chkAplica;
        public final javax.swing.JCheckBox chkIncluye;
        public final JTextField buscar;
        public final JButton guardar;
        public final JButton nuevo;

        FichaPlatos(Sesion sesion) throws Exception {
            this.sistema = sesion.sistema();
            this.robot = sesion.robot();
            this.tabla = sistema.getTablePlatos();
            this.nombre = sistema.getTxtNombrePlato();
            this.precio = sistema.getTxtPrecioPlato();
            this.moneda = sistema.getCbMonedaBasePlato();
            this.categoria = (JComboBox<?>) robot.campo(sistema, "cbCategoriaFicha");
            this.chkAplica = sistema.getChkAplicaIvaPlato();
            this.chkIncluye = sistema.getChkPrecioIncluyeIvaPlato();
            this.buscar = (JTextField) robot.campo(sistema, "txtBuscarAdminPlatos");
            this.guardar = sistema.getBtnGuardarPlato();
            this.nuevo = sistema.getBtnNuevoPlato();
        }

        /** Escribe y guarda una ficha completa mediante clics y teclado, sin SQL. */
        public void crearPlato(Spec spec) throws Exception {
            robot.clic(nuevo);
            robot.reemplazarTexto(nombre, spec.nombre());
            robot.seleccionarCombo(moneda, spec.moneda());
            robot.reemplazarTexto(precio, spec.precio().toPlainString());
            robot.seleccionarCombo(categoria, spec.categoria());

            if (robot.edt(chkAplica::isSelected) != spec.aplicaIva()) {
                robot.clic(chkAplica);
            }
            if (spec.aplicaIva() && robot.edt(chkIncluye::isSelected) != spec.incluyeIva()) {
                robot.clic(chkIncluye);
            }
            if (!spec.aplicaIva()) {
                exigir(!robot.edt(chkIncluye::isEnabled) || !robot.edt(chkIncluye::isSelected),
                        "la UI bloquea Incluye IVA en producto exento " + spec.numero());
            }
            robot.clic(guardar);
            robot.esperar(() -> filaPorNombre(tabla, spec.nombre()) >= 0,
                    "producto " + spec.numero() + " guardado y visible en la tabla");
        }
    }

    private SembradorPlatosUI() {}

    /** Arranca la aplicación, inicia sesión por la UI y maximiza la ventana.
     Las credenciales vienen del entorno del arnés (E2E_LOGIN_USERNAME/PASSWORD). */
    public static Sesion iniciarSesion(DiaE2ERobot robot, String usuario, String clave) throws Exception {
        restaurante.Restaurante.lanzarLogin();
        javax.swing.JFrame login = robot.esperarVentana(javax.swing.JFrame.class);
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"), usuario);
        robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"), clave);
        robot.clic((Component) robot.campo(login, "btnIniciar"));
        Sistema sistema = robot.esperarVentana(Sistema.class);
        Sistema ventana = sistema;
        robot.edt(() -> {
            ventana.setBounds(0, 0, 1366, 711);
            ventana.setExtendedState(JFrame.MAXIMIZED_BOTH);
            ventana.setVisible(true);
            ventana.toFront();
            return null;
        });
        robot.esperar(() -> ventana.isShowing() && ventana.getBtnPlatos().isShowing(),
                "sesión de Administrador iniciada por la interfaz");
        return new Sesion(robot, sistema);
    }

    /** Lee la tasa visible en la pantalla Configuración (solo lectura, por UI). */
    public static BigDecimal leerTasaDesdeConfiguracion(Sistema sistema, DiaE2ERobot robot) throws Exception {
        robot.clic(sistema.getBtnConfig());
        JTextField tasa = (JTextField) robot.campo(sistema, "txtTasaConfig");
        robot.esperar(() -> tasa.isShowing() && tasa.getText().trim().matches("[0-9]+(?:\\.[0-9]+)?"),
                "tasa visible en la pantalla Configuración");
        BigDecimal valor = new BigDecimal(robot.edt(tasa::getText).trim());
        exigir(valor.signum() > 0, "tasa de cambio positiva leída desde la UI");
        return valor;
    }

    /** Configuración empresarial + tasa + IVA, todo por UI. Funciona en BD virgen
     (escribe RUC, nombre, teléfono, dirección y mensaje porque la ficha los exige)
     y es idempotente (repetir los mismos valores no muestra el diálogo de tasa). */
    public static void configurarBasePorInterfaz(Sesion sesion, BigDecimal tasa, BigDecimal iva) throws Exception {
        DiaE2ERobot robot = sesion.robot();
        Sistema sistema = sesion.sistema();
        robot.clic(sistema.getBtnConfig());
        int indiceConfig = sistema.getJTabbedPane1().indexOfTab("Configuración");
        if (indiceConfig < 0) indiceConfig = 6;
        final int tab = indiceConfig;
        robot.esperar(() -> sistema.getJTabbedPane1().getSelectedIndex() == tab,
                "pestaña de configuración visible");

        JTextField campoTasa = (JTextField) robot.campo(sistema, "txtTasaConfig");
        JTextField campoIva = (JTextField) robot.campo(sistema, "txtIvaConfig");
        JTextField campoNombre = (JTextField) robot.campo(sistema, "txtNombreConfig");
        // En BD virgen la ficha carga IVA=16 por defecto con tasa/nombre vacíos
        // (sin fila de config); lo esencial aquí es ver la ficha montada.
        robot.esperar(campoIva::isShowing, "pestaña de configuración cargada en pantalla");

        // Datos empresariales: la ficha los exige antes de guardar (BD virgen.
        // Se teclean en campos vacíos; si llegan cargados se respeta su valor).
        JTextField campoRuc = (JTextField) robot.campo(sistema, "txtRucConfig");
        JTextField campoTelefono = (JTextField) robot.campo(sistema, "txtTelefonoConfig");
        JTextField campoDireccion = (JTextField) robot.campo(sistema, "txtDireccionConfig");
        JTextField campoMensaje = (JTextField) robot.campo(sistema, "txtMensaje");
        if (campoRuc.getText().trim().isEmpty()) robot.reemplazarTexto(campoRuc, "J-12345678-0");
        if (campoNombre.getText().trim().isEmpty()) robot.reemplazarTexto(campoNombre, "Restaurante E2E");
        if (campoTelefono.getText().trim().isEmpty()) robot.reemplazarTexto(campoTelefono, "0414-0000000");
        if (campoDireccion.getText().trim().isEmpty()) robot.reemplazarTexto(campoDireccion, "Caracas - Venezuela");
        if (campoMensaje.getText().trim().isEmpty()) robot.reemplazarTexto(campoMensaje, "Datos de prueba E2E");

        robot.reemplazarTexto(campoTasa, tasa.toPlainString());
        robot.reemplazarTexto(campoIva, iva.toPlainString());
        exigir(decimalIgual(robot.texto(campoTasa), tasa) && decimalIgual(robot.texto(campoIva), iva),
                "campos de tasa e IVA reciben los valores por teclado");

        JComboBox<?> salida = (JComboBox<?>) robot.campo(sistema, "cbModoSalidaConfig");
        robot.seleccionarCombo(salida, "Tickera Térmica (Directa 80mm)");
        javax.swing.JCheckBox imprimirComanda = (javax.swing.JCheckBox) robot.campo(sistema, "chkImprimirComandaCocina");
        if (robot.edt(imprimirComanda::isSelected)) robot.clic(imprimirComanda);

        robot.clic((Component) robot.campo(sistema, "btnActualizarConfig"));
        confirmarDialogoSiExiste(robot, "Confirmar cambio de tasa global");
        robot.esperar(() -> decimalIgual(campoTasa.getText(), tasa) && decimalIgual(campoIva.getText(), iva),
                "configuración visible con tasa " + tasa + " e IVA " + iva);
    }

    /** Crea la categoría si aún no existe (idempotente); comprueba por pantalla. */
    public static void crearCategoriaPorInterfaz(Sesion sesion, String categoria) throws Exception {
        DiaE2ERobot robot = sesion.robot();
        Sistema sistema = sesion.sistema();
        robot.clic((Component) robot.campo(sistema, "btnCategorias"));
        JList<?> lista = (JList<?>) robot.campo(sistema, "listaCategorias");
        JTextField nombre = (JTextField) robot.campo(sistema, "txtNombreCategoria");
        JComboBox<?> color = (JComboBox<?>) robot.campo(sistema, "cbColorCategoria");
        JButton guardar = (JButton) robot.campo(sistema, "btnGuardarCategoria");
        robot.esperar(() -> color.getItemCount() > 0, "paleta de colores cargada en el combo");
        if (listaContiene(lista, categoria)) {
            return;
        }
        robot.reemplazarTexto(nombre, categoria);
        robot.seleccionarComboPorIndice(color, 0);
        robot.clic(guardar);
        robot.esperar(() -> listaContiene(lista, categoria),
                "categoría creada y visible desde la pantalla Categorías: " + categoria);
    }

    /** Abre la pestaña Platos y devuelve el manejador de la ficha. */
    public static FichaPlatos abrirFichaPlatos(Sesion sesion, String mensajeEspera) throws Exception {
        sesion.robot().clic(sesion.sistema().getBtnPlatos());
        FichaPlatos ficha = new FichaPlatos(sesion);
        ficha.robot.esperar(() -> ficha.nombre.isShowing() && ficha.tabla.isShowing()
                        && ficha.categoria.getItemCount() > 1,
                mensajeEspera == null ? "ficha de platos y categorías creadas visibles" : mensajeEspera);
        return ficha;
    }

    /** Crea una sala con N mesas por UI (idempotente: si la sala existe, la verifica). */
    public static void crearSalaMesasPorInterfaz(Sesion sesion, String nombreSala, int mesas) throws Exception {
        DiaE2ERobot robot = sesion.robot();
        Sistema sistema = sesion.sistema();
        robot.clic((Component) robot.campo(sistema, "btnSala"));
        JTable tabla = (JTable) robot.campo(sistema, "tableSala");
        robot.esperar(tabla::isShowing, "tabla de salas visible");
        if (filaPorTextoModelo(tabla, 1, nombreSala) >= 0) {
            exigirMesasEnTabla(tabla, nombreSala, mesas);
            return;
        }
        robot.clic((Component) robot.campo(sistema, "btnNuevoSala"));
        JTextField nombre = (JTextField) robot.campo(sistema, "txtNombreSala");
        JTextField cantidad = (JTextField) robot.campo(sistema, "txtMesas");
        robot.reemplazarTexto(nombre, nombreSala);
        robot.reemplazarTexto(cantidad, String.valueOf(mesas));
        robot.clic((Component) robot.campo(sistema, "btnRegistrarSala"));
        robot.esperar(() -> filaPorTextoModelo(tabla, 1, nombreSala) >= 0,
                "sala de " + mesas + " mesas registrada desde el formulario");
        exigirMesasEnTabla(tabla, nombreSala, mesas);
    }

    /** Crea una barra con N puestos por UI (idempotente: si la barra existe, la verifica). */
    public static void crearSalaBarraPorInterfaz(Sesion sesion, String nombreBarra, int puestos) throws Exception {
        DiaE2ERobot robot = sesion.robot();
        Sistema sistema = sesion.sistema();
        robot.clic((Component) robot.campo(sistema, "btnSala"));
        JTable tabla = (JTable) robot.campo(sistema, "tableSala");
        robot.esperar(tabla::isShowing, "tabla de salas visible");
        if (filaPorTextoModelo(tabla, 1, nombreBarra) >= 0) {
            exigirMesasEnTabla(tabla, nombreBarra, puestos);
            return;
        }
        robot.clic((Component) robot.campo(sistema, "btnNuevoSala"));
        JTextField nombre = (JTextField) robot.campo(sistema, "txtNombreSala");
        JTextField cantidad = (JTextField) robot.campo(sistema, "txtMesas");
        JComboBox<?> tipo = (JComboBox<?>) robot.campo(sistema, "cbTipoSala");
        robot.reemplazarTexto(nombre, nombreBarra);
        robot.reemplazarTexto(cantidad, String.valueOf(puestos));
        robot.seleccionarCombo(tipo, "BARRA");
        robot.clic((Component) robot.campo(sistema, "btnRegistrarSala"));
        robot.esperar(() -> filaPorTextoModelo(tabla, 1, nombreBarra) >= 0,
                "barra de " + puestos + " puestos registrada desde el formulario");
        exigirMesasEnTabla(tabla, nombreBarra, puestos);
    }

    /* ---------- Verificación de fila y ficha (lógica de Platos70, compartida) ---------- */

    /** Fila del modelo cuya columna `columnaModelo` contiene el texto. */
    public static int filaPorTextoModelo(JTable tabla, int columnaModelo, String texto) {
        for (int fila = 0; fila < tabla.getModel().getRowCount(); fila++) {
            Object valor = tabla.getModel().getValueAt(fila, columnaModelo);
            if (valor != null && texto.equalsIgnoreCase(valor.toString())) return fila;
        }
        return -1;
    }

    private static void exigirMesasEnTabla(JTable tabla, String nombreSala, int mesas) throws Exception {
        int fila = filaPorTextoModelo(tabla, 1, nombreSala);
        String cantidad = String.valueOf(tabla.getModel().getValueAt(fila, 2));
        exigir(String.valueOf(mesas).equals(cantidad),
                "la sala " + nombreSala + " muestra " + mesas + " mesas en la tabla de salas");
    }


    public static void comprobarFilaCatalogo(JTable tabla, int fila, Spec spec, BigDecimal tasa) {
        String nombre = String.valueOf(valor(tabla, fila, "nombre"));
        String precio = String.valueOf(valor(tabla, fila, "precio"));
        String iva = String.valueOf(valor(tabla, fila, "iva")).toLowerCase(Locale.ROOT);
        exigir(nombre.equals(spec.nombre()), "nombre de producto visible coincide: " + spec.numero());
        exigir(precio.contains(spec.precio().toPlainString()), "precio principal visible coincide: " + spec.numero());
        BigDecimal referencia = referencia(spec, tasa);
        if (spec.moneda().equals("VES")) {
            exigir(precio.contains(referencia.toPlainString()), "precio equivalente visible coincide: " + spec.numero());
        }
        boolean gravadoVisible = iva.startsWith("sí") || iva.startsWith("si") || iva.contains("iva");
        exigir(spec.aplicaIva() ? gravadoVisible : iva.contains("exent"),
                "clasificación IVA visible coincide: " + spec.numero());
        exigir(!spec.incluyeEsperado() || iva.contains("inc"), "indicador IVA incluido visible: " + spec.numero());
        exigir(!precio.contains("[!]"), "precio aparece clasificado: " + spec.numero());
    }

    public static void comprobarFicha(DiaE2ERobot robot, Sistema sistema, Spec spec, BigDecimal tasa,
            JComboBox<String> moneda, JTextField precio, JComboBox<?> categoria,
            javax.swing.JCheckBox chkAplica, javax.swing.JCheckBox chkIncluye) throws Exception {
        exigir(spec.moneda().equals(robot.edt(moneda::getSelectedItem)), "moneda guardada visible en ficha: " + spec.numero());
        exigir(decimalIgual(robot.edt(precio::getText), spec.precio()), "precio guardado visible en ficha: " + spec.numero());
        exigir(robot.edt(chkAplica::isSelected) == spec.aplicaIva(), "IVA guardado visible en ficha: " + spec.numero());
        exigir(robot.edt(chkIncluye::isSelected) == spec.incluyeEsperado(), "IVA incluido visible en ficha: " + spec.numero());
        Object categoriaSeleccionada = robot.edt(categoria::getSelectedItem);
        exigir(categoriaSeleccionada != null && spec.categoria().equals(categoriaSeleccionada.toString()),
                "categoría guardada visible en ficha: " + spec.numero());

        String ref = robot.edt(sistema.getLblPrecioReferenciaPlato()::getText);
        String esperado = "Ref: " + (spec.moneda().equals("USD") ? "Bs. " : "$ ") + referencia(spec, tasa);
        exigir(esperado.equals(ref), "conversión visible desde la ficha coincide: " + spec.numero());
    }

    /** SCROLL + clic de celda nombre y espera que la ficha muestre ese producto. */
    public static void seleccionarFilaEnTabla(DiaE2ERobot robot, JTable tabla, int fila, String nombreEsperado,
            JTextField campoNombre) throws Exception {
        int columnaNombre = columna(tabla, "nombre");
        robot.desplazarAVista(tabla, tabla.getCellRect(fila, columnaNombre, true));
        robot.clicCelda(tabla, fila, columnaNombre);
        robot.esperar(() -> nombreEsperado.equals(robotTexto(robot, campoNombre)),
                "ficha seleccionada para " + nombreEsperado);
    }

    public static BigDecimal referencia(Spec spec, BigDecimal tasa) {
        return (spec.moneda().equals("USD")
                ? spec.precio().multiply(tasa)
                : spec.precio().divide(tasa, 2, RoundingMode.HALF_UP))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public static boolean decimalIgual(String texto, BigDecimal esperado) {
        try {
            return new BigDecimal(texto.trim()).compareTo(esperado) == 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public static String robotTexto(DiaE2ERobot robot, JTextField campo) {
        try {
            return robot.edt(campo::getText);
        } catch (Exception ex) {
            return "";
        }
    }

    public static int filaPorNombre(JTable tabla, String nombre) {
        int columna = columna(tabla, "nombre");
        for (int fila = 0; fila < tabla.getRowCount(); fila++) {
            Object valor = valor(tabla, fila, columna);
            if (valor != null && nombre.equalsIgnoreCase(valor.toString())) return fila;
        }
        return -1;
    }

    public static int columna(JTable tabla, String fragmento) {
        for (int columna = 0; columna < tabla.getColumnCount(); columna++) {
            String encabezado = tabla.getColumnName(columna).toLowerCase(Locale.ROOT);
            boolean nombrePlato = "nombre".equalsIgnoreCase(fragmento)
                    && (encabezado.contains("plato") || encabezado.contains("descrip"));
            if (encabezado.contains(fragmento.toLowerCase(Locale.ROOT)) || nombrePlato) return columna;
        }
        throw new AssertionError("No se encontró la columna visible: " + fragmento);
    }

    public static Object valor(JTable tabla, int fila, String encabezado) {
        return valor(tabla, fila, columna(tabla, encabezado));
    }

    public static Object valor(JTable tabla, int fila, int columna) {
        int modeloFila = tabla.convertRowIndexToModel(fila);
        int modeloColumna = tabla.convertColumnIndexToModel(columna);
        return tabla.getModel().getValueAt(modeloFila, modeloColumna);
    }

    public static boolean listaContiene(JList<?> lista, String valor) {
        for (int i = 0; i < lista.getModel().getSize(); i++) {
            Object elemento = lista.getModel().getElementAt(i);
            if (elemento != null && valor.equals(elemento.toString())) return true;
        }
        return false;
    }

    /** Confirma el diálogo solo si aparece; en reejecución idempotente no sale. */
    public static void confirmarDialogoSiExiste(DiaE2ERobot robot, String tituloParcial) throws Exception {
        long limite = System.currentTimeMillis() + 2000;
        boolean aparecio = false;
        while (System.currentTimeMillis() < limite && !aparecio) {
            aparecio = Boolean.TRUE.equals(robot.edt(() -> Arrays.stream(Window.getWindows()).anyMatch(w ->
                    w.isShowing() && w instanceof JDialog d && d.getTitle() != null
                            && d.getTitle().contains(tituloParcial))));
            if (!aparecio) Thread.sleep(100);
        }
        if (aparecio) {
            robot.tecla(java.awt.event.KeyEvent.VK_ENTER);
        }
    }

    /** Cierra todas las ventanas abiertas (cierre limpio del E2E). */
    public static Throwable cerrarVentanas(Throwable errorActual) {
        try {
            SwingUtilities.invokeAndWait(() -> {
                for (Window abierta : Window.getWindows()) abierta.dispose();
            });
        } catch (Throwable cierre) {
            if (errorActual == null) return cierre;
            errorActual.addSuppressed(cierre);
            return errorActual;
        }
        return errorActual;
    }

    public static void exigir(boolean condicion, String mensaje) {
        if (!condicion) throw new AssertionError(mensaje);
    }
}
