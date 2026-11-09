package com.incidesec.backend.seguridad.entidad;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** organizacion_id es una columna simple: las FK compuestas (organizacion_id, id) las impone PostgreSQL. */
@Entity
@Table(name = "usuarios")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(nullable = false, length = 320)
    private String correo;

    @Column(nullable = false, length = 160)
    private String nombre;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private boolean activo = true;

    /** NULL = fecha desconocida (cuenta anterior a la migracion V36): no se inventa una fecha historica. */
    @Column(name = "password_cambiada_at")
    private Instant passwordCambiadaAt;

    @Column(name = "cambio_password_obligatorio", nullable = false)
    private boolean cambioPasswordObligatorio;

    @Version
    private Integer version;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deleted_by")
    private UUID deletedBy;

    protected Usuario() {
    }

    public Usuario(UUID organizacionId, String correo, String nombre, String passwordHash) {
        this.organizacionId = organizacionId;
        this.correo = correo;
        this.nombre = nombre;
        this.passwordHash = passwordHash;
    }

    public UUID getId() { return id; }
    public UUID getOrganizacionId() { return organizacionId; }
    public String getCorreo() { return correo; }
    public String getNombre() { return nombre; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public Instant getPasswordCambiadaAt() { return passwordCambiadaAt; }
    public void setPasswordCambiadaAt(Instant v) { this.passwordCambiadaAt = v; }
    public boolean isCambioPasswordObligatorio() { return cambioPasswordObligatorio; }
    public void setCambioPasswordObligatorio(boolean v) { this.cambioPasswordObligatorio = v; }
    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public Integer getVersion() { return version; }
    public Instant getDeletedAt() { return deletedAt; }

    public boolean estaVigente() { return activo && deletedAt == null; }
}
