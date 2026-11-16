package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.CorreoIngestaService;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

/**
 * El barrido PROGRAMADO de verdad: este contexto enciende el planificador (apagado en el perfil test) y acorta el intervalo, de modo que
 * Spring ejecuta OrdenesCorreoProgramado por su cuenta, sin que la prueba llame a barrer(). Verifica que la tarea esta registrada, que cancela
 * una orden vencida como EXPIRADA con actor null y que no escribe nada mas. Es un contexto Spring distinto (otro pool de conexiones).
 */
@TestPropertySource(properties = { "incidesec.planificador.habilitado=true", "incidesec.correo.ordenes.barrido-ms=500" })
class OrdenesCorreoBarridoProgramadoIT extends IntegracionBase {

    @Autowired FuenteRepositorio fuentes;
    @Autowired CorreoIngestaService correo;

    private ResultActions web(MockHttpServletRequestBuilder r, String token, Object cuerpo) throws Exception {
        r = r.header("Authorization", "Bearer " + token);
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    @Test
    void elPlanificadorEjecutaElBarridoSolo() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "CORREO", Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR));
        UUID f = tx(() -> {
            UUID id = fuentes.insertar(org.id(), "CORREO", "gw-" + aleatorio(), "Gateway IT", "PUSH", null, "{}", "vault:it/ref", null);
            fuentes.fijarActiva(org.id(), id, true);
            return id;
        });
        String cola = "B" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
        correo.ingerir(new ContextoFuente(org.id(), f), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid", "d@lab.invalid",
                "SINTETICO", "FILTRADO", Instant.now().minusSeconds(300), null, null, null, new BigDecimal("2.05"), null, "no action", "RETENER", null, null, null,
                null, null, null))));
        UUID senal = jdbc.queryForObject("SELECT senal_id FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ?", UUID.class, org.id(), cola);
        String orden = JSON.readTree(web(post("/api/correo/senales/" + senal + "/liberar"), token(u), Map.of("motivo", "m")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asString();
        jdbc.update("UPDATE ordenes_correo SET solicitada_at = now() - interval '30 hours' WHERE id = ?::uuid", orden);

        String estado = "SOLICITADA";
        for (int i = 0; i < 40 && !estado.equals("CANCELADA"); i++) { // hasta 20 s: el intervalo es de 0,5 s
            Thread.sleep(500);
            estado = jdbc.queryForObject("SELECT estado FROM ordenes_correo WHERE id = ?::uuid", String.class, orden);
        }
        assertEquals("CANCELADA", estado, "el barrido programado debio cancelar la orden vencida sin que nadie lo invocara");
        assertEquals("EXPIRADA", jdbc.queryForObject("SELECT resultado_codigo FROM ordenes_correo WHERE id = ?::uuid", String.class, orden));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ? AND accion = 'CORREO_ORDEN_EXPIRADA' AND actor_id IS NULL",
                Integer.class, org.id(), senal));
    }
}
