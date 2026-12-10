package com.restaurante.shared;

import com.restaurante.shared.seguridad.SoporteCifradoLicencia;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class SoporteCifradoLicenciaTest {

    @Test
    void sinLicenciaActivaConservaTextoPlanoYBloqueaPrefijosCifrados() {
        SoporteCifradoLicencia soporte = SoporteCifradoLicencia.sinLicencia("No encontrada");
        assertThat(soporte.isActiva()).isFalse();
        assertThat(soporte.cifrarDato("J-12345678-0")).isEqualTo("J-12345678-0");
        assertThat(soporte.descifrarDato("Texto plano")).isEqualTo("Texto plano");
        assertThat(soporte.descifrarDato("ENC:AES256GCM:00112233445566778899aabb:deadbeef"))
                .isEqualTo(SoporteCifradoLicencia.MARCADOR_BLOQUEADO);
    }

    @Test
    void conLicenciaEcdsaYClaveAes256ValidaCifraDescifraYRechazaAlteracion(@TempDir Path dir) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
        kpg.initialize(256);
        KeyPair par = kpg.generateKeyPair();

        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        SecretKey dek = kg.generateKey();

        String props = "LICENCIA_ID=LIC-TEST\nRIF=J-99999999-0\nNOMBRE=Test\nMAX_MESAS=20\nVENCIMIENTO=PERPETUA\nDEK_AES_256="
                + HexFormat.of().formatHex(dek.getEncoded()) + "\n";
        byte[] payload = props.getBytes(StandardCharsets.UTF_8);

        Signature sig = Signature.getInstance("SHA256withECDSA");
        sig.initSign(par.getPrivate());
        sig.update(payload);
        byte[] firma = sig.sign();

        Path licFile = dir.resolve("licencia.lic");
        Files.writeString(licFile,
                "PAYLOAD_B64=" + Base64.getEncoder().encodeToString(payload) + "\n"
                        + "FIRMA_B64=" + Base64.getEncoder().encodeToString(firma) + "\n",
                StandardCharsets.UTF_8);

        SoporteCifradoLicencia activa = SoporteCifradoLicencia.desdeLicenciaYClavePublica(licFile, par.getPublic());
        assertThat(activa.isActiva()).isTrue();
        assertThat(activa.getIdLicencia()).isEqualTo("LIC-TEST");

        String cifrado = activa.cifrarDato("RESTAURANT LA PRUEBA");
        assertThat(cifrado).startsWith(SoporteCifradoLicencia.PREFIJO_ENC);
        assertThat(activa.cifrarDato(cifrado)).isEqualTo(cifrado);
        assertThat(activa.descifrarDato(cifrado)).isEqualTo("RESTAURANT LA PRUEBA");
        assertThat(activa.descifrarDato("ENC:AES256GCM:00112233445566778899aabb:deadbeef"))
                .isEqualTo(SoporteCifradoLicencia.MARCADOR_ERROR_DESCIFRADO);
        // Prefijo cifrado malformado sin separador válido (idxSep <= 0) debe fallar cerrado
        assertThat(activa.descifrarDato("ENC:AES256GCM:sin_dos_puntos"))
                .isEqualTo(SoporteCifradoLicencia.MARCADOR_ERROR_DESCIFRADO);
        assertThat(activa.descifrarDato("ENC:AES256GCM::deadbeef"))
                .isEqualTo(SoporteCifradoLicencia.MARCADOR_ERROR_DESCIFRADO);

        Path licAlterada = dir.resolve("licencia_alterada.lic");
        byte[] payloadAlterado = props.replace("PERPETUA", "2099-01-01").getBytes(StandardCharsets.UTF_8);
        Files.writeString(licAlterada,
                "PAYLOAD_B64=" + Base64.getEncoder().encodeToString(payloadAlterado) + "\n"
                        + "FIRMA_B64=" + Base64.getEncoder().encodeToString(firma) + "\n",
                StandardCharsets.UTF_8);

        SoporteCifradoLicencia rechazada = SoporteCifradoLicencia.desdeLicenciaYClavePublica(licAlterada, par.getPublic());
        assertThat(rechazada.isActiva()).isFalse();

        // Licencia firmada con VENCIMIENTO con espacios debe aceptarse tras trim()
        String propsEspacios = props.replace("VENCIMIENTO=PERPETUA", "VENCIMIENTO=  PERPETUA  ");
        byte[] payEspacios = propsEspacios.getBytes(StandardCharsets.UTF_8);
        sig.initSign(par.getPrivate());
        sig.update(payEspacios);
        Path licEspacios = dir.resolve("lic_espacios.lic");
        Files.writeString(licEspacios,
                "PAYLOAD_B64=" + Base64.getEncoder().encodeToString(payEspacios) + "\n"
                        + "FIRMA_B64=" + Base64.getEncoder().encodeToString(sig.sign()) + "\n",
                StandardCharsets.UTF_8);
        assertThat(SoporteCifradoLicencia.desdeLicenciaYClavePublica(licEspacios, par.getPublic()).isActiva())
                .isTrue();

        // Fecha de vencimiento expirada y fecha malformada deben fallar cerradas (isActiva == false)
        for (String fechaInvalida : java.util.List.of(
                java.time.LocalDate.now().minusDays(1).toString(),
                "FECHA-CORRUPTA-99")) {
            String propsInv = props.replace("PERPETUA", fechaInvalida);
            byte[] payInv = propsInv.getBytes(StandardCharsets.UTF_8);
            sig.initSign(par.getPrivate());
            sig.update(payInv);
            Path licInv = dir.resolve("lic_" + fechaInvalida.replaceAll("[^A-Za-z0-9]", "_") + ".lic");
            Files.writeString(licInv,
                    "PAYLOAD_B64=" + Base64.getEncoder().encodeToString(payInv) + "\n"
                            + "FIRMA_B64=" + Base64.getEncoder().encodeToString(sig.sign()) + "\n",
                    StandardCharsets.UTF_8);
            assertThat(SoporteCifradoLicencia.desdeLicenciaYClavePublica(licInv, par.getPublic()).isActiva())
                    .isFalse();
        }

        // Firma ECDSA válida pero sin DEK_AES_256 o con DEK de longitud inválida != 64 hex debe fallar cerrada
        for (String dekInvalida : java.util.List.of("", "abcd1234", "zz".repeat(32))) {
            String propsSinDek = dekInvalida.isEmpty()
                    ? props.replaceFirst("DEK_AES_256=.*\\n", "")
                    : props.replaceFirst("DEK_AES_256=.*", "DEK_AES_256=" + dekInvalida);
            byte[] paySinDek = propsSinDek.getBytes(StandardCharsets.UTF_8);
            sig.initSign(par.getPrivate());
            sig.update(paySinDek);
            Path licSinDek = dir.resolve("lic_dek_" + dekInvalida.length() + "_" + Math.abs(dekInvalida.hashCode()) + ".lic");
            Files.writeString(licSinDek,
                    "PAYLOAD_B64=" + Base64.getEncoder().encodeToString(paySinDek) + "\n"
                            + "FIRMA_B64=" + Base64.getEncoder().encodeToString(sig.sign()) + "\n",
                    StandardCharsets.UTF_8);
            SoporteCifradoLicencia invalidDekLic = SoporteCifradoLicencia.desdeLicenciaYClavePublica(licSinDek, par.getPublic());
            assertThat(invalidDekLic.isActiva()).isFalse();
            assertThat(invalidDekLic.cifrarDato("SENSIBLE")).isEqualTo("SENSIBLE");
        }

        // Licencia sin DEK válida ni entradas nulas/vacías rompen contratos
        assertThat(activa.cifrarDato(null)).isNull();
        assertThat(activa.cifrarDato("")).isEmpty();
        assertThat(activa.descifrarDato(null)).isNull();

        // Prefijo cifrado crudo y marcadores rechazados antes de persistir empresa (incluyendo espacios)
        assertThat(SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado("ENC:AES256GCM:inyeccion")).isTrue();
        assertThat(SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado("  ENC:AES256GCM:con_espacios  ")).isTrue();
        assertThat(SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado("  " + SoporteCifradoLicencia.MARCADOR_BLOQUEADO + " ")).isTrue();
        assertThat(SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado(SoporteCifradoLicencia.MARCADOR_ERROR_DESCIFRADO)).isTrue();
        assertThat(SoporteCifradoLicencia.contieneMarcadorOPrefijoCifrado("Restaurante Normal")).isFalse();

        // Ruta explícita de licencia inexistente debe fallar cerrada (null), sin fallback al CWD
        String propPrev = System.getProperty("restaurante.licencia.path");
        try {
            var m = SoporteCifradoLicencia.class.getDeclaredMethod("localizarArchivoLicencia");
            m.setAccessible(true);
            System.setProperty("restaurante.licencia.path", dir.resolve("no_existe_explicita.lic").toString());
            assertThat(m.invoke(null)).isNull();
        } finally {
            if (propPrev == null) {
                System.clearProperty("restaurante.licencia.path");
            } else {
                System.setProperty("restaurante.licencia.path", propPrev);
            }
        }
    }

    @Test
    void clavePublicaCapipEstaDisponibleEnClasspathCompartidoYLicenciaDemoEsValida() throws Exception {
        byte[] derBytes;
        try (var stream = SoporteCifradoLicencia.class.getResourceAsStream("/infraestructura/capip_publica.der")) {
            assertThat(stream).isNotNull();
            derBytes = stream.readAllBytes();
            assertThat(derBytes).isNotEmpty();
        }
        Path licDemo = Path.of("licencia_demo.lic");
        if (!Files.isRegularFile(licDemo)) {
            licDemo = Path.of("..", "licencia_demo.lic");
        }
        assertThat(Files.isRegularFile(licDemo)).isTrue();
        var pubKey = java.security.KeyFactory.getInstance("EC")
                .generatePublic(new java.security.spec.X509EncodedKeySpec(derBytes));
        SoporteCifradoLicencia soporte = SoporteCifradoLicencia.desdeLicenciaYClavePublica(licDemo, pubKey);
        assertThat(soporte.isActiva()).isTrue();
        assertThat(soporte.getRif()).isEqualTo("J-12345678-0");
        String cifrado = soporte.cifrarDato("Restaurante la Delicia");
        assertThat(cifrado).startsWith(SoporteCifradoLicencia.PREFIJO_ENC);
        assertThat(soporte.descifrarDato(cifrado)).isEqualTo("Restaurante la Delicia");
    }
}
