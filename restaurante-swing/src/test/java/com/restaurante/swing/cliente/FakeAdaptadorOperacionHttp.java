package com.restaurante.swing.cliente;

import com.restaurante.shared.error.CodigoErrorApi;
import com.restaurante.shared.error.ExcepcionApi;
import java.net.http.HttpTimeoutException;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.mockito.Mockito;

import static org.mockito.Mockito.when;

/**
 * Factoría de {@link AdaptadorOperacionHttp} reales cableados contra un
 * {@link ClienteHttpBackend} simulado (Fase 1 del plan de cobertura).
 * Como ambas clases son <code>final</code>, la inyección se hace en el transporte:
 * 401/403/500 se traducen igual que en producción (<code>ExcepcionApi</code> + <code>CodigoErrorApi</code>),
 * el timeout llega como <code>SERVICIO_NO_DISPONIBLE</code> con causa <code>HttpTimeoutException</code>,
 * y {@link #conCliente(Consumer)} permite stubbear respuestas exitosas sobre el mismo adaptador real.
 */
public final class FakeAdaptadorOperacionHttp {

    public static final String TOKEN_FAKE = "token-fake";

    private FakeAdaptadorOperacionHttp() {
    }

    /** Construye un adaptador real con respuestas exitosas o mixtas configuradas sobre el cliente HTTP simulado. */
    public static AdaptadorOperacionHttp conCliente(Consumer<ClienteHttpBackend> configurador) {
        Objects.requireNonNull(configurador, "configurador");
        ClienteHttpBackend clienteHttp = Mockito.mock(ClienteHttpBackend.class);
        configurador.accept(clienteHttp);
        AdaptadorAutenticacionHttp autenticacion = Mockito.mock(AdaptadorAutenticacionHttp.class);
        when(autenticacion.tokenActual()).thenReturn(TOKEN_FAKE);
        return new AdaptadorOperacionHttp(clienteHttp, autenticacion);
    }

    /** Toda operación HTTP falla con el código que mapea <code>statusHttp</code> (401, 403, 500…). */
    public static AdaptadorOperacionHttp conFalloHttp(int statusHttp) {
        return crear(new ExcepcionApi(CodigoErrorApi.desdeStatusHttp(statusHttp),
                "Error HTTP " + statusHttp + " del backend (fake)"));
    }

    /** Toda operación HTTP falla con el código indicado (p. ej. <code>CONFLICTO</code> 409). */
    public static AdaptadorOperacionHttp conFallo(CodigoErrorApi codigo) {
        return crear(new ExcepcionApi(codigo, "Fallo inyectado por fake: " + codigo));
    }

    /** Toda operación HTTP vence como timeout de red (misma traducción que producción). */
    public static AdaptadorOperacionHttp conTimeout() {
        return crear(new ExcepcionApi(CodigoErrorApi.SERVICIO_NO_DISPONIBLE,
                "No hay conexión con el servidor backend", Map.of(),
                new HttpTimeoutException("connect timed out (fake)")));
    }

    private static AdaptadorOperacionHttp crear(ExcepcionApi fallo) {
        ClienteHttpBackend clienteHttp = Mockito.mock(ClienteHttpBackend.class, invocacion -> {
            throw fallo;
        });
        AdaptadorAutenticacionHttp autenticacion = Mockito.mock(AdaptadorAutenticacionHttp.class);
        when(autenticacion.tokenActual()).thenReturn(TOKEN_FAKE);
        return new AdaptadorOperacionHttp(clienteHttp, autenticacion);
    }
}
