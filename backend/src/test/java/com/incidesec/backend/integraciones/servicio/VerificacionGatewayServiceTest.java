package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.repositorio.CredencialFuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio.Actividad;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/** Estados derivados del gateway de correo (sin red: el DNS es un doble de prueba). */
class VerificacionGatewayServiceTest {

    private final FuenteRepositorio fuentes = mock(FuenteRepositorio.class);
    private final CredencialFuenteRepositorio credenciales = mock(CredencialFuenteRepositorio.class);
    private final IngestaRepositorio ingestas = mock(IngestaRepositorio.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final AtomicReference<List<String>> mx = new AtomicReference<>(List.of("mx1.gateway.bo"));
    private final Instant ahora = Instant.parse("2026-11-13T12:00:00Z");
    private final VerificacionGatewayService s = new VerificacionGatewayService(fuentes, credenciales, ingestas, auditoria, d -> mx.get(),
            Clock.fixed(ahora, ZoneOffset.UTC));
    private final UUID org = UUID.randomUUID(), id = UUID.randomUUID();
    private final UsuarioAutenticado actor = new UsuarioAutenticado(UUID.randomUUID(), org, UUID.randomUUID(), "a@b.bo", "Admin");

    private void fuente(String tipo, String cfg, boolean activa) {
        when(fuentes.porId(org, id)).thenReturn(Optional.of(new Fila(id, tipo, "gw", "Gateway", "PUSH", null, cfg, null, activa, null, ahora, ahora)));
    }

    private static final String CFG = "{\"dominio\":\"empresa.bo\",\"gatewayHost\":\"mx1.gateway.bo\"}";

    private String estado() {
        return s.verificar(actor, id).estado();
    }

    @Test
    void estadosDelGateway() {
        when(credenciales.contarVigentes(org, id, "INGESTA")).thenReturn(1);
        when(ingestas.actividad(eq(org), eq(id), any())).thenReturn(new Actividad(null, 0));

        fuente("CORREO", "{}", true);
        assertEquals("PENDIENTE_CONFIGURACION", estado());
        fuente("CORREO", CFG, false);
        assertEquals("PENDIENTE_CONFIGURACION", estado());
        fuente("CORREO", CFG, true);
        assertEquals("ESPERANDO_EVENTOS", estado());

        mx.set(List.of("mx.otro-proveedor.com"));
        var r = s.verificar(actor, id);
        assertEquals("DNS_NO_VALIDO", r.estado());
        assertEquals("MX_NO_APUNTA_AL_GATEWAY", r.pasos().stream().filter(p -> p.paso().equals("DNS_MX")).findFirst().orElseThrow().codigo());
        mx.set(null);
        assertEquals("DNS_NO_VALIDO", estado(), "DNS sin respuesta");
        mx.set(List.of("mx1.gateway.bo"));

        when(ingestas.actividad(eq(org), eq(id), any())).thenReturn(new Actividad(ahora.minusSeconds(60), 3));
        assertEquals("OPERATIVO", estado());
        when(ingestas.actividad(eq(org), eq(id), any())).thenReturn(new Actividad(ahora.minusSeconds(3 * 86400), 0));
        assertEquals("DEGRADADO", estado(), "valido antes, sin eventos en la ventana: degradado (no bloquea incidentes)");

        // H-INT-13: tener clave de POLITICAS u ORDENES pero ninguna de INGESTA sigue siendo PENDIENTE_CONFIGURACION
        when(credenciales.contarVigentes(org, id, "INGESTA")).thenReturn(0);
        when(credenciales.contarVigentes(org, id, "POLITICAS")).thenReturn(1);
        when(credenciales.contarVigentes(org, id, "ORDENES")).thenReturn(1);
        assertEquals("PENDIENTE_CONFIGURACION", estado());
        verify(auditoria, atLeastOnce()).registrar(eq(org), any(), eq("GATEWAY_VERIFICACION"), any(), eq(id), any());
    }

    @Test
    void perfilPrivadoNoExigeMxPublicoNiGatewayYDistingueLatidoDeEventoHistorico() {
        String privada = "{\"perfil\":\"PRIVADO\",\"dominio\":\"laboratorio-a.test\"}";
        mx.set(null); // sin DNS: en el perfil privado no se consulta ni importa
        when(credenciales.contarVigentes(org, id, "INGESTA")).thenReturn(1);
        when(ingestas.actividad(eq(org), eq(id), any())).thenReturn(new Actividad(ahora.minusSeconds(3 * 86400), 0));
        fuente("CORREO", privada, true);
        var r = s.verificar(actor, id);
        assertEquals("PRIVADO", r.perfil());
        assertEquals("OK", r.pasos().stream().filter(p -> p.paso().equals("CONFIGURACION")).findFirst().orElseThrow().estado());
        assertEquals("PERFIL_PRIVADO_SIN_MX_PUBLICO", r.pasos().stream().filter(p -> p.paso().equals("DNS_MX")).findFirst().orElseThrow().codigo());
        assertEquals("DEGRADADO", r.estado(), "evento historico (3 dias) y sin latido: no se marca sano");
        // latido: una credencial usada hace 41 s prueba que el gateway esta comunicado AHORA aunque no haya correo reciente
        when(credenciales.ultimoUsoAutenticado(org, id)).thenReturn(ahora.minusSeconds(41));
        var v = s.verificar(actor, id);
        assertEquals("OPERATIVO", v.estado());
        assertEquals("OK", v.pasos().stream().filter(p -> p.paso().equals("COMUNICACION_ACTUAL")).findFirst().orElseThrow().estado());
        // un latido viejo no basta
        when(credenciales.ultimoUsoAutenticado(org, id)).thenReturn(ahora.minusSeconds(3600));
        assertEquals("DEGRADADO", s.verificar(actor, id).estado());
        // el mismo dominio .test en perfil PUBLICO (por defecto) sigue exigiendo gateway y MX
        fuente("CORREO", "{\"dominio\":\"laboratorio-a.test\"}", true);
        assertEquals("PENDIENTE_CONFIGURACION", estado());
        // el perfil privado tampoco funciona sin dominio
        fuente("CORREO", "{\"perfil\":\"PRIVADO\"}", true);
        var sin = s.verificar(actor, id);
        assertEquals("PENDIENTE_CONFIGURACION", sin.estado());
        assertEquals("FALTA_DOMINIO", sin.pasos().stream().filter(p -> p.paso().equals("CONFIGURACION")).findFirst().orElseThrow().codigo());
    }

    @Test
    void soloFuentesDeCorreoYDeLaOrganizacion() {
        fuente("WAZUH", "{}", true);
        assertEquals("FUENTE_NO_VERIFICABLE", assertThrows(ApiException.class, () -> s.verificar(actor, id)).getCodigo());
        when(fuentes.porId(org, id)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ApiException.class, () -> s.verificar(actor, id)).getEstado().value());
        verify(ingestas, never()).actividad(any(), any(), any());
    }

    @Test
    void registrosMx() {
        assertEquals("mx1.gateway.bo", VerificacionGatewayService.destinoMx("10 MX1.Gateway.BO."));
        assertNull(VerificacionGatewayService.destinoMx("mx1.gateway.bo"));
        assertNull(VerificacionGatewayService.destinoMx("diez mx1.gateway.bo"));
    }
}
