package Vista;

import java.math.BigDecimal;
import java.nio.file.Path;
import javax.swing.UIManager;

/** Seed E2E de arranque: todo por la interfaz, sin SQL.

 Crea en una BD desechable con esquema vacio:
 1. Configuracion empresarial (RUC/nombre/telefono/direccion/mensaje) + tasa 40.0000 + IVA 16.00.
 2. Tres salas estándar para pruebas de modalidades de atención:
    - Sala Principal (prefijo P) con 2 mesas
    - Terraza (prefijo T) con 2 mesas
    - Barra (prefijo B, esBarra=true) con 2 puestos
 3. Categoria "E2ESEED-CAT" y el plato base "E2ESEED-POLLO" (USD 5.00, exento).
 Idempotente: segunda pasada sobre la misma BD no duplica nada. */
public final class SeedBaseE2EVirtual {

    /** Tasa e IVA del seed: precios espejos exactos de la combinatoria de platos. */
    public static final BigDecimal TASA_SEED = new BigDecimal("40.0000");
    public static final BigDecimal IVA_SEED = new BigDecimal("16.00");

    public static final String NOMBRE_SALA = "Sala Principal";
    public static final String NOMBRE_TERRAZA = "Terraza";
    public static final String NOMBRE_BARRA = "Barra";
    public static final int MESAS_POR_SALA = 2;
    public static final String CATEGORIA_SEED = "E2ESEED-CAT";
    public static final String PLATO_BASE = "E2ESEED-POLLO";
    public static final BigDecimal PRECIO_POLLO = new BigDecimal("5.00");

    private SeedBaseE2EVirtual() {}

    public static void main(String[] args) throws Exception {
        DiaE2EFixture.exigirBdAislada();
        String usuario = credencialObligatoria("E2E_LOGIN_USERNAME");
        String clave = credencialObligatoria("E2E_LOGIN_PASSWORD");
        Path workdir = Path.of(System.getenv("E2E_WORKDIR"));
        System.setProperty("modo.automatizado", "true");
        System.setProperty("user.home", workdir.toString());
        System.setProperty("PDF_FACTURAS_DIR", workdir.resolve("facturas").toString());
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());

        DiaE2ERobot robot = new DiaE2ERobot();
        Throwable fallo = null;
        try {
            SembradorPlatosUI.Sesion sesion = SembradorPlatosUI.iniciarSesion(robot, usuario, clave);

            SembradorPlatosUI.configurarBasePorInterfaz(sesion, TASA_SEED, IVA_SEED);
            System.out.println("SEED_BASE_OK  configuracion visible: tasa " + TASA_SEED + " IVA " + IVA_SEED);

            SembradorPlatosUI.crearSalaMesasPorInterfaz(sesion, NOMBRE_SALA, MESAS_POR_SALA);
            SembradorPlatosUI.crearSalaMesasPorInterfaz(sesion, NOMBRE_TERRAZA, MESAS_POR_SALA);
            SembradorPlatosUI.crearSalaBarraPorInterfaz(sesion, NOMBRE_BARRA, MESAS_POR_SALA);
            System.out.println("SEED_BASE_OK  salas: " + NOMBRE_SALA + ", " + NOMBRE_TERRAZA + ", " + NOMBRE_BARRA + " con " + MESAS_POR_SALA + " mesas/puestos cada una");

            SembradorPlatosUI.crearCategoriaPorInterfaz(sesion, CATEGORIA_SEED);
            SembradorPlatosUI.Spec pollo = new SembradorPlatosUI.Spec(0, PLATO_BASE, "USD",
                    false, false, PRECIO_POLLO, CATEGORIA_SEED);
            SembradorPlatosUI.FichaPlatos ficha = SembradorPlatosUI.abrirFichaPlatos(sesion, null);
            if (SembradorPlatosUI.filaPorNombre(ficha.tabla, pollo.nombre()) < 0) {
                ficha.crearPlato(pollo);
            }
            BigDecimal tasa = TASA_SEED;
            SembradorPlatosUI.comprobarFilaCatalogo(ficha.tabla,
                    SembradorPlatosUI.filaPorNombre(ficha.tabla, pollo.nombre()), pollo, tasa);
            SembradorPlatosUI.seleccionarFilaEnTabla(robot, ficha.tabla,
                    SembradorPlatosUI.filaPorNombre(ficha.tabla, pollo.nombre()),
                    pollo.nombre(), ficha.nombre);
            SembradorPlatosUI.comprobarFicha(robot, ficha.sistema, pollo, tasa,
                    ficha.moneda, ficha.precio, ficha.categoria, ficha.chkAplica, ficha.chkIncluye);
            System.out.println("SEED_BASE_OK: sala, mesas, categoria y plato base creados por UI");
        } catch (Throwable error) {
            fallo = error;
        } finally {
            fallo = SembradorPlatosUI.cerrarVentanas(fallo);
        }
        if (fallo != null) {
            System.err.println("SEED_BASE_FALLO: " + fallo.getMessage());
            fallo.printStackTrace(System.err);
            // Sin System.exit el EDT (no-daemon) mantiene la JVM viva tras el fallo
            // y el proceso zombi bloquea el lock de pantalla de corridas siguientes.
            System.exit(1);
        }
        System.exit(0);
    }

    public static String credencialObligatoria(String variable) {
        String valor = System.getenv(variable);
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException("E2E exige la credencial por entorno: " + variable);
        }
        return valor;
    }
}
