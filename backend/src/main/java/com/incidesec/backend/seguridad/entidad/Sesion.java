package com.incidesec.backend.seguridad.entidad;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Persistable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/** Solo se guarda el hash SHA-256 del token opaco (token_hash cambia al rotar el identificador de la sesion). */
@Entity
@Table(name = "sesiones")
public class Sesion implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(name = "usuario_id", nullable = false, updatable = false)
    private UUID usuarioId;

    @Column(name = "token_hash", nullable = false, length = 128)
    private String tokenHash;

    @Column(name = "creada_at", nullable = false, updatable = false)
    private Instant creadaAt;

    @Column(name = "expira_at", nullable = false)
    private Instant expiraAt;

    @Column(name = "revocada_at")
    private Instant revocadaAt;

    @Transient
    private boolean nueva = true;

    protected Sesion() {
    }

    public Sesion(UUID id, UUID organizacionId, UUID usuarioId, String tokenHash, Instant creadaAt, Instant expiraAt) {
        this.id = id;
        this.organizacionId = organizacionId;
        this.usuarioId = usuarioId;
        this.tokenHash = tokenHash;
        this.creadaAt = creadaAt;
        this.expiraAt = expiraAt;
    }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return nueva; }
    @PostLoad @PostPersist void marcarPersistida() { nueva = false; }

    public UUID getOrganizacionId() { return organizacionId; }
    public UUID getUsuarioId() { return usuarioId; }
    public Instant getCreadaAt() { return creadaAt; }
    public String getTokenHash() { return tokenHash; }
    public Instant getExpiraAt() { return expiraAt; }
    public Instant getRevocadaAt() { return revocadaAt; }

    public boolean estaActiva(Instant ahora) { return revocadaAt == null && expiraAt.isAfter(ahora); }
}
