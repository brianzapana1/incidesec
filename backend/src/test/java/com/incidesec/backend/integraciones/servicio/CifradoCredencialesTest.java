package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** AES-256-GCM de credenciales salientes (V7): ida y vuelta, alteracion, clave incorrecta, datos asociados, reinicio y rotacion. */
class CifradoCredencialesTest {

    private static String clave() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    private final String k1 = clave(), k2 = clave();
    private final UUID org = UUID.randomUUID(), otraOrg = UUID.randomUUID(), fuente = UUID.randomUUID(), otraFuente = UUID.randomUUID();
    private final byte[] secreto = "pw-sintetica-123".getBytes(StandardCharsets.UTF_8);
    private static final String INST = "wazuh.a.bo:9200";

    @Test
    void idaYVueltaYNonceDistintoEnCadaCifrado() {
        CifradoCredenciales c = new CifradoCredenciales(k1, null);
        var a = c.cifrar(org, fuente, "INDEXER", INST, secreto);
        var b = c.cifrar(org, fuente, "INDEXER", INST, secreto);
        assertArrayEquals(secreto, c.descifrar(org, fuente, "INDEXER", INST, a.datos(), a.version()));
        assertFalse(Arrays.equals(Arrays.copyOf(a.datos(), 12), Arrays.copyOf(b.datos(), 12)), "nonce unico por cifrado");
        assertFalse(Arrays.equals(a.datos(), b.datos()));
        assertEquals(12 + secreto.length + 16, a.datos().length);
        assertTrue(a.version().matches("v1:[0-9a-f]{12}"), "mismo formato que el CHECK de V7");
        assertFalse(a.toString().contains("pw-sintetica"));
        assertFalse(new String(a.datos(), StandardCharsets.ISO_8859_1).contains("pw-sintetica"), "el cifrado no contiene el claro");
    }

