package infraestructura;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.*;

/** Contratos estáticos para ramas de instalador que solo se pueden ejecutar en Windows. */
public class InstaladoresSeguridadTest {

    @Test
    public void actualizadorNoEjecutaSqlBaseNiCredencialesRootAlternativas() throws Exception {
        String script = Files.readString(Path.of("actualizar_bd.bat"));

        assertTrue(script.contains("restaurante.Restaurante --migrate-db"));
        assertFalse(script.contains("actualizar_bd.sql"));
        assertFalse(script.contains("mysql.exe"));
        assertFalse(script.contains("-u root"));
        assertTrue(script.contains("pushd \"%APP_DIR%\""));
        assertTrue(script.contains("popd"));
        assertTrue(script.contains("if not \"%JAVA_EXIT%\"==\"0\""));
    }

    @Test
    public void empaquetadorIncluyeElInstaladorUnico() throws Exception {
        String script = Files.readString(Path.of("generar_restaurante_ejecutable.ps1"));
        assertTrue(script.contains("\"instalacion_completa_un_clic.bat\""));
        assertTrue(script.contains("\"instalador_inteligente_1clic.ps1\""));
        assertFalse(script.contains("\"instalar_mysql_y_bd.ps1\""));
        assertFalse(script.contains("\"instalar_acceso_directo.ps1\""));
    }

    @Test
    public void empaquetadoresIncluyenTodosLosInstaladoresYBibliotecasCompletas() throws Exception {
        String[] requeridos = {
            "instalacion_completa_un_clic.bat",
            "instalacion_completa_un_clic_vzla.bat",
            "instalador_inteligente_1clic.ps1",
            "actualizar_sistema.bat",
            "actualizar_sistema.ps1",
            "revertir_actualizacion.bat",
            "revertir_actualizacion.ps1",
            "verificar_version_bd.bat",
            "LEEME_ACTUALIZACION.txt",
            "configurar_mysql.ps1",
            "configurar_tunel_remoto.bat",
            "demo_7dias_windows.bat",
            "demo_7dias_windows.ps1",
            "actualizar_bd.bat",
            "limpiar_total_desde_cero.sql",
            "clean-db.bat",
            "eliminar_ventas_y_tickets.bat",
            "listar_impresoras.bat",
            "iniciar_restaurante.bat",
            "iniciar_backend.bat",
            "iniciar_cliente.bat",
            "iniciar_restaurante_silencioso.vbs",
            "RestauranteLauncher.jar",
            "VERSION.txt",
            "ARTEFACTOS.sha256",
            "mantenimiento_avanzado",
            "jackson-core-2.23.0.jar",
            "jackson-databind-2.23.0.jar",
            "jackson-annotations-2.23.jar"
        };
        for (String empaquetador : new String[]{
                "generar_restaurante_ejecutable.sh",
                "generar_restaurante_ejecutable.ps1",
                "empaquetar_produccion.sh"}) {
            String contenido = Files.readString(Path.of(empaquetador));
            for (String archivo : requeridos) {
                assertTrue(empaquetador + " debe incluir " + archivo,
                        contenido.contains(archivo));
            }
            assertFalse(empaquetador + " no debe hardcodear 2.0.0-SNAPSHOT",
                    contenido.contains("2.0.0-SNAPSHOT"));
            assertFalse(empaquetador + " no debe copiar licencia_demo.lic como licencia.lic dentro del ZIP",
                    contenido.contains("Restaurante_Ejecutable/licencia.lic")
                            || contenido.contains("Destination (Join-Path $zipStage \"licencia.lic\")"));
        }
    }

    @Test
    public void scriptsDeActualizacionSqlDuplicadosSeMantienenSincronizados() throws Exception {
        assertArrayEquals(Files.readAllBytes(Path.of("actualizar_bd.sql")),
                Files.readAllBytes(Path.of("db/migrations/actualizar_bd.sql")));
    }

