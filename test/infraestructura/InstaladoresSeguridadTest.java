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
    public void empaquetadoresLinuxIncluyenTodosLosInstaladoresYConfiguradores() throws Exception {
        String[] requeridos = {
            "instalacion_completa_un_clic.bat",
            "instalacion_completa_un_clic_vzla.bat",
            "instalador_inteligente_1clic.ps1",
            "configurar_mysql.ps1",
            "configurar_tunel_remoto.bat",
            "demo_7dias_windows.bat",
            "demo_7dias_windows.ps1",
            "actualizar_bd.bat",
            "limpiar_para_comenzar_hoy.bat",
            "eliminar_ventas_y_tickets.bat",
            "listar_impresoras.bat",
            "iniciar_restaurante.bat",
            "iniciar_backend.bat",
            "iniciar_cliente.bat",
            "iniciar_restaurante_silencioso.vbs"
        };
        for (String empaquetador : new String[]{"generar_restaurante_ejecutable.sh", "empaquetar_produccion.sh"}) {
            String contenido = Files.readString(Path.of(empaquetador));
            for (String archivo : requeridos) {
                assertTrue(empaquetador + " debe incluir " + archivo,
                        contenido.contains("\"" + archivo + "\""));
            }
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
            "actualizar_bd.bat", "demo_7dias_windows.bat",
            "eliminar_ventas_y_tickets.bat", "iniciar_backend.bat", "iniciar_cliente.bat",
            "iniciar_restaurante.bat", "iniciar_restaurante_silencioso.vbs",
            "instalacion_completa_un_clic.bat", "limpiar_para_comenzar_hoy.bat", "listar_impresoras.bat"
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
            "instalador_inteligente_1clic.ps1"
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
            "limpiar_para_comenzar_hoy.sh", "eliminar_ventas_y_tickets.sh"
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
        assertTrue(bat1Clic.contains("--borrar-todo"));
        assertTrue(bat1Clic.contains("goto :parse_elevated"));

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

        for (String sqlMantenimiento : new String[]{"limpiar_para_comenzar_hoy.sql", "eliminar_ventas_y_tickets.sql"}) {
            String sqlTxt = Files.readString(Path.of(sqlMantenimiento));
            assertFalse(sqlMantenimiento + " no debe usar TRUNCATE TABLE (requiere privilegio DROP)",
                    sqlTxt.toUpperCase(java.util.Locale.ROOT).contains("TRUNCATE TABLE"));
        }
    }

    @Test
    public void lanzadoresYMantenimientoNoUsanJarSinClasspathNiExponenClaves() throws Exception {
        for (String s : new String[]{
            "iniciar_restaurante.bat", "iniciar_restaurante_silencioso.vbs",
            "limpiar_para_comenzar_hoy.bat", "eliminar_ventas_y_tickets.bat"
        }) {
            String txt = Files.readString(Path.of(s));
            assertFalse(s + " no debe invocar java -jar Restaurante.jar sin driver en classpath",
                    txt.contains("-jar \"Restaurante.jar\"") || txt.contains("-jar Restaurante.jar") || txt.contains("-jar \"%~dp0Restaurante.jar\""));
        }

        String limpiar = Files.readString(Path.of("limpiar_para_comenzar_hoy.bat"));
        assertFalse(limpiar.contains("-p%DB_PASS%"));
        assertTrue(limpiar.contains("--defaults-extra-file="));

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
    }
}
