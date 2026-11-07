package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import com.incidesec.backend.seguridad.mfa.DesafioRepositorio;

/**
 * Lo unico del segundo factor que SI puede probarse hoy contra PostgreSQL sin la migracion pendiente:
 *  - la preferencia por organizacion (tabla existente configuracion_organizacion),
 *  - que los endpoints MFA existen y validan entrada,
 *  - que, si el MFA es obligatorio y el almacen de desafios no esta disponible, NO se emite ningun token (falla cerrado).
 * NO prueba el flujo completo de codigos contra la BD: la tabla desafios_verificacion no existe (migracion sin aprobar).
 */
@TestPropertySource(properties = {
        "incidesec.mfa.enabled=true",
        "incidesec.mfa.secret=dGVzdC1tZmEtc2VjcmV0LW9ubHktZm9yLWxhYi10ZXN0cy1ub3QtcmVhbC0xMjM0",
        "spring.mail.host=localhost",
        "spring.mail.port=2525"
})
class MfaDisponibilidadIT extends IntegracionBase {

    @Autowired DesafioRepositorio desafios;

    private void activarMfa(OrgPrueba org) {
        jdbc.update("INSERT INTO configuracion_organizacion (organizacion_id, preferencias) VALUES (?, '{\"mfa_correo\": true}'::jsonb)", org.id());
    }

    @Test
    void laPreferenciaMfaSeLeeDeConfiguracionOrganizacion() {
        OrgPrueba conMfa = crearOrg();
        OrgPrueba sinMfa = crearOrg();
        OrgPrueba conFilaSinBandera = crearOrg();
        activarMfa(conMfa);
        jdbc.update("INSERT INTO configuracion_organizacion (organizacion_id) VALUES (?)", conFilaSinBandera.id());
        assertTrue(desafios.mfaHabilitado(conMfa.id()));
        assertFalse(desafios.mfaHabilitado(sinMfa.id()));
        assertFalse(desafios.mfaHabilitado(conFilaSinBandera.id()));
    }

    @Test
    void unaOrganizacionSinMfaIniciaSesionNormalmenteAunqueElMfaEsteHabilitado() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequerido").value(false)).andExpect(jsonPath("$.accessToken").isString());
    }

    @Test
    void conMfaObligatorioSinAlmacenOEnvioDisponibleNoSeEmiteNingunToken() throws Exception {
        OrgPrueba org = crearOrg();
        activarMfa(org);
        UsuarioPrueba u = crearUsuario(org);

        String cuerpo = login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andReturn().getResponse().getContentAsString();
        int estado = login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andReturn().getResponse().getStatus();

        // Hoy la tabla no existe (500); con la migracion aplicada y SMTP caido seria 503. En ningun caso 200 ni token.
        assertTrue(estado == 500 || estado == 503, "estado inesperado: " + estado);
        assertFalse(cuerpo.contains("accessToken\":\"ey"), "se emitio un JWT sin completar el segundo factor");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ?", Integer.class, u.id()));
    }

    @Test
    void losEndpointsMfaSonPublicosYValidanLaEntrada() throws Exception {
        mvcPost("/api/auth/mfa/verificar", Map.of("desafioId", "no-es-uuid", "codigo", "123456")).andExpect(status().isBadRequest());
        mvcPost("/api/auth/mfa/verificar", Map.of("desafioId", "00000000-0000-0000-0000-000000000001", "codigo", "12ab56"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION_FALLIDA"));
        mvcPost("/api/auth/mfa/reenviar", Map.of("otro", "x")).andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.ResultActions mvcPost(String ruta, Object cuerpo) throws Exception {
        return mvc.perform(post(ruta).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo))
                .with(r -> { r.setRemoteAddr(ipAleatoria()); return r; }));
    }
}