    @Test
    public void empaquetadoresExcluyenSecretosYUsanPlantillaEnvExample() throws Exception {
        String shEjecutable = Files.readString(Path.of("generar_restaurante_ejecutable.sh"));
        assertFalse("El empaquetador Linux no debe copiar .env con credenciales reales",
                shEjecutable.contains("cp -f \"$DIR/.env\""));
        assertTrue("El empaquetador Linux debe copiar .env.example",
                shEjecutable.contains(".env.example"));

        String ps1Ejecutable = Files.readString(Path.of("generar_restaurante_ejecutable.ps1"));
        assertFalse("El empaquetador Windows no debe incluir credenciales admin/admin por defecto en .env",
                ps1Ejecutable.contains("MYSQL_PASSWORD=admin"));
        assertTrue("El empaquetador Windows debe empaquetar .env.example",
                ps1Ejecutable.contains(".env.example"));

        String shProd = Files.readString(Path.of("empaquetar_produccion.sh"));
        assertTrue("El empaquetador debe construir el paquete desde staging", shProd.contains("STAGING=\"$(mktemp -d)\""));
        assertFalse("El empaquetador no debe archivar todo el árbol del repositorio",
                shProd.contains("zip -r \"$ARCHIVO_ZIP\" ."));
        assertTrue("El empaquetador debe incluir .env.example", shProd.contains(".env.example"));
        assertTrue("El empaquetador debe inspeccionar el ZIP resultante", shProd.contains("unzip -Z1"));

        for (String script : new String[]{"generar_restaurante_ejecutable.ps1", "instalador_inteligente_1clic.ps1"}) {
            byte[] bytes = Files.readAllBytes(Path.of(script));
            assertTrue(script + " debe tener BOM UTF-8", bytes.length >= 3
                    && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF);
            for (int i = 0; i < bytes.length; i++) {
                if (bytes[i] == '\n') {
                    assertTrue(script + " debe usar CRLF", i > 0 && bytes[i - 1] == '\r');
                }
            }
        }
    }

    @Test
    public void instaladorUnicoAplicaMinimosPrivilegiosYAclRestringida() throws Exception {
        String ps1 = Files.readString(Path.of("instalador_inteligente_1clic.ps1"));
        assertTrue("El instalador debe conceder mínimos privilegios sobre la base",
                ps1.contains("GRANT $privs ON restaurante.*"));
        assertTrue("El instalador debe proteger ACL del .env",
                ps1.contains("Protect-EnvFileAcl"));
        assertFalse("El instalador no debe quemar credenciales admin/admin en .env",
                ps1.contains("MYSQL_PASSWORD=admin"));
        assertTrue("El instalador debe generar clave HMAC aleatoria",
                ps1.contains("BACKUP_HMAC_KEY") && ps1.contains("New-RandomHex"));
    }

    @Test
    public void todosLosScriptsCumplenCodificacionYSaltosDeLinea() throws Exception {
        String[] batVbs = {
            "actualizar_bd.bat", "actualizar_sistema.bat", "revertir_actualizacion.bat",
            "verificar_version_bd.bat", "demo_7dias_windows.bat",
            "eliminar_ventas_y_tickets.bat", "iniciar_backend.bat", "iniciar_cliente.bat",
            "iniciar_restaurante.bat", "iniciar_restaurante_silencioso.vbs",
            "instalacion_completa_un_clic.bat", "instalacion_completa_un_clic_vzla.bat",
            "clean-db.bat", "listar_impresoras.bat", "configurar_tunel_remoto.bat"
        };
        for (String script : batVbs) {
            byte[] bytes = Files.readAllBytes(Path.of(script));
            assertFalse(script + " no debe tener BOM UTF-8",
                    bytes.length >= 3 && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF);
            for (int i = 0; i < bytes.length; i++) {
                int b = bytes[i] & 0xFF;
                assertTrue(script + " debe ser ASCII puro (byte " + b + " en pos " + i + ")", b <= 127);
                if (b == '\n') {
                    assertTrue(script + " debe usar CRLF", i > 0 && bytes[i - 1] == '\r');
                }
            }
            String txt = new String(bytes, java.nio.charset.StandardCharsets.US_ASCII);
            assertFalse(script + " no debe usar chcp 65001", txt.toLowerCase().contains("chcp 65001"));
        }

        String[] ps1 = {
            "configurar_mysql.ps1", "demo_7dias_windows.ps1", "generar_restaurante_ejecutable.ps1",
            "instalador_inteligente_1clic.ps1", "actualizar_sistema.ps1", "revertir_actualizacion.ps1"
        };
        for (String script : ps1) {
            byte[] bytes = Files.readAllBytes(Path.of(script));
            assertTrue(script + " debe tener BOM UTF-8",
                    bytes.length >= 3 && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF);
            assertFalse(script + " no debe tener doble BOM UTF-8",
                    bytes.length >= 6 && bytes[3] == (byte) 0xEF && bytes[4] == (byte) 0xBB && bytes[5] == (byte) 0xBF);
            for (int i = 0; i < bytes.length; i++) {
                if (bytes[i] == '\n') {
                    assertTrue(script + " debe usar CRLF", i > 0 && bytes[i - 1] == '\r');
                }
            }
            String txt = Files.readString(Path.of(script));
            assertTrue(script + " debe configurar OutputEncoding", txt.contains("[Console]::OutputEncoding"));
        }

        String[] sh = {
            "empaquetar_produccion.sh", "generar_restaurante_ejecutable.sh", "preparar_runtime_offline.sh",
            "iniciar_backend.sh", "iniciar_cliente.sh", "iniciar_restaurante.sh",
            "clean-db.sh", "eliminar_ventas_y_tickets.sh"
        };
        for (String script : sh) {
            byte[] bytes = Files.readAllBytes(Path.of(script));
            assertFalse(script + " no debe tener BOM UTF-8",
                    bytes.length >= 3 && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF);
            for (byte b : bytes) {
                assertNotEquals(script + " no debe contener CR (LF puro)", (byte) '\r', b);
            }
        }
    }

