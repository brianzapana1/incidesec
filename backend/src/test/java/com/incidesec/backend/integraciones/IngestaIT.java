package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.IngestaService;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.EventoEntrada;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.IngestaResponse;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.LoteRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.json.JsonMapper;

/**
 * Nucleo de ingesta (C2) a nivel de SERVICIO contra Incidesec_test. NO cubre HTTP ni autenticacion del colector: esa capa depende de
 * la tabla de credenciales (migracion pendiente de aprobacion). El ContextoFuente se construye aqui desde la BD, simulando lo que
 * entregara la capa de credenciales.
 */
class IngestaIT extends IntegracionBase {

    @Autowired IngestaService ingesta;
    @Autowired FuenteRepositorio fuentes;

    private record Fuente(OrgPrueba org, UUID id, String clave, ContextoFuente ctx) {
    }

    private Fuente fuente(OrgPrueba org, String tipo, boolean activa) {
        String clave = "f-" + aleatorio();
        String modo = tipo.equals("WAZUH") ? "PULL" : "PUSH";
        UUID id = tx(() -> {
            UUID f = fuentes.insertar(org.id(), tipo, clave, "Fuente IT", modo, null, "{}", "vault:it/ref", modo.equals("PULL") ? 60 : null);
            if (activa) fuentes.fijarActiva(org.id(), f, true);
            return f;
        });
        return new Fuente(org, id, clave, new ContextoFuente(org.id(), id));
    }

    private static EventoEntrada ev(String id) {
        return new EventoEntrada(id, "Alerta " + id, "descripcion", Instant.now().minusSeconds(30), 50,
                JsonMapper.builder().build().createObjectNode().put("regla", "5710"));
    }

    private static LoteRequest lote(String clave, EventoEntrada... eventos) {
        return new LoteRequest(clave, List.of(eventos));
    }

    private int senales(Fuente f) {
        return jdbc.queryForObject("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_clave = ?", Integer.class, f.org().id(), f.clave());
    }

