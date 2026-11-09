package com.incidesec.backend.seguridad.entidad;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Hash REEMPLAZADO de un usuario (nunca la clave en claro). Append-only: un trigger rechaza UPDATE y DELETE. */
@Entity
@Table(name = "historial_contrasenas")
public class HistorialContrasena {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(name = "usuario_id", nullable = false, updatable = false)
    private UUID usuarioId;

    @Column(name = "password_hash", nullable = false, updatable = false)
    private String passwordHash;

    @Column(name = "reemplazada_at", nullable = false, updatable = false)
    private Instant reemplazadaAt = Instant.now();

    protected HistorialContrasena() {
    }

    public HistorialContrasena(UUID organizacionId, UUID usuarioId, String passwordHash) {
        this.organizacionId = organizacionId;
        this.usuarioId = usuarioId;
        this.passwordHash = passwordHash;
    }

    public String getPasswordHash() { return passwordHash; }
}