    @Test
    public void instalador1ClicYCascadaUacSonSeguros() throws Exception {
        String bat1Clic = Files.readString(Path.of("instalacion_completa_un_clic.bat"));
        assertTrue(bat1Clic.contains("pushd \"%~dp0\""));
        assertFalse(bat1Clic.contains("cd /d \"%~dp0\""));
        assertTrue(bat1Clic.contains("-NoElevate"));
        assertTrue(bat1Clic.contains("if ($null -eq $p.ExitCode)"));
        assertTrue(bat1Clic.contains("S-1-16-12288"));
        assertTrue(bat1Clic.contains("REST2026_DIAG_STARTED_FLAG"));
        assertTrue(bat1Clic.contains("--produccion"));
        assertTrue(bat1Clic.contains("--demo"));
        assertTrue(bat1Clic.contains("clean-db.bat"));
        assertTrue(bat1Clic.contains("--borrar-todo"));
        assertTrue(bat1Clic.contains("goto :parse_elevated"));

        String iniciarBat = Files.readString(Path.of("iniciar_restaurante.bat"));
        assertTrue(iniciarBat.contains("clean-db.bat"));
        assertTrue(iniciarBat.contains("--produccion"));
        assertTrue(iniciarBat.contains("--demo"));

        String ps1 = Files.readString(Path.of("instalador_inteligente_1clic.ps1"));
        assertTrue(ps1.contains("[switch]$NoElevate"));
        assertTrue(ps1.contains("[switch]$Produccion"));
        assertTrue(ps1.contains("[Alias(\"Uninstall\", \"Desinstalar\")][switch]$BorrarTodo"));
        assertTrue(ps1.contains("--seed-demo"));
        assertTrue(ps1.contains("Invoke-UninstallEverything"));
        assertTrue(ps1.contains("capip_publica.der"));
        assertTrue(ps1.contains("licencia_demo.lic"));
        assertTrue(ps1.contains("--bootstrap"));
        assertTrue(ps1.contains("EnvironmentVariables.Remove(\"RESTAURANTE_API_URL\")"));
        assertTrue(ps1.contains("MatchEvaluator"));
        assertTrue(ps1.contains("Protect-EnvFileAcl"));
        assertTrue(ps1.contains("Join-Path $LogsDir \"mysqld-error.log\""));
        assertTrue(ps1.contains("Zip Slip"));
        assertTrue(ps1.contains("profile=private,public remoteip=localsubnet"));
        assertFalse(ps1.contains("SecurityProtocolType]::Tls11"));
        assertFalse(ps1.contains("mariadb-*-winx64.zip"));
        assertFalse("restaurante_app no debe recibir DROP", ps1.contains("DELETE, DROP,") || ps1.contains("GRANT ALL PRIVILEGES ON restaurante"));
        assertTrue("Protect-EnvFileAcl debe purgar ACL", ps1.contains("RemoveAccessRule") && ps1.contains("SetAccessRuleProtection($true, $false)"));

        String configMysql = Files.readString(Path.of("configurar_mysql.ps1"));
        assertFalse("configurar_mysql.ps1 no debe otorgar DROP a restaurante_app", configMysql.contains("DELETE, DROP,") || configMysql.contains("GRANT ALL PRIVILEGES ON restaurante"));
        assertTrue("configurar_mysql.ps1 debe purgar ACL", configMysql.contains("RemoveAccessRule") && configMysql.contains("SetAccessRuleProtection($true, $false)"));

        for (String sqlMantenimiento : new String[]{"limpiar_para_comenzar_hoy.sql", "limpiar_total_desde_cero.sql", "eliminar_ventas_y_tickets.sql"}) {
            String sqlTxt = Files.readString(Path.of(sqlMantenimiento));
            assertFalse(sqlMantenimiento + " no debe usar TRUNCATE TABLE (requiere privilegio DROP)",
                    sqlTxt.toUpperCase(java.util.Locale.ROOT).contains("TRUNCATE TABLE"));
        }
        String sqlTotal = Files.readString(Path.of("limpiar_total_desde_cero.sql"));
        assertTrue(sqlTotal.contains("'Administrador', 'admin', 'pbkdf2-sha256$600000$"));
        assertTrue(sqlTotal.contains("''bootstrap_inicial_completado'', ''1''"));
    }

