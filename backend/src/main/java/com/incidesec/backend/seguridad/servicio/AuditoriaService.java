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