    @Test
    void registraSenalesPendientesConProcedenciaYAudita() {
        Fuente f = fuente(crearOrg(), "API", true);
        String id = "al-" + aleatorio();
        IngestaResponse r = ingesta.ingerir(f.ctx(), lote(null, ev(id)));
        assertEquals("COMPLETADA", r.estado());
        assertEquals(1, r.registrados());
        var fila = jdbc.queryForMap("SELECT fuente_tipo, fuente_clave, estado, hash_origen, payload_original::text AS p, severidad_tecnica FROM senales WHERE organizacion_id = ? AND identificador_externo = ?",
                f.org().id(), id);
        assertEquals("API", fila.get("fuente_tipo"));
        assertEquals(f.clave(), fila.get("fuente_clave"));
        assertEquals("PENDIENTE", fila.get("estado")); // una senal NO es un incidente
        assertEquals(64, ((String) fila.get("hash_origen")).trim().length());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Integer.class, f.org().id()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'INGESTA_REGISTRADA' AND entidad_id = ? AND actor_id IS NULL",
                Integer.class, f.org().id(), r.ejecucionId()));
        assertEquals("COMPLETADA", jdbc.queryForObject("SELECT estado FROM ejecuciones_ingesta WHERE id = ?", String.class, r.ejecucionId()));
    }

    @Test
    void duplicadoDentroYFueraDelLoteNoCreaSenalNueva() {
        Fuente f = fuente(crearOrg(), "API", true);
        String id = "d-" + aleatorio();
        IngestaResponse a = ingesta.ingerir(f.ctx(), lote(null, ev(id), ev(id)));
        assertEquals(1, a.registrados());
        assertEquals(1, a.duplicados());
        IngestaResponse b = ingesta.ingerir(f.ctx(), lote(null, ev(id)));
        assertEquals(0, b.registrados());
        assertEquals(1, b.duplicados());
        assertEquals("COMPLETADA", b.estado());
        assertEquals(1, senales(f));
    }

    @Test
    void mismoIdentificadorEnOtraFuenteOOtraOrganizacionEsOtraSenal() {
        OrgPrueba o1 = crearOrg();
        Fuente a = fuente(o1, "API", true);
        Fuente b = fuente(o1, "API", true); // otra instancia Wazuh de la misma organizacion
        Fuente c = fuente(crearOrg(), "API", true);
        String id = "mismo-" + aleatorio();
        for (Fuente f : List.of(a, b, c)) assertEquals(1, ingesta.ingerir(f.ctx(), lote(null, ev(id))).registrados());
        assertEquals(1, senales(a));
        assertEquals(1, senales(b));
        assertEquals(1, senales(c));
    }

    @Test
    void ingestaParcialConservaLosValidosYReportaMotivosFijos() {
        Fuente f = fuente(crearOrg(), "API", true);
        EventoEntrada sinId = new EventoEntrada(null, "t", null, Instant.now(), null, null);
        EventoEntrada fechaMala = new EventoEntrada("fm-" + aleatorio(), "t", null, null, null, null);
        IngestaResponse r = ingesta.ingerir(f.ctx(), lote(null, ev("v-" + aleatorio()), sinId, fechaMala));
        assertEquals("PARCIAL", r.estado());
        assertEquals(1, r.registrados());
        assertEquals(2, r.fallidos());
        assertEquals("SIN_IDENTIFICADOR", r.resultados().get(1).motivo());
        assertEquals("FECHA_INVALIDA", r.resultados().get(2).motivo());
        assertEquals(1, senales(f));
        assertEquals("FALLIDA", ingesta.ingerir(f.ctx(), lote(null, sinId)).estado());
    }

    @Test
    void metadatosConSecretosSeGuardanRedactados() {
        Fuente f = fuente(crearOrg(), "API", true);
        String id = "s-" + aleatorio();
        var meta = JsonMapper.builder().build().createObjectNode().put("password", "NoDebeGuardarse").put("host", "srv1");
        ingesta.ingerir(f.ctx(), lote(null, new EventoEntrada(id, "t", null, Instant.now(), null, meta)));
        String p = jdbc.queryForObject("SELECT payload_original::text FROM senales WHERE organizacion_id = ? AND identificador_externo = ?", String.class, f.org().id(), id);
        assertFalse(p.contains("NoDebeGuardarse"));
        assertTrue(p.contains("srv1"));
    }

    @Test
    void reintentoConLaMismaClaveDeIdempotenciaDevuelveElResultadoGuardadoSinReprocesar() {
        Fuente f = fuente(crearOrg(), "API", true);
        String clave = "lote-" + aleatorio();
        IngestaResponse a = ingesta.ingerir(f.ctx(), lote(clave, ev("i1-" + aleatorio())));
        IngestaResponse b = ingesta.ingerir(f.ctx(), lote(clave, ev("i2-" + aleatorio()), ev("i3-" + aleatorio())));
        assertTrue(b.repetida());
        assertEquals(a.ejecucionId(), b.ejecucionId());
        assertEquals(1, b.registrados()); // resultado del primer lote, no del segundo
        assertEquals(1, senales(f));
        // la misma clave en otra fuente es un lote distinto
        Fuente g = fuente(f.org(), "API", true);
        assertFalse(ingesta.ingerir(g.ctx(), lote(clave, ev("i4-" + aleatorio()))).repetida());
    }

    @Test
    void fuenteInactivaAjenaOInexistenteSeRechazaConElMismoError() {
        OrgPrueba o1 = crearOrg();
        Fuente inactiva = fuente(o1, "API", false);
        Fuente deOtra = fuente(crearOrg(), "API", true);
        List<ContextoFuente> malos = List.of(inactiva.ctx(), new ContextoFuente(o1.id(), deOtra.id()), // fuente de otra organizacion
                new ContextoFuente(o1.id(), UUID.randomUUID()));
        for (ContextoFuente c : malos) {
            ApiException e = assertThrows(ApiException.class, () -> ingesta.ingerir(c, lote(null, ev("x-" + aleatorio()))));
            assertEquals("FUENTE_NO_AUTORIZADA", e.getCodigo());
            assertEquals(403, e.getEstado().value());
        }
        assertEquals(0, senales(inactiva));
        assertEquals(0, senales(deOtra));
    }

    @Test
    void metadatosConNulSeRechazanSinTumbarElLote() {
        Fuente f = fuente(crearOrg(), "API", true);
        var meta = JsonMapper.builder().build().createObjectNode().put("a", "x\u0000y");
        IngestaResponse r = ingesta.ingerir(f.ctx(), lote(null, new EventoEntrada("n-" + aleatorio(), "t", null, Instant.now(), null, meta), ev("ok-" + aleatorio())));
        assertEquals("PARCIAL", r.estado());
        assertEquals("METADATOS_INVALIDOS", r.resultados().get(0).motivo());
        assertEquals(1, senales(f));
    }

    @Test
    void trasDesactivarLaFuenteLaIngestaSeRechazaYNoSeRegistranSenales() throws Exception {
        Fuente f = fuente(crearOrg(), "API", true);
        assertEquals(1, ingesta.ingerir(f.ctx(), lote(null, ev("p-" + aleatorio()))).registrados());
        tx(() -> { fuentes.fijarActiva(f.org().id(), f.id(), false); return null; });
        assertEquals("FUENTE_NO_AUTORIZADA", assertThrows(ApiException.class, () -> ingesta.ingerir(f.ctx(), lote(null, ev("q-" + aleatorio())))).getCodigo());
        assertEquals(1, senales(f));
    }

    @Test
    void elContratoGenericoSoloAceptaFuentesDeTipoAPI() {
        OrgPrueba o = crearOrg();
        for (String tipo : new String[] {"CORREO", "WAZUH"}) {
            Fuente f = fuente(o, tipo, true);
            assertEquals("FUENTE_NO_AUTORIZADA", assertThrows(ApiException.class, () -> ingesta.ingerir(f.ctx(), lote(null, ev("t-" + aleatorio())))).getCodigo());
            assertEquals(0, senales(f));
        }
    }

    @Test
    void loteVacioOExcesoDeEventosDa400() {
        Fuente f = fuente(crearOrg(), "API", true);
        assertEquals("LOTE_INVALIDO", assertThrows(ApiException.class, () -> ingesta.ingerir(f.ctx(), new LoteRequest(null, List.of()))).getCodigo());
        List<EventoEntrada> muchos = new ArrayList<>();
        for (int i = 0; i < 101; i++) muchos.add(ev("m" + i));
        assertEquals("LOTE_INVALIDO", assertThrows(ApiException.class, () -> ingesta.ingerir(f.ctx(), new LoteRequest(null, muchos))).getCodigo());
        assertEquals("LOTE_INVALIDO", assertThrows(ApiException.class, () -> ingesta.ingerir(f.ctx(), lote("con espacio y !", ev("z")))).getCodigo());
        assertEquals(0, senales(f));
    }

    @Test
    void lotesConcurrentesConElMismoEventoCreanUnaSolaSenal() throws Exception {
        Fuente f = fuente(crearOrg(), "API", true);
        String id = "conc-" + aleatorio();
        IngestaResponse[] rs = concurrente(8, () -> ingesta.ingerir(f.ctx(), lote(null, ev(id))));
        assertEquals(1, senales(f));
        assertEquals(1, java.util.Arrays.stream(rs).mapToInt(IngestaResponse::registrados).sum());
        assertEquals(7, java.util.Arrays.stream(rs).mapToInt(IngestaResponse::duplicados).sum());
    }

    @Test
    void lotesConcurrentesConLaMismaClaveDeIdempotenciaSeProcesanUnaVez() throws Exception {
        Fuente f = fuente(crearOrg(), "API", true);
        String clave = "idem-" + aleatorio();
        String id = "ci-" + aleatorio();
        IngestaResponse[] rs = concurrente(8, () -> ingesta.ingerir(f.ctx(), lote(clave, ev(id))));
        assertEquals(1, java.util.Arrays.stream(rs).filter(r -> !r.repetida()).count());
        assertEquals(1, java.util.Arrays.stream(rs).map(IngestaResponse::ejecucionId).distinct().count());
        assertEquals(1, senales(f));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ejecuciones_ingesta WHERE organizacion_id = ? AND fuente_id = ?", Integer.class, f.org().id(), f.id()));
        assertEquals(1, java.util.Arrays.stream(rs).filter(r -> !r.repetida()).mapToInt(IngestaResponse::registrados).sum());
        assertEquals(7, java.util.Arrays.stream(rs).filter(IngestaResponse::repetida).count());
    }

    private IngestaResponse[] concurrente(int hilos, Callable<IngestaResponse> tarea) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        CountDownLatch salida = new CountDownLatch(1);
        try {
            List<Future<IngestaResponse>> fs = new ArrayList<>();
            for (int i = 0; i < hilos; i++) fs.add(pool.submit(() -> { salida.await(); return tarea.call(); }));
            salida.countDown();
            IngestaResponse[] out = new IngestaResponse[hilos];
            for (int i = 0; i < hilos; i++) out[i] = fs.get(i).get();
            return out;
        } finally {
            pool.shutdownNow();
        }
    }
}