    @Test
    public void lanzadoresYMantenimientoNoUsanJarSinClasspathNiExponenClaves() throws Exception {
        for (String s : new String[]{
            "iniciar_restaurante.bat", "iniciar_restaurante_silencioso.vbs",
            "limpiar_total_desde_cero.sql",
            "clean-db.bat", "eliminar_ventas_y_tickets.bat"
        }) {
            String txt = Files.readString(Path.of(s));
            assertFalse(s + " no debe invocar java -jar Restaurante.jar sin driver en classpath",
                    txt.contains("-jar \"Restaurante.jar\"") || txt.contains("-jar Restaurante.jar") || txt.contains("-jar \"%~dp0Restaurante.jar\""));
        }

        String limpiar = Files.readString(Path.of("clean-db.bat"));
        assertFalse(limpiar.contains("-p%DB_PASS%"));
        assertTrue(limpiar.contains("--defaults-extra-file="));
        assertTrue(limpiar.contains("--no-tablespaces"));
        assertTrue(limpiar.contains("-RedirectStandardInput"));
        assertTrue(limpiar.contains("-AsSecureString"));
        assertTrue(limpiar.contains("1045|Access denied"));
        assertTrue(limpiar.contains("--operativo") && limpiar.contains("--total") && limpiar.contains("--profundo"));
        assertTrue(limpiar.contains("BORRAR TODO"));
        assertTrue(limpiar.contains("DESTRUIR BD"));
        assertTrue(limpiar.contains("DROP DATABASE IF EXISTS"));
        assertTrue(limpiar.contains("limpiar_total_desde_cero.sql"));
        assertFalse(limpiar.contains("87 platos"));

        String limpiarSh = Files.readString(Path.of("clean-db.sh"));
        assertFalse(limpiarSh.contains("-p\"$DB_PASS\""));
        assertTrue(limpiarSh.contains("--defaults-extra-file="));
        assertTrue(limpiarSh.contains("--no-tablespaces"));
        assertTrue(limpiarSh.contains("set -euo pipefail"));
        assertTrue(limpiarSh.contains("pedir_credenciales"));
        assertTrue(limpiarSh.contains("1045|Access denied"));
        assertTrue(limpiarSh.contains("--operativo") && limpiarSh.contains("--total") && limpiarSh.contains("--profundo"));
        assertTrue(limpiarSh.contains("BORRAR TODO"));
        assertTrue(limpiarSh.contains("DESTRUIR BD"));
        assertTrue(limpiarSh.contains("DROP DATABASE IF EXISTS"));
        assertTrue(limpiarSh.contains("limpiar_total_desde_cero.sql"));
        assertFalse(limpiarSh.contains("87 platos"));

        String eliminar = Files.readString(Path.of("eliminar_ventas_y_tickets.bat"));
        assertFalse(eliminar.contains("-p%DB_PASS%"));
        assertFalse(eliminar.contains("wmic "));
        assertTrue(eliminar.contains("--defaults-extra-file="));
    }

