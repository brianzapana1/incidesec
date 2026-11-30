package com.incidesec.backend.riesgos.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.riesgos.perfil.BancoPerfil;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.RecorridoResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.RespuestaRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.ResumenResponse;
import com.incidesec.backend.seguridad.web.ApiException;

/** Asistente temporal del perfil: logica pura (sin Spring ni BD). Textos de ejemplo inventados; no hay respuestas reales. */
class PerfilRiesgoServiceTest {

    private final PerfilRiesgoService servicio = new PerfilRiesgoService();

    /** Contesta todo el recorrido; {@code eleccion} decide el codigo de cada posicion cerrada (por defecto la opcion indicada). */
    private PerfilRequest completo(Function<String, String> eleccion) {
        Map<String, RespuestaRequest> m = new HashMap<>();
        for (int i = 0; i < 25; i++) {
            RecorridoResponse r = servicio.recorrido(new PerfilRequest(m));
            if (r.completo()) {
                return new PerfilRequest(m);
            }
            var item = r.items().stream().filter(x -> x.posicion().equals(r.siguiente())).findFirst().orElseThrow();
            if (item.tipo().equals("TEXTO")) {
                m.put(item.posicion(), new RespuestaRequest(item.varianteId(), List.of(), ""));
            } else {
                String c = eleccion.apply(item.posicion());
                m.put(item.posicion(), new RespuestaRequest(item.varianteId(), List.of(item.opciones().contains(c) ? c : item.opciones().contains("SIN_REGISTRO_NO_SE") && c.equals("NO_SE") ? "SIN_REGISTRO_NO_SE" : item.opciones().get(0)), null));
            }
        }
        throw new AssertionError("el recorrido no termina");
    }

    @Test
    void sinRespuestas_empiezaEnQ01_con20PosicionesYSinVariantePosteriorDecidida() {
        RecorridoResponse r = servicio.recorrido(new PerfilRequest(Map.of()));
        assertEquals("Q01", r.siguiente());
        assertEquals(20, r.items().size());
        assertFalse(r.completo());
        assertEquals(BancoPerfil.VERSION, r.versionBanco());
        assertNull(r.items().get(1).varianteId()); // Q02 depende de Q01: no se asume nada
    }

    @Test
    void recorridoCompleto_tiene20PosicionesYElResumenCubreLasSieteDimensiones() {
        PerfilRequest p = completo(q -> "NO_SE");
        assertEquals(17, p.respuestas().values().stream().filter(x -> !x.codigos().isEmpty()).count());
        ResumenResponse s = servicio.resumen(p);
        assertEquals(7, s.dimensiones().size());
    }

    @Test
    void todoNoSe_dejaLasDimensionesNoEvaluablesYPideConfirmar_sinSuponerRiesgoBajo() {
        ResumenResponse s = servicio.resumen(completo(q -> "NO_SE"));
        // Q10 es MULTIPLE y admite NO_SE; Q14 usa SIN_REGISTRO_NO_SE: ambas cuentan como sin dato
        assertTrue(s.dimensiones().stream().noneMatch(d -> d.evaluable()), "ninguna dimension puede ser evaluable con solo «no sé»");
        assertTrue(s.aConfirmar().size() >= 10);
    }

    @Test
    void respuestasConcretas_hacenEvaluableUnaDimension_yGeneranOrientaciones() {
        ResumenResponse s = servicio.resumen(completo(q -> switch (q) {
            case "Q17" -> "NO_EXISTE";
            case "Q18" -> "SIN_RESPONSABLE";
            case "Q16" -> "NINGUNO";
            case "Q15" -> "SIN_LOGIN";
            case "Q09" -> "COMPROMETE_PAGOS";
            default -> "NO_SE";
        }));
        assertTrue(s.dimensiones().stream().filter(d -> d.dimension().equals("FINANCIERO")).findFirst().orElseThrow().evaluable());
        assertEquals(List.of("PROBAR_RECUPERACION", "DEFINIR_RESPONSABLE_RESPUESTA", "REVISAR_PROTECCION_CUENTAS", "REVISAR_ACCESOS"), s.orientaciones());
    }

    @Test
    void resumenDeRecorridoIncompleto_esConflicto() {
        ApiException e = assertThrows(ApiException.class, () -> servicio.resumen(new PerfilRequest(Map.of())));
        assertEquals("PERFIL_INCOMPLETO", e.getCodigo());
    }

    @Test
    void posicionDesconocida_esValidacionFallida_sinEcoDelContenido() {
        var req = new PerfilRequest(Map.of("Q99", new RespuestaRequest("Q99A", List.of("secreto-del-usuario"), null)));
        ApiException e = assertThrows(ApiException.class, () -> servicio.recorrido(req));
        assertEquals("VALIDACION_FALLIDA", e.getCodigo());
        assertFalse(e.getMessage().contains("secreto"));
    }

    @Test
    void respuestaInvalida_seInvalidaEnVezDeAceptarse() {
        var req = new PerfilRequest(Map.of("Q01", new RespuestaRequest("Q01A", List.of("NO_EXISTE_ESA_OPCION"), null)));
        RecorridoResponse r = servicio.recorrido(req);
        assertEquals("Q01", r.siguiente());
        assertEquals(List.of("Q01"), r.invalidadas());
    }
}