    @Test
    void alteracionClaveIncorrectaYSustitucionEntreFilasFallan() {
        CifradoCredenciales c = new CifradoCredenciales(k1, null);
        var a = c.cifrar(org, fuente, "INDEXER", INST, secreto);
        byte[] alterado = a.datos().clone();
        alterado[20] ^= 1;
        assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(org, fuente, "INDEXER", INST, alterado, a.version()));
        byte[] etiqueta = a.datos().clone();
        etiqueta[etiqueta.length - 1] ^= 1;
        assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(org, fuente, "INDEXER", INST, etiqueta, a.version()));
        // clave incorrecta (otra clave con la misma version declarada no existe: version desconocida)
        CifradoCredenciales otra = new CifradoCredenciales(k2, null);
        assertThrows(CifradoCredenciales.Ilegible.class, () -> otra.descifrar(org, fuente, "INDEXER", INST, a.datos(), a.version()));
        assertThrows(CifradoCredenciales.Ilegible.class, () -> otra.descifrar(org, fuente, "INDEXER", INST, a.datos(), otra.versionActual()));
        // datos asociados: otra organizacion, otra fuente, otro proposito u otro destino
        assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(otraOrg, fuente, "INDEXER", INST, a.datos(), a.version()));
        assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(org, otraFuente, "INDEXER", INST, a.datos(), a.version()));
        assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(org, fuente, "MANAGER", INST, a.datos(), a.version()));
        assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(org, fuente, "INDEXER", "atacante.example:9200", a.datos(), a.version()));
        assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(org, fuente, "INDEXER", INST, new byte[10], a.version()));
        var ex = assertThrows(CifradoCredenciales.Ilegible.class, () -> c.descifrar(otraOrg, fuente, "INDEXER", INST, a.datos(), a.version()));
        assertFalse(ex.getMessage().contains("pw-sintetica"));
    }

    @Test
    void reinicioYRotacionDeLaClaveMaestra() {
        var a = new CifradoCredenciales(k1, null).cifrar(org, fuente, "MANAGER", INST, secreto);
        // reinicio del servicio: otra instancia con la misma clave descifra
        assertArrayEquals(secreto, new CifradoCredenciales(k1, null).descifrar(org, fuente, "MANAGER", INST, a.datos(), a.version()));
        // rotacion: clave nueva vigente + la anterior solo para descifrar; lo nuevo se cifra con la nueva version
        CifradoCredenciales rot = new CifradoCredenciales(k2, k1);
        assertNotEquals(a.version(), rot.versionActual());
        byte[] claro = rot.descifrar(org, fuente, "MANAGER", INST, a.datos(), a.version());
        var b = rot.cifrar(org, fuente, "MANAGER", INST, claro);
        assertEquals(rot.versionActual(), b.version());
        // retirada la clave anterior, lo re-cifrado sigue legible y lo viejo no
        CifradoCredenciales solo2 = new CifradoCredenciales(k2, null);
        assertArrayEquals(secreto, solo2.descifrar(org, fuente, "MANAGER", INST, b.datos(), b.version()));
        assertThrows(CifradoCredenciales.Ilegible.class, () -> solo2.descifrar(org, fuente, "MANAGER", INST, a.datos(), a.version()));
    }

    @Test
    void sinClaveNoHayCifradoYUnaClaveInvalidaAbortaElArranque() {
        assertFalse(new CifradoCredenciales("", null).disponible());
        assertFalse(new CifradoCredenciales(null, null).disponible());
        assertThrows(IllegalStateException.class, () -> new CifradoCredenciales("", null).cifrar(org, fuente, "INDEXER", INST, secreto));
        assertThrows(IllegalStateException.class, () -> new CifradoCredenciales(Base64.getEncoder().encodeToString(new byte[16]), null), "AES-256 exige 32 bytes");
        assertThrows(IllegalStateException.class, () -> new CifradoCredenciales("no-es-base64!", null));
        var e = assertThrows(IllegalStateException.class, () -> new CifradoCredenciales(k1, "corta"));
        assertFalse(e.getMessage().contains(k1), "el error no revela la clave");
    }

    @Test
    void unaCredencialV7RevocadaNoCaeALaReferenciaDelOperador() throws Exception {
        String entorno = "{\"organizacion\":\"" + org + "\",\"destino\":\"" + INST + "\",\"usuario\":\"op\",\"password\":\"pw-op\"}";
        var fila = new com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila(fuente, "WAZUH", "wz", "Wazuh", "PULL", "https://" + INST, "{}",
                "env:INCIDESEC_WAZUH_CRED_X", true, 300, java.time.Instant.EPOCH, java.time.Instant.EPOCH);
        var destino = new DestinoSaliente.Validado(java.net.URI.create("https://" + INST), java.net.InetAddress.getByAddress(new byte[] { 10, 0, 0, 1 }), 9200, true);
        var actor = new com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado(UUID.randomUUID(), org, UUID.randomUUID(), "a@b.bo", "Admin");
        var auditoria = mock(com.incidesec.backend.seguridad.servicio.AuditoriaService.class);
        WazuhPullService.AlmacenCredenciales sinV7 = WazuhPullService.AlmacenCredenciales.NINGUNO;
        WazuhPullService.AlmacenCredenciales revocada = new WazuhPullService.AlmacenCredenciales() {
            public java.util.Optional<WazuhPullService.Credencial> buscar(UUID o, com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila f, String p) {
                return java.util.Optional.empty();
            }

            public boolean gestiona(UUID o, com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila f, String p) {
                return true;
            }
        };
        java.util.function.Function<WazuhPullService.AlmacenCredenciales, WazuhPullService> pull = a -> new WazuhPullService(true, null, null, null, null,
                auditoria, null, null, n -> entorno, java.time.Clock.systemUTC(), null, a);
        assertEquals("op", pull.apply(sinV7).credencial(org, actor, fila, "INDEXER", "env:INCIDESEC_WAZUH_CRED_X", destino).usuario(), "sin V7: referencia del operador");
        var e = assertThrows(com.incidesec.backend.seguridad.web.ApiException.class,
                () -> pull.apply(revocada).credencial(org, actor, fila, "INDEXER", "env:INCIDESEC_WAZUH_CRED_X", destino));
        assertEquals("CREDENCIAL_NO_DISPONIBLE", e.getCodigo(), "revocar en la interfaz corta el acceso aunque exista la variable del operador");
    }
}
