package infraestructura;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contratos estáticos P0/P1 de instaladores, actualizador, reversión y empaquetadores
 * ejecutados automáticamente en la suite Maven estándar (sin requerir -Plegacy-tests).
 */
class InstaladoresContratosMavenTest {

    private static Path raizProyecto() {
        Path actual = Path.of("").toAbsolutePath().normalize();
        if (Files.isRegularFile(actual.resolve("instalador_inteligente_1clic.ps1"))) {
            return actual;
        }
        Path padre = actual.getParent();
        if (padre != null && Files.isRegularFile(padre.resolve("instalador_inteligente_1clic.ps1"))) {
            return padre;
        }
        fail("No se pudo localizar la raíz del repositorio desde " + actual);
        return actual;
    }

    @Test
    void codificacionYSaltosDeLineaCumplenReglasWindowsYLinux() throws Exception {
        Path root = raizProyecto();
        String[] batVbs = {
            "actualizar_bd.bat", "actualizar_sistema.bat", "revertir_actualizacion.bat",
            "verificar_version_bd.bat", "demo_7dias_windows.bat",
            "eliminar_ventas_y_tickets.bat", "iniciar_backend.bat", "iniciar_cliente.bat",
            "iniciar_restaurante.bat", "iniciar_restaurante_silencioso.vbs",
            "instalacion_completa_un_clic.bat", "instalacion_completa_un_clic_vzla.bat",
            "clean-db.bat", "listar_impresoras.bat", "configurar_tunel_remoto.bat"
        };
        for (String script : batVbs) {
            byte[] bytes = Files.readAllBytes(root.resolve(script));
            assertFalse(bytes.length >= 3 && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF,
                    script + " no debe tener BOM UTF-8");
            for (int i = 0; i < bytes.length; i++) {
                int b = bytes[i] & 0xFF;
                assertTrue(b <= 127, script + " debe ser ASCII puro (byte " + b + " en pos " + i + ")");
                if (b == '\n') {
                    assertTrue(i > 0 && bytes[i - 1] == '\r', script + " debe usar CRLF");
                }
            }
            String txt = new String(bytes, StandardCharsets.US_ASCII);
            assertFalse(txt.toLowerCase(Locale.ROOT).contains("chcp 65001"),
                    script + " no debe contener chcp 65001");
        }

        String[] ps1 = {
            "configurar_mysql.ps1", "demo_7dias_windows.ps1", "generar_restaurante_ejecutable.ps1",
            "instalador_inteligente_1clic.ps1", "actualizar_sistema.ps1", "revertir_actualizacion.ps1"
        };
        for (String script : ps1) {
            byte[] bytes = Files.readAllBytes(root.resolve(script));
            assertTrue(bytes.length >= 3 && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF,
                    script + " debe tener BOM UTF-8");
            assertFalse(bytes.length >= 6 && bytes[3] == (byte) 0xEF && bytes[4] == (byte) 0xBB && bytes[5] == (byte) 0xBF,
                    script + " no debe tener doble BOM UTF-8");
            for (int i = 0; i < bytes.length; i++) {
                if (bytes[i] == '\n') {
                    assertTrue(i > 0 && bytes[i - 1] == '\r', script + " debe usar CRLF");
                }
            }
            String txt = Files.readString(root.resolve(script), StandardCharsets.UTF_8);
            assertTrue(txt.contains("[Console]::OutputEncoding"), script + " debe configurar OutputEncoding");
        }

        String[] sh = {
            "empaquetar_produccion.sh", "generar_restaurante_ejecutable.sh",
            "iniciar_backend.sh", "iniciar_cliente.sh", "iniciar_restaurante.sh",
            "clean-db.sh", "eliminar_ventas_y_tickets.sh"
        };
        for (String script : sh) {
            byte[] bytes = Files.readAllBytes(root.resolve(script));
            for (byte b : bytes) {
                assertNotEquals((byte) '\r', b, script + " debe usar LF puro");
            }
        }
    }

