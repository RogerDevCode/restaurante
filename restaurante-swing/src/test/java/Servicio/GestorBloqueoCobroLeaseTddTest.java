package Servicio;

import Modelo.ConfiguracionRepositorio;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GestorBloqueoCobroLeaseTddTest {

    @Test
    void mismaInstanciaNoPuedeAbrirDosDialogosParaElMismoPedido() {
        GestorBloqueoCobro gestor = new GestorBloqueoCobro(new RepoMemoria(), "caja-a");

        assertTrue(gestor.adquirir(901, 7, "Ana").adquirido());
        assertFalse(gestor.adquirir(901, 7, "Ana").adquirido());
    }

    @Test
    void errorAlLeerRepositorioNoAdquiereCentinelaEnModoFailOpen() {
        ConfiguracionRepositorio noDisponible = new RepoMemoria() {
            @Override
            public String obtener(String clave, String porDefecto) {
                throw new IllegalStateException("BD no disponible");
            }
        };

        assertFalse(new GestorBloqueoCobro(noDisponible, "caja-a")
                .adquirir(902, 7, "Ana").adquirido());
    }

    @Test
    void dosTerminalesConcurrentesNoPuedenAdquirirElMismoPedido() throws Exception {
        CountDownLatch ambasLecturas = new CountDownLatch(2);
        RepoMemoria repoConCarrera = new RepoMemoria() {
            @Override
            public String obtener(String clave, String porDefecto) {
                String valor = super.obtener(clave, porDefecto);
                if (clave.endsWith("903")) {
                    ambasLecturas.countDown();
                    try {
                        if (!ambasLecturas.await(2, java.util.concurrent.TimeUnit.SECONDS)) {
                            throw new AssertionError("No llegaron las dos terminales a la lectura inicial");
                        }
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(ex);
                    }
                }
                return valor;
            }
        };
        GestorBloqueoCobro caja1 = new GestorBloqueoCobro(repoConCarrera, "caja-1");
        GestorBloqueoCobro caja2 = new GestorBloqueoCobro(repoConCarrera, "caja-2");

        try (var pool = Executors.newFixedThreadPool(2)) {
            var uno = pool.submit(() -> caja1.adquirir(903, 7, "Ana").adquirido());
            var dos = pool.submit(() -> caja2.adquirir(903, 8, "Luis").adquirido());
            assertEquals(1, (uno.get() ? 1 : 0) + (dos.get() ? 1 : 0));
        }
    }

    @Test
    void cajeroSinTokenNoPuedeLiberarElCentinelaDeOtroDialogo() {
        RepoMemoria repo = new RepoMemoria();
        GestorBloqueoCobro dueño = new GestorBloqueoCobro(repo, "caja-a");
        GestorBloqueoCobro otroGestor = new GestorBloqueoCobro(repo, "caja-a");
        GestorBloqueoCobro otraCaja = new GestorBloqueoCobro(repo, "caja-b");
        assertTrue(dueño.adquirir(904, 7, "Ana").adquirido());

        otroGestor.liberar(904, 7);

        assertFalse(otraCaja.adquirir(904, 8, "Luis").adquirido());
    }

    @Test
    void soloElDueñoRenuevaElLeaseYPuedeLiberarlo() {
        RepoMemoria repo = new RepoMemoria();
        GestorBloqueoCobro dueño = new GestorBloqueoCobro(repo, "caja-a");
        GestorBloqueoCobro otro = new GestorBloqueoCobro(repo, "caja-a");
        assertTrue(dueño.adquirir(905, 7, "Ana").adquirido());

        assertTrue(dueño.renovar(905, 7));
        assertFalse(otro.renovar(905, 7));
        dueño.liberar(905, 7);
        assertFalse(dueño.renovar(905, 7));
    }

    private static class RepoMemoria implements ConfiguracionRepositorio {
        private final Map<String, String> valores = new HashMap<>();
        @Override public synchronized String obtener(String clave, String porDefecto) { return valores.getOrDefault(clave, porDefecto); }
        @Override public synchronized void guardar(String clave, String valor) { valores.put(clave, valor); }
        @Override public synchronized Map<String, String> obtenerTodos() { return new HashMap<>(valores); }
        @Override public synchronized void guardarVarios(Map<String, String> configuraciones) { valores.putAll(configuraciones); }
        @Override public synchronized boolean existe(String clave) { return valores.containsKey(clave); }
        @Override public synchronized void eliminar(String clave) { valores.remove(clave); }
        @Override public Timestamp obtenerFechaActualizacion(String clave) { return null; }
    }
}
