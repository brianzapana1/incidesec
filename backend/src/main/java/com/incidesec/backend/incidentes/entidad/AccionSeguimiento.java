package com.incidesec.backend.incidentes.entidad;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Tabla acciones_seguimiento: historial del incidente. Append-only (trigger de PostgreSQL), todo updatable=false. */
@Entity
@Table(name = "acciones_seguimiento")
public class AccionSeguimiento {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(name = "incidente_id", nullable = false, updatable = false)
    private UUID incidenteId;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Column(nullable = false, updatable = false, length = 80)
    private String accion;

    @Column(updatable = false, columnDefinition = "text")
    private String detalle;

    @Column(name = "estado_anterior", updatable = false, length = 30)
    private String estadoAnterior;

    @Column(name = "estado_nuevo", updatable = false, length = 30)
    private String estadoNuevo;

    @Column(name = "creada_at", nullable = false, updatable = false)
    private Instant creadaAt = com.incidesec.backend.seguridad.entidad.MarcaTiempo.siguiente(); // orden estricto del seguimiento

    protected AccionSeguimiento() {
    }

    public AccionSeguimiento(UUID organizacionId, UUID incidenteId, UUID actorId, String accion, String detalle,
            String estadoAnterior, String estadoNuevo) {
        this.organizacionId = organizacionId;
        this.incidenteId = incidenteId;
        this.actorId = actorId;
        this.accion = accion;
        this.detalle = detalle;
        this.estadoAnterior = estadoAnterior;
        this.estadoNuevo = estadoNuevo;
    }

    public UUID getId() { return id; }
    public UUID getIncidenteId() { return incidenteId; }
    public UUID getActorId() { return actorId; }
    public String getAccion() { return accion; }
    public String getDetalle() { return detalle; }
    public String getEstadoAnterior() { return estadoAnterior; }
    public String getEstadoNuevo() { return estadoNuevo; }
    public Instant getCreadaAt() { return creadaAt; }
}
