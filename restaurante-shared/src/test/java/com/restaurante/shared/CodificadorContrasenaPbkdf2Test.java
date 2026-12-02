package com.restaurante.shared;

import com.restaurante.shared.seguridad.CodificadorContrasenaPbkdf2;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CodificadorContrasenaPbkdf2Test {

    private final CodificadorContrasenaPbkdf2 codificador = new CodificadorContrasenaPbkdf2();

    @Test
    void generaYVerificaHashPbkdf2YEjecutaDummyAntiTiming() {
        String hash = codificador.hash("ClaveSegura#2026".toCharArray());

        assertThat(codificador.esHashSoportado(hash)).isTrue();
        assertThat(hash).startsWith("pbkdf2-sha256$600000$");
        assertThat(codificador.verificar("ClaveSegura#2026".toCharArray(), hash)).isTrue();
        assertThat(codificador.verificar("OtraClave".toCharArray(), hash)).isFalse();

        codificador.verificarDummyAntiTiming("cualquiera".toCharArray());
        codificador.verificarDummyAntiTiming(null);
    }

    @Test
    void aceptaTextoPlanoLegacyEnTiempoConstanteSinTratarComoHash() {
        assertThat(codificador.esHashSoportado("admin")).isFalse();
        assertThat(codificador.verificar("admin".toCharArray(), "admin")).isTrue();
        assertThat(codificador.verificar("admin ".toCharArray(), "admin")).isFalse();
        assertThat(codificador.verificar("admin".toCharArray(), null)).isFalse();
    }

    @Test
    void rechazaFormatosPbkdf2CorruptosIteracionesFueraDeRangoYClavesVacias() {
        String sal16 = Base64.getEncoder().withoutPadding().encodeToString(new byte[16]);
        String hash32 = Base64.getEncoder().withoutPadding().encodeToString(new byte[32]);

        assertThatThrownBy(() -> codificador.verificar("abc".toCharArray(), "pbkdf2-sha256$invalido"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codificador.verificar("abc".toCharArray(), "pbkdf2-sha256$99999$" + sal16 + "$" + hash32))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codificador.verificar("abc".toCharArray(), "pbkdf2-sha256$1000001$" + sal16 + "$" + hash32))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codificador.verificar("abc".toCharArray(), "pbkdf2-sha256$100000$corto$" + hash32))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codificador.verificar("abc".toCharArray(), "pbkdf2-sha256$100000$noBase64!!!$" + hash32))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> codificador.hash(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codificador.hash(new char[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codificador.verificar(null, hash32)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codificador.verificar(new char[0], hash32)).isInstanceOf(IllegalArgumentException.class);
    }
}
