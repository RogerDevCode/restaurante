package com.restaurante.launcher;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridLayout;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** Centro de Control Swing para Windows 10/11 (alternativa gráfica sin consola CMD). */
public final class CentroControlLauncherFrame extends JFrame {

    private final Path appDir;
    private final JTextArea txtLog;

    public CentroControlLauncherFrame(Path appDir) {
        this.appDir = Objects.requireNonNull(appDir, "appDir es obligatorio");
        setTitle("Restaurante 2026 — Centro de Control (Java)");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(760, 500);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(10, 10));

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(0, 77, 77));
        header.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        JLabel titulo = new JLabel("Restaurante 2026 — Lanzador y Utilidades Windows");
        titulo.setFont(new Font("Segoe UI", Font.BOLD, 16));
        titulo.setForeground(Color.WHITE);
        JLabel subtitulo = new JLabel("Directorio: " + appDir.toAbsolutePath().normalize());
        subtitulo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        subtitulo.setForeground(new Color(204, 240, 240));
        header.add(titulo, BorderLayout.NORTH);
        header.add(subtitulo, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        JPanel acciones = new JPanel(new GridLayout(4, 2, 10, 10));
        acciones.setBorder(BorderFactory.createEmptyBorder(10, 14, 4, 14));

        acciones.add(crearBoton("Iniciar Sistema (Monolito)", () ->
                ejecutarEnFondo("Iniciando sistema monolítico...", () -> {
                    LanzadorProcesos.iniciarMonolito(appDir, true);
                    return "Restaurante.jar iniciado.";
                })));
        acciones.add(crearBoton("Iniciar Cliente + Backend", () ->
                ejecutarEnFondo("Iniciando Cliente Swing y Backend local...", () -> {
                    LanzadorProcesos.iniciarClienteRemoto(appDir, true, true);
                    return "Cliente Swing conectado al Backend.";
                })));
        acciones.add(crearBoton("Instalar / Proteger .env + Migrar", () ->
                ejecutarEnFondo("Aprovisionando .env, ACL NTFS y migraciones...", () -> {
                    int rc = InstaladorWindowsJava.instalarYMigrar(appDir);
                    return "Instalación/migración finalizada (código " + rc + ").";
                })));
        acciones.add(crearBoton("Actualizar Base de Datos", () ->
                ejecutarEnFondo("Ejecutando migraciones de BD...", () -> {
                    int rc = LanzadorProcesos.ejecutarCliRestaurante(appDir, "--migrate-db");
                    return "Migración completada (código " + rc + ").";
                })));
        acciones.add(crearBoton("Limpiar para Comenzar Hoy", () -> {
            if (confirmar("Se hará un respaldo previo y se limpiarán pedidos/caja del día. ¿Continuar?")) {
                ejecutarEnFondo("Respaldando y limpiando datos operativos...", () -> {
                    EjecutorMantenimientoSql.ejecutarConRespaldoPrevio(appDir, "limpiar_para_comenzar_hoy.sql");
                    return "Limpieza operativa completada con respaldo previo.";
                });
            }
        }));
        acciones.add(crearBoton("Eliminar Ventas y Tickets", () -> {
            if (confirmar("ATENCIÓN: se respaldará y vaciará el historial de ventas/tickets. ¿Continuar?")) {
                ejecutarEnFondo("Respaldando y eliminando ventas/tickets...", () -> {
                    EjecutorMantenimientoSql.ejecutarConRespaldoPrevio(appDir, "eliminar_ventas_y_tickets.sql");
                    return "Eliminación de ventas/tickets completada.";
                });
            }
        }));
        acciones.add(crearBoton("Sembrar Demo 7 Días", () ->
                ejecutarEnFondo("Sembrando datos demo de 7 días...", () -> {
                    int rc = LanzadorProcesos.ejecutarCliRestaurante(appDir, "--seed-demo");
                    return "Sembrado demo finalizado (código " + rc + ").";
                })));
        acciones.add(crearBoton("Listar Impresoras Windows", () ->
                ejecutarEnFondo("Consultando impresoras del sistema...", () -> {
                    List<ServicioImpresoras.InfoImpresora> lista = ServicioImpresoras.listarImpresoras();
                    if (lista.isEmpty()) {
                        return "No se detectaron impresoras instaladas.";
                    }
                    StringBuilder sb = new StringBuilder("Impresoras detectadas:\n");
                    for (var imp : lista) {
                        sb.append("  - ").append(imp.nombre())
                                .append(imp.predeterminada() ? " [PREDETERMINADA]" : "")
                                .append('\n');
                    }
                    return sb.toString().trim();
                })));

        add(acciones, BorderLayout.CENTER);

        txtLog = new JTextArea(8, 60);
        txtLog.setEditable(false);
        txtLog.setFont(new Font("Consolas", Font.PLAIN, 12));
        txtLog.setText("Listo. Seleccione una acción.\n");
        JScrollPane scroll = new JScrollPane(txtLog);
        scroll.setBorder(BorderFactory.createTitledBorder("Registro de ejecución"));
        add(scroll, BorderLayout.SOUTH);
    }

    private JButton crearBoton(String texto, Runnable accion) {
        JButton btn = new JButton(texto);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btn.addActionListener(e -> accion.run());
        return btn;
    }

    private boolean confirmar(String mensaje) {
        return JOptionPane.showConfirmDialog(this, mensaje, "Confirmar acción",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    @FunctionalInterface
    private interface TareaFondo {
        String ejecutar() throws Exception;
    }

    private void ejecutarEnFondo(String mensajeInicio, TareaFondo tarea) {
        agregarLog(mensajeInicio);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return tarea.ejecutar();
            }

            @Override
            protected void done() {
                try {
                    agregarLog("[OK] " + get());
                } catch (Exception ex) {
                    Throwable causa = ex.getCause() != null ? ex.getCause() : ex;
                    agregarLog("[ERROR] " + causa.getMessage());
                    JOptionPane.showMessageDialog(CentroControlLauncherFrame.this,
                            causa.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void agregarLog(String linea) {
        SwingUtilities.invokeLater(() -> {
            txtLog.append(linea + "\n");
            txtLog.setCaretPosition(txtLog.getDocument().getLength());
        });
    }
}
