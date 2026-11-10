package com.incidesec.backend.seguridad.servicio;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.seguridad.entidad.EventoAuditoria;
import com.incidesec.backend.seguridad.repositorio.EventoAuditoriaRepository;

@Service
public class AuditoriaService {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaService.class);

    private final EventoAuditoriaRepository repo;
    private final TransactionTemplate nuevaTx;

    public AuditoriaService(EventoAuditoriaRepository repo, PlatformTransactionManager tm) {
        this.repo = repo;
        this.nuevaTx = new TransactionTemplate(tm);
        this.nuevaTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Para eventos de autenticacion: transaccion propia, de modo que un rollback del llamador no borre
     * el evento. Si la auditoria falla, se registra un error tecnico y el flujo principal continua.
     */
    public void registrar(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo) {
        try {
            nuevaTx.executeWithoutResult(s -> guardar(organizacionId, actorId, accion, entidad, entidadId, motivo));
        } catch (RuntimeException e) {
            registrarFalloEnLog(organizacionId, actorId, accion, entidadId, e);
        }
    }

    /** Para operaciones administrativas: participa en la transaccion del llamador; si falla, se revierte todo. */
    public void registrarAtomico(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo) {
        guardar(organizacionId, actorId, accion, entidad, entidadId, motivo);
    }

    /**
     * Evento con detalle estructurado en `despues` (JSONB), construido con un serializador JSON (sin concatenar texto): admite texto
     * libre acotado (p. ej. el motivo de un descarte) sin riesgo de inyeccion. Participa en la transaccion del llamador.
     */
    public void registrarDetalle(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, java.util.Map<String, String> campos) {
        var obj = DETALLE.createObjectNode();
        campos.forEach((k, v) -> {
            if (v != null && v.length() > 1000) throw new IllegalArgumentException("Detalle de auditoria demasiado largo");
            obj.put(k, v);
        });
        repo.saveAndFlush(new EventoAuditoria(organizacionId, actorId, accion, entidad, entidadId, DETALLE.writeValueAsString(obj), UUID.randomUUID())); // flush: el historial se lee por JDBC en la misma transaccion
    }

    private static final tools.jackson.databind.json.JsonMapper DETALLE = tools.jackson.databind.json.JsonMapper.builder().build();
    private static final java.util.regex.Pattern CODIGO =java.util.regex.Pattern.compile("[A-Za-z0-9_:. -]{1,120}");

    /**
     * Cambio de roles o permisos CON detalle: {"ref":..., "agregados":[...], "retirados":[...]} en la columna despues (JSONB).
     * Participa en la transaccion del llamador. Solo codigos controlados (regex sin comillas ni barras): nunca datos libres del cliente.
     */
    public void registrarCambio(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String referencia,
            java.util.Collection<String> agregados, java.util.Collection<String> retirados) {
        repo.save(new EventoAuditoria(organizacionId, actorId, accion, entidad, entidadId,
                "{\"ref\":\"" + seguro(referencia) + "\",\"agregados\":" + lista(agregados) + ",\"retirados\":" + lista(retirados) + "}", UUID.randomUUID()));
    }

    private static String seguro(String v) {
        if (v == null || !CODIGO.matcher(v).matches()) throw new IllegalArgumentException("Valor de auditoria no permitido");
        return v;
    }

    private static String lista(java.util.Collection<String> valores) {
        return valores.stream().sorted().map(v -> "\"" + seguro(v) + "\"").collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    /** Si la auditoria en BD falla, queda al menos una linea de log estructurada (sin secretos) para reconstruirla. */
    private static void registrarFalloEnLog(UUID org, UUID actor, String accion, UUID entidadId, RuntimeException e) {
        log.error("AUDITORIA_NO_PERSISTIDA accion={} org={} actor={} entidadId={} causa={}", accion, org, actor, entidadId,
                e.getClass().getSimpleName());
    }

    private void guardar(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo) {
        repo.save(new EventoAuditoria(organizacionId, actorId, accion, entidad, entidadId, json(motivo), UUID.randomUUID()));
    }

    /** El motivo es siempre un literal interno o UUID, nunca un dato libre del cliente: se rechaza cualquier otro caracter. */
    static String json(String motivo) {
        if (motivo == null) return null;
        if (!motivo.matches("[A-Za-z0-9_,:. -]{1,300}")) {
            throw new IllegalArgumentException("Motivo de auditoria no permitido");
        }
        return "{\"motivo\":\"" + motivo + "\"}";
    }
}