    @Test
    void tresEmpaquetadoresUnificadosSinLicenciaLicNiSnapshots() throws Exception {
        Path root = raizProyecto();
        String[] requeridos = {
            "RestauranteLauncher.jar", "VERSION.txt", "ARTEFACTOS.sha256",
            "LEEME_ACTUALIZACION.txt", "actualizar_sistema.bat", "actualizar_sistema.ps1",
            "revertir_actualizacion.bat", "revertir_actualizacion.ps1", "verificar_version_bd.bat",
            "instalacion_completa_un_clic_vzla.bat", "configurar_tunel_remoto.bat",
            "mantenimiento_avanzado",
            "jackson-core-2.23.0.jar", "jackson-databind-2.23.0.jar", "jackson-annotations-2.23.jar"
        };
        for (String emp : new String[]{
                "generar_restaurante_ejecutable.sh",
                "generar_restaurante_ejecutable.ps1",
                "empaquetar_produccion.sh"}) {
            String txt = Files.readString(root.resolve(emp), StandardCharsets.UTF_8);
            for (String req : requeridos) {
                assertTrue(txt.contains(req), emp + " debe incluir " + req);
            }
            assertFalse(txt.contains("2.0.0-SNAPSHOT"), emp + " no debe hardcodear 2.0.0-SNAPSHOT");
            assertFalse(txt.contains("Restaurante_Ejecutable/licencia.lic"),
                    emp + " no debe copiar licencia.lic dentro del ZIP");
        }
    }

    @Test
    void instaladorActualizadorReversionYVerificadorBlindadosP0() throws Exception {
        Path root = raizProyecto();
        String instPs1 = Files.readString(root.resolve("instalador_inteligente_1clic.ps1"), StandardCharsets.UTF_8);
        assertTrue(instPs1.contains("[switch]$Actualizar"));
        assertTrue(instPs1.contains("Win32_Service"));
        assertTrue(instPs1.contains("esActualizacionExistente"));
        assertTrue(instPs1.contains("49200"));
        assertFalse(instPs1.contains("DELETE, DROP,") || instPs1.contains("GRANT ALL PRIVILEGES ON restaurante"));

        String updPs1 = Files.readString(root.resolve("actualizar_sistema.ps1"), StandardCharsets.UTF_8);
        assertTrue(updPs1.contains("Verify-Sha256Manifest"));
        assertTrue(updPs1.contains("$SourceCanon -ieq $destCanon"));
        assertTrue(updPs1.contains("/api/v1/health"));
        assertFalse(updPs1.contains("/api/v1/salud"));
        assertTrue(updPs1.contains("Protect-ReportText"));
        assertTrue(updPs1.contains("REST2026_CALLER_DESKTOP_B64"));

        String revPs1 = Files.readString(root.resolve("revertir_actualizacion.ps1"), StandardCharsets.UTF_8);
        assertTrue(revPs1.contains("REVERTIR BD"));
        assertTrue(revPs1.contains(".root_secret"));
        assertTrue(revPs1.contains("-AsSecureString"));
        assertFalse(revPs1.contains("--restaurar-respaldo"));

        String verBat = Files.readString(root.resolve("verificar_version_bd.bat"), StandardCharsets.US_ASCII);
        assertTrue(verBat.contains("runtime\\mysql\\bin\\mysql.exe"));
        assertTrue(verBat.contains("--defaults-extra-file="));
        assertFalse(verBat.toLowerCase(Locale.ROOT).contains("chcp 65001"));

        String vzlaBat = Files.readString(root.resolve("instalacion_completa_un_clic_vzla.bat"), StandardCharsets.US_ASCII);
        assertTrue(vzlaBat.contains("--actualizar"));
        assertFalse(vzlaBat.contains("instalar_acceso_directo.ps1"));

        assertTrue(Files.isRegularFile(root.resolve("LEEME_ACTUALIZACION.txt")));
        assertTrue(Files.readAllLines(root.resolve("LEEME_ACTUALIZACION.txt"), StandardCharsets.UTF_8).size() <= 35);
    }
}
