package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;

import com.incidesec.backend.ia.servicio.ClasificacionCorreo;
import com.incidesec.backend.ia.servicio.ClasificacionCorreo.Modelo;
import com.incidesec.backend.ia.servicio.ClienteIa;
import com.incidesec.backend.ia.servicio.ErrorEvaluacionIa;
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm;
import com.incidesec.backend.incidentes.servicio.IncidenteService;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.Explicable;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.Trabajo;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.senales.repositorio.SenalRepositorio;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;

import tools.jackson.databind.json.JsonMapper;

/** motor-correo-v2 en el programador: IA 1 decide sin consultar a Nexo; la explicacion va despues y nunca toca el veredicto. Sin BD ni red (mocks). */
class EvaluacionCorreoV2Test {

    private static final JsonMapper JSON = new JsonMapper();
    private final UUID org = UUID.randomUUID(), id = UUID.randomUUID(), senal = UUID.randomUUID();
    private EvaluacionCorreoRepositorio repo;
    private ClienteIa ia1;
    private EvaluadorCorreoLlm nexo;
    private EvaluacionCorreoProgramado prog;

    @BeforeEach
    void preparar() {
        repo = mock(EvaluacionCorreoRepositorio.class);
        ia1 = mock(ClienteIa.class);
        nexo = mock(EvaluadorCorreoLlm.class);
        prog = new EvaluacionCorreoProgramado(repo, ia1, nexo, mock(AuditoriaService.class), mock(PlatformTransactionManager.class), mock(IncidenteService.class),
                mock(FuenteRepositorio.class), mock(SenalRepositorio.class), mock(JdbcTemplate.class), new MockEnvironment().withProperty("spring.profiles.active", "test"),
                false, 30, 60, 600, "v2", false);
    }

    private Trabajo trabajo() {
        String entrada = "{\"asunto\":\"a\",\"texto\":\"t\",\"urls\":[],\"indicadores\":[],\"adjuntos\":[],\"autenticacion\":{\"dmarc\":\"PASS\"},\"accionPolitica\":\"ENTREGAR\",\"truncado\":false}";
        return new Trabajo(id, org, UUID.randomUUID(), "COLA1", "sha", senal, entrada, 0, Instant.now(), null);
    }

    private static ClasificacionCorreo clas(String cat, boolean abst) {
        return new ClasificacionCorreo(cat, abst, JSON.createObjectNode(), JSON.createObjectNode(), List.of(new Modelo("m", "h", "VALIDADO", "t")), "correo-cascada-v1");
    }

    private ArgumentCaptor<String> cerrarV2(String estado) {
        ArgumentCaptor<String> veredicto = ArgumentCaptor.forClass(String.class);
        verify(repo).cerrar(eq(org), eq(id), eq(estado), eq(senal), anyInt(), anyString(), eq("{\"explicacion_estado\":\"PENDIENTE\"}"), anyString(), veredicto.capture(), anyString(),
                eq("motor-correo-v2"), eq(true), eq(true));
        return veredicto;
    }

    @Test
    void ia1LegitimoSeEntregaAunqueNexoEsteOcupadoOCaidoYSeConservaElTexto() {
        when(repo.reclamar(anyInt())).thenReturn(Optional.of(trabajo()));
        when(ia1.clasificarCorreo(anyString(), anyString(), anyList())).thenReturn(clas("LEGITIMO", false));
        when(repo.cerrar(any(), any(), anyString(), any(), anyInt(), any(), any(), any(), any(), any(), anyString(), any(), anyBoolean())).thenReturn(1);
        prog.procesarSiguiente();
        assertEquals("ENTREGAR", cerrarV2("DECIDIDA").getValue());
        verifyNoInteractions(nexo); // el veredicto no consulta a Nexo: un Ollama ocupado no puede retrasarlo ni cambiarlo
    }

    @Test
    void ia1AbstencionNoEntregaYQuedaIncierta() {
        when(repo.reclamar(anyInt())).thenReturn(Optional.of(trabajo()));
        when(ia1.clasificarCorreo(anyString(), anyString(), anyList())).thenReturn(clas(null, true));
        when(repo.cerrar(any(), any(), anyString(), any(), anyInt(), any(), any(), any(), any(), any(), anyString(), any(), anyBoolean())).thenReturn(1);
        prog.procesarSiguiente();
        assertEquals(null, cerrarV2("INCIERTA").getValue()); // sin veredicto: nunca ENTREGAR
        verifyNoInteractions(nexo);
    }