    @Test
    public void empaquetadoresPreservanDatosEIncluyenCacheOfflineYManifiestoValido() throws Exception {
        String ps1Emp = Files.readString(Path.of("generar_restaurante_ejecutable.ps1"));
        assertFalse("generar_restaurante_ejecutable.ps1 no debe borrar todo Restaurante_Ejecutable",
                ps1Emp.contains("Remove-Item -LiteralPath $OutputDir -Recurse -Force"));
        assertTrue(ps1Emp.contains("runtime\\cache"));
        assertTrue(ps1Emp.contains("$hash  $rel"));

        String shEmp = Files.readString(Path.of("generar_restaurante_ejecutable.sh"));
        assertTrue(shEmp.contains("runtime/cache"));
        assertTrue(shEmp.contains(")  Restaurante.jar"));

        String shProd = Files.readString(Path.of("empaquetar_produccion.sh"));
        assertTrue(shProd.contains("runtime/cache"));
        assertTrue(shProd.contains("runtime/mysql-data/"));

        assertTrue("capip_publica.der debe existir en recursos compartidos",
                Files.isRegularFile(Path.of("restaurante-shared/src/main/resources/infraestructura/capip_publica.der")));
        assertTrue("capip_publica.der debe existir en raíz",
                Files.isRegularFile(Path.of("capip_publica.der")));
        assertTrue("licencia_demo.lic debe existir en raíz",
                Files.isRegularFile(Path.of("licencia_demo.lic")));
        assertTrue("LEEME_ACTUALIZACION.txt debe existir en raíz",
                Files.isRegularFile(Path.of("LEEME_ACTUALIZACION.txt")));
    }

    @Test
    public void actualizadorReversionYVerificadorCumplenContratosP0() throws Exception {
        String instPs1 = Files.readString(Path.of("instalador_inteligente_1clic.ps1"));
        assertTrue(instPs1.contains("[switch]$Actualizar"));
        assertTrue(instPs1.contains("Win32_Service"));
        assertTrue(instPs1.contains("esActualizacionExistente"));
        assertTrue(instPs1.contains("49200"));

        String vzlaBat = Files.readString(Path.of("instalacion_completa_un_clic_vzla.bat"));
        assertTrue(vzlaBat.contains("--actualizar"));
        assertFalse(vzlaBat.contains("instalar_acceso_directo.ps1"));

        String updPs1 = Files.readString(Path.of("actualizar_sistema.ps1"));
        assertTrue(updPs1.contains("Verify-Sha256Manifest"));
        assertTrue(updPs1.contains("$SourceCanon -ieq $destCanon"));
        assertTrue(updPs1.contains("/api/v1/health"));
        assertTrue(updPs1.contains("Protect-ReportText"));
        assertTrue(updPs1.contains("REST2026_CALLER_DESKTOP_B64"));
        assertTrue(updPs1.contains("ACTUALIZAR"));
        assertFalse(updPs1.contains("/api/v1/salud"));

        String revPs1 = Files.readString(Path.of("revertir_actualizacion.ps1"));
        assertTrue(revPs1.contains("REVERTIR BD"));
        assertTrue(revPs1.contains(".root_secret"));
        assertTrue(revPs1.contains("-AsSecureString"));
        assertTrue(revPs1.contains("--defaults-extra-file="));
        assertFalse("revertir_actualizacion no debe usar --restaurar-respaldo con restaurante_app sin DROP",
                revPs1.contains("--restaurar-respaldo"));

        String verBat = Files.readString(Path.of("verificar_version_bd.bat"));
        assertTrue(verBat.contains("runtime\\mysql\\bin\\mysql.exe"));
        assertTrue(verBat.contains("--defaults-extra-file="));
        assertFalse(verBat.toLowerCase(java.util.Locale.ROOT).contains("chcp 65001"));
    }
}
