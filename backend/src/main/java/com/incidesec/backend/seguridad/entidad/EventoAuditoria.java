package com.incidesec.backend.seguridad.entidad;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Append-only: un trigger de PostgreSQL rechaza UPDATE y DELETE. Por eso todo es updatable=false. */
@Entity
@Table(name = "eventos_auditoria")
public class EventoAuditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(nullable = false, updatable = false, length = 100)
    private String accion;

    @Column(nullable = false, updatable = false, length = 80)
    private String entidad;

    @Column(name = "entidad_id", updatable = false)
    private UUID entidadId;

    /** JSON ya serializado por el llamador (solo valores controlados: nunca contrasenas ni tokens). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false)
    private String despues;

    @Column(name = "creado_at", nullable = false, updatable = false)
    private Instant creadoAt = MarcaTiempo.siguiente(); // orden estricto del historial (ver MarcaTiempo)

    @Column(name = "correlacion_id", updatable = false)
    private UUID correlacionId;

    protected EventoAuditoria() {
    }

    public EventoAuditoria(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId,
            String despues, UUID correlacionId) {
        this.organizacionId = organizacionId;
        this.actorId = actorId;
        this.accion = accion;
        this.entidad = entidad;
        this.entidadId = entidadId;
        this.despues = despues;
        this.correlacionId = correlacionId;
    }

    public UUID getId() { return id; }
}