    @Test
    void ia1NoDisponibleReintentaSinCerrarNiEntregar() {
        when(repo.reclamar(anyInt())).thenReturn(Optional.of(trabajo()));
        when(ia1.clasificarCorreo(anyString(), anyString(), anyList())).thenThrow(new ErrorEvaluacionIa(ErrorEvaluacionIa.NO_DISPONIBLE));
        prog.procesarSiguiente();
        verify(repo).reprogramar(org, id, 1, 60);
        verify(repo, never()).cerrar(any(), any(), anyString(), any(), anyInt(), any(), any(), any(), any(), any(), anyString(), any(), anyBoolean());
        verifyNoInteractions(nexo);
    }

    private Explicable explicable() {
        return new Explicable(id, org, "COLA1", "{\"asunto\":\"a\",\"texto\":\"t\",\"urls\":[],\"indicadores\":[],\"accionPolitica\":\"ENTREGAR\"}", "DECIDIDA", "PHISHING", "BLOQUEAR",
                "[\"IA1_PHISHING\"]", "{\"categoria\":\"PHISHING\",\"abstencion\":false}", Instant.now());
    }

    @Test
    void nexoOcupadoDejaLaExplicacionPendienteSinTocarLaDecision() {
        when(repo.reclamarExplicacion(anyInt())).thenReturn(Optional.of(explicable()));
        when(nexo.explicar(any(), any())).thenThrow(new ErrorEvaluacionIa(ErrorEvaluacionIa.OCUPADA));
        assertTrue(prog.explicarSiguiente());
        verify(repo).reprogramarExplicacion(org, id, 20);
        verify(repo, never()).guardarExplicacion(any(), any(), anyString());
        verify(repo, never()).cerrar(any(), any(), anyString(), any(), anyInt(), any(), any(), any(), any(), any(), anyString(), any(), anyBoolean());
    }

    @Test
    void nexoGeneraLaExplicacionDespuesDeLaDecisionYNoLaAltera() {
        when(repo.reclamarExplicacion(anyInt())).thenReturn(Optional.of(explicable()));
        doReturn(new EvaluadorCorreoLlm.Explicacion("Se bloqueo por phishing.", List.of("No abra enlaces."), "qwen")).when(nexo).explicar(any(), any());
        when(repo.guardarExplicacion(any(), any(), anyString())).thenReturn(1);
        prog.explicarSiguiente();
        ArgumentCaptor<EvaluadorCorreoLlm.Decision> d = ArgumentCaptor.forClass(EvaluadorCorreoLlm.Decision.class);
        verify(nexo).explicar(any(), d.capture());
        assertEquals("BLOQUEAR", d.getValue().veredicto()); // Nexo recibe la decision como hecho
        assertEquals(List.of("IA1_PHISHING"), d.getValue().motivos());
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(repo).guardarExplicacion(eq(org), eq(id), json.capture());
        assertTrue(json.getValue().contains("\"explicacion_estado\":\"GENERADA\"") && json.getValue().contains("Se bloqueo por phishing."));
        assertTrue(!json.getValue().contains("veredicto") && !json.getValue().contains("categoria"));
        verify(repo, never()).cerrar(any(), any(), anyString(), any(), anyInt(), any(), any(), any(), any(), any(), anyString(), any(), anyBoolean()); // el veredicto no se vuelve a escribir
        verify(repo, never()).reprogramarExplicacion(any(), any(), anyInt());
    }

    @Test
    void explicacionVencidaEliminaElTextoSinGenerarla() {
        Explicable viejo = new Explicable(id, org, "COLA1", "{}", "INCIERTA", "INCIERTO", null, "[\"ABSTENCION\"]", null, Instant.now().minusSeconds(2 * 3600));
        when(repo.reclamarExplicacion(anyInt())).thenReturn(Optional.of(viejo));
        prog.explicarSiguiente();
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(repo).guardarExplicacion(eq(org), eq(id), json.capture());
        assertEquals("{\"explicacion_estado\":\"VENCIDA\"}", json.getValue());
        verifyNoInteractions(nexo);
    }

