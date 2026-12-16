package Vista;

import Modelo.Config;
import java.awt.Component;
import java.awt.Container;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.UIManager;

/**
 * E2E de las pantallas de Configuración (ítems 03–06 del plan por dependencia):
 * formulario de empresa, tab Impresión y Cocina, tab Logo e Ícono y tab de
 * Respaldos. Válida en monolito y remoto: en remoto el logo se ejercita solo
 * como smoke (persistencia real mono) y Respaldos no se ejecuta (sin driver).
 * Imprime CONFIG_EMPRESA_E2E_OK.
 */
public class ConfiguracionEmpresaE2EVirtual {

    public static void main(String[] args) throws Exception {
        if (!"SI".equals(System.getProperty("e2e.permitir"))) {
            System.err.println("E2E requiere autorización: relanza con -De2e.permitir=SI");
            System.exit(2);
        }
        Path dirE2E = Path.of(System.getenv().getOrDefault("E2E_WORKDIR", System.getProperty("java.io.tmpdir")));
        System.setProperty("user.home", dirE2E.toString());
        System.setProperty("modo.automatizado", "true");
        System.setProperty("PDF_FACTURAS_DIR", dirE2E.resolve("facturas").toString());

        Throwable fallo = null;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            DiaE2ERobot robot = new DiaE2ERobot();

            System.out.println("== [ConfigEmpresa] Paso 1: Login y carga de configuración ==");
            restaurante.Restaurante.lanzarLogin();
            FrmLogin login = robot.esperarVentana(FrmLogin.class);
            robot.edt(() -> { login.setLocationRelativeTo(null); return null; });
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtIdentificador"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_USERNAME"));
            robot.reemplazarTexto((JTextField) robot.campo(login, "txtPass"),
                    SeedBaseE2EVirtual.credencialObligatoria("E2E_LOGIN_PASSWORD"));
            robot.clic((Component) robot.campo(login, "btnIniciar"));
            Sistema sistema = robot.esperarVentana(Sistema.class);
            robot.edt(() -> {
                sistema.setExtendedState(JFrame.MAXIMIZED_BOTH);
                sistema.setVisible(true);
                return null;
            });
            robot.esperar(() -> sistema.isShowing() && sistema.getBtnAtencionDirecta().isShowing(),
                    "Sistema autenticado");
            boolean remoto = robot.edt(() -> robot.campo(sistema, "adaptadorConfigHttp") != null);
            System.out.println("Modo detectado: " + (remoto ? "REMOTO" : "MONOLITO"));
            esperarConf(robot, sistema);

            System.out.println("== [ConfigEmpresa] Paso 2: Datos de la Empresa (validación negativa + guardar mensaje) ==");
            robot.clic((Component) robot.campo(sistema, "btnConfig"));
            JTextField txtRuc = (JTextField) robot.campo(sistema, "txtRucConfig");
            JTextField txtTasa = (JTextField) robot.campo(sistema, "txtTasaConfig");
            JTextField txtMensaje = (JTextField) robot.campo(sistema, "txtMensaje");
            JButton btnActualizar = (JButton) robot.campo(sistema, "btnActualizarConfig");
            robot.esperar(() -> txtRuc.isShowing() && btnActualizar.isShowing(),
                    "formulario de empresa visible");
            String tasaOriginal = robot.edt(txtTasa::getText);
            robot.reemplazarTexto(txtTasa, "0");
            robot.clic(btnActualizar);
            robot.esperar(() -> {
                try {
                    return robot.edt(() -> txtTasa.getClientProperty("ux.alertaPopup") != null
                            || (txtTasa.getToolTipText() != null && !txtTasa.getToolTipText().isBlank()))
                            || cerrarDialogoAvisoSiExiste(robot);
                } catch (Exception ex) {
                    return false;
                }
            }, "aviso por tasa inválida (0)");
            robot.reemplazarTexto(txtTasa, tasaOriginal);
            System.out.println("OK   empresa: validación negativa de tasa <= 0 verificada");

            String mensajeOriginal = robot.edt(txtMensaje::getText);
            String mensajeNuevo = "E2E CONFIG " + (System.nanoTime() % 100000000L);
            robot.reemplazarTexto(txtMensaje, mensajeNuevo);
            robot.clic(btnActualizar);
            robot.esperar(() -> {
                try {
                    Config conf = confDe(robot, sistema);
                    return mensajeNuevo.equals(conf == null ? null : conf.getMensaje());
                } catch (Exception ex) {
                    return false;
                }
            }, "mensaje guardado y reflejado en conf");
            System.out.println("OK   empresa: mensaje persistido (" + mensajeNuevo + ")");

            System.out.println("== [ConfigEmpresa] Paso 3: Impresión y Cocina (combinatoria de checkboxes + indicaciones) ==");
            JTabbedPane tabConfig = (JTabbedPane) robot.campo(sistema, "tabConfigDerecha");
            robot.seleccionarPestaña(tabConfig, "Impresión y Cocina");
            JCheckBox chkComanda = (JCheckBox) robot.campo(sistema, "chkImprimirComandaCocina");
            JCheckBox chkLogoTicket = (JCheckBox) robot.campo(sistema, "chkImprimirLogoTicket");
            JCheckBox chkKds = (JCheckBox) robot.campo(sistema, "chkPantallaCocina");
            javax.swing.JTextArea txtIndicaciones = (javax.swing.JTextArea) robot.campo(sistema, "txtIndicacionesCocina");
            robot.esperar(chkComanda::isShowing, "tab Impresión y Cocina visible");
            boolean comandaOriginal = robot.edt(chkComanda::isSelected);
            boolean logoTicketOriginal = robot.edt(chkLogoTicket::isSelected);
            boolean kdsOriginal = robot.edt(chkKds::isSelected);
            String indicacionesOriginal = robot.edt(txtIndicaciones::getText);
            String indicacionesNuevas = "SIN SAL E2E " + (System.nanoTime() % 10000L);

            robot.clic(chkComanda);
            robot.clic(chkLogoTicket);
            robot.clic(chkKds);
            robot.edt(() -> { txtIndicaciones.setText(indicacionesNuevas); return null; });
            robot.clic(btnActualizar);
            robot.esperar(() -> {
                try {
                    Config conf = confDe(robot, sistema);
                    return conf != null
                            && conf.isImprimirLogoTicket() != logoTicketOriginal
                            && robot.edt(chkComanda::isSelected) != comandaOriginal
                            && robot.edt(chkKds::isSelected) != kdsOriginal
                            && indicacionesNuevas.equals(robot.edt(txtIndicaciones::getText));
                } catch (Exception ex) {
                    return false;
                }
            }, "combinatoria de impresión/KDS/indicaciones persistida");

            // Restaurar valores originales
            robot.clic(chkComanda);
            robot.clic(chkLogoTicket);
            robot.clic(chkKds);
            robot.edt(() -> { txtIndicaciones.setText(indicacionesOriginal == null ? "" : indicacionesOriginal); return null; });
            robot.clic(btnActualizar);
            robot.esperar(() -> {
                try {
                    Config conf = confDe(robot, sistema);
                    return conf != null
                            && conf.isImprimirLogoTicket() == logoTicketOriginal
                            && robot.edt(chkComanda::isSelected) == comandaOriginal
                            && robot.edt(chkKds::isSelected) == kdsOriginal;
                } catch (Exception ex) {
                    return false;
                }
            }, "combinatoria de impresión/KDS restaurada");
            System.out.println("OK   impresión: combinatoria de 3 toggles + indicaciones ejercida y restaurada");

            System.out.println("== [ConfigEmpresa] Paso 4: Logo e Ícono ==");
            robot.seleccionarPestaña(tabConfig, "Logo e Ícono");
            JButton btnCambiarLogo = (JButton) robot.campo(sistema, "btnCambiarLogo");
            JTextField txtRutaLogo = (JTextField) robot.campo(sistema, "txtRutaLogo");
            robot.esperar(btnCambiarLogo::isShowing, "tab Logo visible");
            if (remoto) {
                System.out.println("OK   logo (remoto): tab y botón visibles (persistencia solo monolito)");
            } else {
                Path logo = dirE2E.resolve("logo-e2e.png");
                Files.write(logo, PNG_1X1);
                robot.clic(btnCambiarLogo);
                JDialog chooser = robot.esperarDialogo("Seleccionar Logo del Negocio");
                robot.esperar(chooser::isShowing, "chooser de logo visible");
                JTextField campoArchivo = buscarCampoArchivo(chooser);
                exigir(campoArchivo != null, "campo de archivo del chooser no localizado");
                robot.reemplazarTexto(campoArchivo, logo.toString());
                String txtAbrir = javax.swing.UIManager.getString("FileChooser.openDialogApproveButtonText");
                JButton btnAbrir = txtAbrir != null ? buscarBotonPorTexto(chooser, txtAbrir) : null;
                if (btnAbrir == null) {
                    btnAbrir = buscarBotonPorTexto(chooser, "Abrir");
                }
                if (btnAbrir == null) {
                    btnAbrir = buscarBotonPorTexto(chooser, "Open");
                }
                exigir(btnAbrir != null, "botón Abrir del chooser no localizado");
                robot.clic(btnAbrir);
                robot.esperar(() -> {
                    try {
                        return robot.edt(txtRutaLogo::getText).contains("logo_empresa");
                    } catch (Exception ex) {
                        return false;
                    }
                }, "ruta del logo refleja el archivo elegido");
                robot.clic(btnActualizar);
                robot.esperar(() -> {
                    Config conf = (Config) confDe(robot, sistema);
                    return conf != null && conf.getLogoPath() != null
                            && conf.getLogoPath().contains("logo_empresa");
                }, "logoPath persistido en conf");
                System.out.println("OK   logo: imagen elegida por chooser y persistida");
                JButton btnRestablecer = (JButton) robot.campo(sistema, "btnRestablecerLogo");
                robot.clic(btnRestablecer);
                robot.clic(btnActualizar);
                Thread.sleep(1200);
                System.out.println("OK   logo: restablecido al predeterminado");
            }

            System.out.println("== [ConfigEmpresa] Paso 5: Base de Datos y Respaldos ==");
            robot.seleccionarPestaña(tabConfig, "Base de Datos y Respaldos");
            JButton btnCrear = buscarBotonPorTexto(sistema.getContentPane(), "Crear Respaldo Ahora");
            exigir(btnCrear != null, "botón de crear respaldo no localizado");
            robot.esperar(btnCrear::isShowing, "tab Respaldos visible");
            if (remoto) {
                System.out.println("OK   respaldos (remoto): tab y botón visibles (ejecución solo monolito)");
            } else {
                Path dirRespaldos = Path.of("respaldos");
                long antes = contarSql(dirRespaldos);
                robot.clic(btnCrear);
                robot.esperar(() -> contarSql(dirRespaldos) > antes,
                        "respaldo .sql creado en respaldos/ por la UI");
                System.out.println("OK   respaldo creado por UI (" + contarSql(dirRespaldos) + " archivos)");
            }

            System.out.println("== [ConfigEmpresa] Restaurar mensaje original ==");
            robot.reemplazarTexto(txtMensaje, mensajeOriginal);
            robot.clic(btnActualizar);
            robot.esperar(() -> {
                try {
                    Config conf = confDe(robot, sistema);
                    return mensajeOriginal.equals(conf == null ? null : conf.getMensaje());
                } catch (Exception ex) {
                    return false;
                }
            }, "mensaje original restaurado");

            System.out.println("CONFIG_EMPRESA_E2E_OK");
        } catch (Throwable t) {
            fallo = t;
        } finally {
            fallo = SembradorPlatosUI.cerrarVentanas(fallo);
        }
        if (fallo != null) {
            System.err.println("E2E_FALLO: " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            System.exit(1);
        }
        System.exit(0);
    }

    private static final byte[] PNG_1X1 = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89,
            0, 0, 0, 0x0A, 0x49, 0x44, 0x41, 0x54,
            0x78, (byte) 0x9C, 0x63, 0, 1, 0, 0, 5, 0, 1, 0x0D, 0x0A, 0x2D, (byte) 0xB4,
            0, 0, 0, 0, 0x49, 0x45, 0x4E, 0x44, (byte) 0xAE, 0x42, 0x60, (byte) 0x82
    };

    private static Config confDe(DiaE2ERobot robot, Sistema sistema) {
        try {
            return (Config) robot.campo(sistema, "conf");
        } catch (Exception ex) {
            return null;
        }
    }

    private static void esperarConf(DiaE2ERobot robot, Sistema sistema) throws Exception {
        robot.esperar(() -> confDe(robot, sistema) != null, "conf cargada en Sistema");
    }

    private static long contarSql(Path dir) {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(p -> p.getFileName().toString().endsWith(".sql")).count();
        } catch (IOException ex) {
            return 0;
        }
    }

    private static JTextField buscarCampoArchivo(JDialog chooser) {
        // El campo de nombre es hermano del JLabel "File Name:"/"Nombre de archivo".
        List<javax.swing.JLabel> etiquetas = new ArrayList<>();
        DiaE2ERobot.recolectarComponentes(chooser, javax.swing.JLabel.class, etiquetas);
        for (javax.swing.JLabel etiqueta : etiquetas) {
            String texto = etiqueta.getText() == null ? "" : etiqueta.getText().toLowerCase(java.util.Locale.ROOT);
            if ((texto.contains("file name") || texto.contains("nombre de archivo") || texto.contains("nombre"))
                    && etiqueta.getParent() instanceof Container padre) {
                List<JTextField> hermanos = new ArrayList<>();
                DiaE2ERobot.recolectarComponentes(padre, JTextField.class, hermanos);
                JTextField editable = hermanos.stream()
                        .filter(JTextField::isShowing)
                        .filter(JTextField::isEditable)
                        .findFirst()
                        .orElse(null);
                if (editable != null) {
                    return editable;
                }
            }
        }
        List<JTextField> campos = new ArrayList<>();
        DiaE2ERobot.recolectarComponentes(chooser, JTextField.class, campos);
        return campos.stream()
                .filter(JTextField::isShowing)
                .filter(JTextField::isEditable)
                .findFirst()
                .orElse(null);
    }

    private static JButton buscarBotonPorTexto(Container contenedor, String texto) {
        for (Component comp : contenedor.getComponents()) {
            if (comp instanceof JButton boton && boton.getText() != null && boton.getText().contains(texto)) {
                return boton;
            }
            if (comp instanceof Container hijo) {
                JButton encontrado = buscarBotonPorTexto(hijo, texto);
                if (encontrado != null) {
                    return encontrado;
                }
            }
        }
        return null;
    }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }

    private static boolean cerrarDialogoAvisoSiExiste(DiaE2ERobot robot) {
        try {
            return robot.edt(() -> {
                for (java.awt.Window w : java.awt.Window.getWindows()) {
                    if (w.isShowing() && w instanceof JDialog d) {
                        JButton ok = buscarBotonPorTexto(d, "OK");
                        if (ok == null) ok = buscarBotonPorTexto(d, "Aceptar");
                        if (ok != null) {
                            ok.doClick();
                            return true;
                        }
                    }
                }
                return false;
            });
        } catch (Exception ex) {
            return false;
        }
    }
}
