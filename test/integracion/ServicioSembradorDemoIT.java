package integracion;

import Servicio.ServicioSembradorDemo;
import infraestructura.ProveedorConexionJdbc;
import org.junit.BeforeClass;
import org.junit.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * El entorno Demo 1-Clic debe sembrarse sobre una BD limpia (BD.sql: 0 salas,
 * 0 platos), igual que sobre BD-con-platos.sql. Requiere MySQL efimero
 * restaurante_test en 127.0.0.1:3307 (docker-compose.integration.yml).
 */
public class ServicioSembradorDemoIT {

    @BeforeClass
    public static void comprobarBaseAislada() {
        String url = System.getProperty("DB_URL", "");
        assertTrue("La URL debe apuntar exclusivamente a restaurante_test en 127.0.0.1:3307",
                url.matches("jdbc:mysql://127\\.0\\.0\\.1:3307/restaurante_test(?:\\?.*)?"));
    }

    private static Connection conexion() throws Exception {
        return DriverManager.getConnection(System.getProperty("DB_URL"),
                System.getProperty("DB_USER"), System.getProperty("DB_PASSWORD"));
    }

    private static int contar(Connection con, String sql) throws Exception {
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static void ejecutar(Connection con, String sql) throws Exception {
        try (Statement st = con.createStatement()) {
            st.execute(sql);
        }
    }

    @Test
    public void siembraDemoSobreBdLimpiaSinSalasNiPlatos() throws Exception {
        // Simula BD.sql limpio: sin salas ni platos, sin ventas previas.
        try (Connection con = conexion()) {
            ejecutar(con, "SET FOREIGN_KEY_CHECKS=0");
            ejecutar(con, "DELETE FROM detalle_pedidos");
            ejecutar(con, "DELETE FROM pedido_pagos");
            ejecutar(con, "DELETE FROM pedido_liquidaciones");
            ejecutar(con, "DELETE FROM pedidos");
            ejecutar(con, "DELETE FROM cierres_caja");
            ejecutar(con, "DELETE FROM plato_categoria");
            ejecutar(con, "DELETE FROM plato_grupo_variantes");
            ejecutar(con, "DELETE FROM platos");
            ejecutar(con, "DELETE FROM salas");
            ejecutar(con, "SET FOREIGN_KEY_CHECKS=1");
            assertEquals(0, contar(con, "SELECT COUNT(*) FROM salas"));
            assertEquals(0, contar(con, "SELECT COUNT(*) FROM platos WHERE activo=1"));
        }

        ServicioSembradorDemo.ResultadoSiembraDemo res =
                new ServicioSembradorDemo(new ProveedorConexionJdbc()).sembrar(false);

        assertTrue("debe sembrar pedidos demo", res.pedidosSembrados() > 0);
        assertEquals(7, res.cierresSembrados());
        try (Connection con = conexion()) {
            assertTrue(contar(con, "SELECT COUNT(*) FROM salas") > 0);
            assertTrue(contar(con,
                    "SELECT COUNT(*) FROM platos WHERE activo=1 AND precio_usd>0") > 0);
            assertTrue(contar(con,
                    "SELECT COUNT(*) FROM pedidos WHERE usuario='Administrador'") > 0);
            assertTrue(contar(con,
                    "SELECT COUNT(*) FROM cierres_caja WHERE tipo='TOTAL'") >= 7);
        }

        // Idempotencia: la segunda corrida no duplica ventas ni cierres.
        int pedidosAntes;
        try (Connection con = conexion()) {
            pedidosAntes = contar(con, "SELECT COUNT(*) FROM pedidos");
        }
        ServicioSembradorDemo.ResultadoSiembraDemo res2 =
                new ServicioSembradorDemo(new ProveedorConexionJdbc()).sembrar(false);
        assertEquals(0, res2.pedidosSembrados());
        try (Connection con = conexion()) {
            assertEquals(pedidosAntes, contar(con, "SELECT COUNT(*) FROM pedidos"));
        }
    }
}