    @Test
    void sinExplicacionesPendientesNoHaceNada() {
        when(repo.reclamarExplicacion(anyInt())).thenReturn(Optional.empty());
        assertEquals(false, prog.explicarSiguiente());
        verify(repo, never()).guardarExplicacion(any(), any(), isNull());
    }

    // ------------------------------------------------------------------ modelo NO validado: solo laboratorio

    private EvaluacionCorreoProgramado con(MockEnvironment env, boolean permitir) {
        return new EvaluacionCorreoProgramado(repo, ia1, nexo, mock(AuditoriaService.class), mock(PlatformTransactionManager.class), mock(IncidenteService.class),
                mock(FuenteRepositorio.class), mock(SenalRepositorio.class), mock(JdbcTemplate.class), env, permitir, 30, 60, 600, "v2", false);
    }

    @Test
    void permitirModeloNoValidadoSoloArrancaConPerfilLabOTest() {
        assertThrows(IllegalStateException.class, () -> con(new MockEnvironment(), true)); // sin perfil (produccion)
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> con(prod, true));
        MockEnvironment lab = new MockEnvironment();
        lab.setActiveProfiles("lab");
        con(lab, true); // laboratorio: permitido
        MockEnvironment test = new MockEnvironment();
        test.setActiveProfiles("test");
        con(test, true);
        con(new MockEnvironment(), false); // apagado: siempre valido
    }

    private ClasificacionCorreo borrador(String cat) {
        return new ClasificacionCorreo(cat, false, JSON.createObjectNode(), JSON.createObjectNode(), List.of(new Modelo("m", "h", "BORRADOR", "t")), "correo-cascada-v1");
    }

    @Test
    void modeloBorradorQuedaIncertaSinPermisoYSoloEntregaConPermisoDeLaboratorio() {
        when(repo.reclamar(anyInt())).thenReturn(Optional.of(trabajo()));
        when(ia1.clasificarCorreo(anyString(), anyString(), anyList())).thenReturn(borrador("LEGITIMO"));
        when(repo.cerrar(any(), any(), anyString(), any(), anyInt(), any(), any(), any(), any(), any(), anyString(), any(), anyBoolean())).thenReturn(1);
        prog.procesarSiguiente(); // `prog` = sin permiso (produccion)
        // el valor persistido sigue siendo modelo_validado = false: el permiso no marca nada como validado
        verify(repo).cerrar(any(), any(), eq("INCIERTA"), any(), anyInt(), any(), any(), any(), any(), eq("[\"MODELO_NO_VALIDADO\"]"), anyString(), eq(false), anyBoolean());

        clearInvocations(repo);
        MockEnvironment lab = new MockEnvironment();
        lab.setActiveProfiles("lab");
        when(repo.reclamar(anyInt())).thenReturn(Optional.of(trabajo()));
        when(repo.cerrar(any(), any(), anyString(), any(), anyInt(), any(), any(), any(), any(), any(), anyString(), any(), anyBoolean())).thenReturn(1);
        con(lab, true).procesarSiguiente();
        verify(repo).cerrar(any(), any(), eq("DECIDIDA"), any(), anyInt(), any(), any(), any(), eq("ENTREGAR"), any(), eq("motor-correo-v2"), eq(false), eq(true));
    }

    /** S109: la entrega por abstencion con riesgo bajo no rige para una fuente PUBLICA (Internet); laboratorio sin perfil, si; configuracion ilegible = publica. */
    @Test
    void elPerfilPublicoDeLaFuenteDesactivaLaEntregaPorAbstencionConRiesgoBajo() {
        assertTrue(EvaluacionCorreoProgramado.perfilPublico("{\"perfil\":\"PUBLICO\",\"dominio\":\"mayecy.com\"}"));
        assertEquals(false, EvaluacionCorreoProgramado.perfilPublico("{\"perfil\":\"PRIVADO\"}"));
        assertEquals(false, EvaluacionCorreoProgramado.perfilPublico("{\"dominio\":\"lab.invalid\"}"));
        assertEquals(false, EvaluacionCorreoProgramado.perfilPublico(null));
        assertTrue(EvaluacionCorreoProgramado.perfilPublico("{no es json"));
    }
}
