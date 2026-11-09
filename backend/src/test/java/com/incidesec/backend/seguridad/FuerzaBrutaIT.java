package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Proteccion contra fuerza bruta: sin bloqueo de terceros, contadores unificados, tope distribuido y auditoria acotada. */
class FuerzaBrutaIT extends IntegracionBase {

    private ResultActions loginPorUuid(OrgPrueba org, String correo, String clave, String ip) throws Exception {
        return mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                .with(r -> { r.setRemoteAddr(ip); return r; })
                .content(JSON.writeValueAsString(Map.of("organizacionId", org.id().toString(), "correo", correo, "password", clave))));
    }

    @Test
    void cincoFallosDesdeUnaIpNoImpidenEntrarALaPersonaDesdeOtraIp() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba victima = crearUsuario(org);
        String ipAtacante = ipAleatoria();
        for (int i = 0; i < 5; i++) login(org.dominio(), victima.correo(), "mala-" + i, ipAtacante).andExpect(status().isUnauthorized());
        login(org.dominio(), victima.correo(), "mala-6", ipAtacante).andExpect(status().isTooManyRequests());

        // La victima, desde su propia IP, entra con normalidad.
        login(org.dominio(), victima.correo(), victima.password(), ipAleatoria()).andExpect(status().isOk());
    }

    @Test
    void loginPorDominioYPorUuidComparteElMismoContador() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip = ipAleatoria();
        for (int i = 0; i < 3; i++) login(org.dominio(), u.correo(), "mala-" + i, ip).andExpect(status().isUnauthorized());
        for (int i = 0; i < 2; i++) loginPorUuid(org, u.correo(), "mala-" + i, ip).andExpect(status().isUnauthorized());
        // 5 fallos en total (3 por dominio + 2 por UUID): ambos caminos quedan bloqueados.
        login(org.dominio(), u.correo(), u.password(), ip).andExpect(status().isTooManyRequests());
        loginPorUuid(org, u.correo(), u.password(), ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void unaIpBloqueadaEnUnaOrganizacionNoAfectaAOtraOrganizacion() throws Exception {
        OrgPrueba a = crearOrg();
        OrgPrueba b = crearOrg();
        UsuarioPrueba ua = crearUsuario(a);
        UsuarioPrueba ub = crearUsuario(b);
        String ip = ipAleatoria();
        for (int i = 0; i < 5; i++) login(a.dominio(), ua.correo(), "mala-" + i, ip).andExpect(status().isUnauthorized());
        login(a.dominio(), ua.correo(), "otra", ip).andExpect(status().isTooManyRequests());
        // Misma IP, otra organizacion y otra cuenta: sin efecto.
        login(b.dominio(), ub.correo(), ub.password(), ip).andExpect(status().isOk());
    }

    @Test
    void ataqueDistribuidoDesdeMuchasIpEsFrenadoPorElTopeGlobalDeLaCuenta() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba victima = crearUsuario(org);
        int fallos = 0;
        for (int i = 0; i < 30; i++) {
            login(org.dominio(), victima.correo(), "mala-" + i, "172.16." + (i / 250) + "." + (i % 250 + 1)).andExpect(status().isUnauthorized());
            fallos++;
        }
        assertEquals(30, fallos);
        // Intento 31 desde una IP NUEVA: tope global de la cuenta alcanzado -> 429.
        login(org.dominio(), victima.correo(), "mala-31", "172.17.0.1").andExpect(status().isTooManyRequests());
    }

    @Test
    void laAuditoriaDeFallosMasivosEstaAcotadaYDejaUnResumen() throws Exception {
        OrgPrueba org = crearOrg();
        for (int i = 0; i < 110; i++) {
            // correos distintos y origenes distintos para no activar los limites de cuenta/IP
            login(org.dominio(), "fantasma" + i + "@" + org.dominio(), "mala", "10.50." + (i / 200) + "." + (i % 200 + 1)).andExpect(status().isUnauthorized());
        }
        int filas = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'LOGIN_FALLIDO'", Integer.class, org.id());
        int resumenes = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'LOGIN_FALLIDO_LIMITADO'", Integer.class, org.id());
        assertEquals(100, filas);
        assertEquals(1, resumenes);
    }

    @Test
    void lasRespuestasDeBloqueoNoRevelanSiLaCuentaExiste() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip1 = ipAleatoria(), ip2 = ipAleatoria();
        for (int i = 0; i < 5; i++) {
            login(org.dominio(), u.correo(), "mala-" + i, ip1);
            login(org.dominio(), "fantasma@" + org.dominio(), "mala-" + i, ip2);
        }
        String conocida = login(org.dominio(), u.correo(), "x", ip1).andExpect(status().isTooManyRequests()).andReturn().getResponse().getContentAsString();
        String desconocida = login(org.dominio(), "fantasma@" + org.dominio(), "x", ip2).andExpect(status().isTooManyRequests()).andReturn().getResponse().getContentAsString();
        assertEquals(JSON.readTree(conocida).get("codigo"), JSON.readTree(desconocida).get("codigo"));
        assertEquals(JSON.readTree(conocida).get("mensaje"), JSON.readTree(desconocida).get("mensaje"));
        assertFalse(conocida.contains(u.correo()));
    }
}
