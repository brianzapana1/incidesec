package com.incidesec.backend.incidentes.entidad;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Tabla incidentes. Las FK compuestas (organizacion_id, X) las impone PostgreSQL; aqui son columnas simples.
 * updated_at lo mantiene un trigger de la BD y no se mapea. No hay eliminacion fisica ni endpoint de borrado.
 */
@Entity
@Table(name = "incidentes")
public class Incidente {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(nullable = false, updatable = false, length = 45)
    private String codigo;

    @Column(nullable = false, length = 250)
    private String titulo;

    @Column(nullable = false, columnDefinition = "text")
    private String descripcion;

    @Column(name = "categoria_id")
    private UUID categoriaId;

    @Column(name = "activo_principal_id")
    private UUID activoPrincipalId;

    @Column(name = "responsable_id")
    private UUID responsableId;

    @Column(name = "creado_por", nullable = false, updatable = false)
    private UUID creadoPor;

    @Column(nullable = false, length = 30)
    private String estado = "NUEVO";

    @Column(name = "abierto_at", nullable = false, updatable = false)
    private Instant abiertoAt = Instant.now();

    @Column(name = "cerrado_at")
    private Instant cerradoAt;

    @Version
    private Integer version;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Incidente() {
    }

    public Incidente(UUID organizacionId, String codigo, String titulo, String descripcion, UUID categoriaId,
            UUID activoPrincipalId, UUID creadoPor) {
        this.organizacionId = organizacionId;
        this.codigo = codigo;
        this.titulo = titulo;
        this.descripcion = descripcion;
        this.categoriaId = categoriaId;
        this.activoPrincipalId = activoPrincipalId;
        this.creadoPor = creadoPor;
    }

    public UUID getId() { return id; }
    public UUID getOrganizacionId() { return organizacionId; }
    public String getCodigo() { return codigo; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public UUID getCategoriaId() { return categoriaId; }
    public void setCategoriaId(UUID categoriaId) { this.categoriaId = categoriaId; }
    public UUID getActivoPrincipalId() { return activoPrincipalId; }
    public void setActivoPrincipalId(UUID activoPrincipalId) { this.activoPrincipalId = activoPrincipalId; }
    public UUID getResponsableId() { return responsableId; }
    public void setResponsableId(UUID responsableId) { this.responsableId = responsableId; }
    public UUID getCreadoPor() { return creadoPor; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public Instant getAbiertoAt() { return abiertoAt; }
    public Instant getCerradoAt() { return cerradoAt; }
    public void setCerradoAt(Instant cerradoAt) { this.cerradoAt = cerradoAt; }
    public Integer getVersion() { return version; }
}
