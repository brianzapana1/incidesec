package com.incidesec.backend.evidencias.entidad;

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

/**
 * Tabla evidencias: METADATOS de un archivo almacenado en disco privado (ruta_privada es relativa y nunca sale por la API).
 * Las FK compuestas (organizacion_id, incidente_id) y (organizacion_id, subida_por) las impone PostgreSQL. Solo estado y
 * retencion_hasta cambian despues del alta; nunca se elimina fisicamente (FK RESTRICT / historial). Una evidencia ES un archivo:
 * las senales externas (correo, Wazuh) viven en `senales` / `incidente_senal`, no aqui.
 */
@Entity
@Table(name = "evidencias")
public class Evidencia {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(name = "incidente_id", nullable = false, updatable = false)
    private UUID incidenteId;

    @Column(name = "subida_por", nullable = false, updatable = false)
    private UUID subidaPor;

    @Column(name = "nombre_original", nullable = false, updatable = false, length = 255)
    private String nombreOriginal;

    @Column(name = "ruta_privada", nullable = false, updatable = false, columnDefinition = "text")
    private String rutaPrivada;

    @Column(length = 120, updatable = false)
    private String mime;

    @Column(name = "tamano_bytes", nullable = false, updatable = false)
    private long tamanoBytes;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, updatable = false, columnDefinition = "char(64)", length = 64)
    private String sha256;

    @Column(nullable = false, length = 30)
    private String estado = "VIGENTE";

    @Column(name = "creada_at", nullable = false, updatable = false)
    private Instant creadaAt = Instant.now();

    @Column(name = "retencion_hasta")
    private Instant retencionHasta;

    protected Evidencia() {
    }

    public Evidencia(UUID organizacionId, UUID incidenteId, UUID subidaPor, String nombreOriginal, String rutaPrivada, String mime,
            long tamanoBytes, String sha256) {
        this.organizacionId = organizacionId;
        this.incidenteId = incidenteId;
        this.subidaPor = subidaPor;
        this.nombreOriginal = nombreOriginal;
        this.rutaPrivada = rutaPrivada;
        this.mime = mime;
        this.tamanoBytes = tamanoBytes;
        this.sha256 = sha256;
    }

    public UUID getId() { return id; }
    public UUID getOrganizacionId() { return organizacionId; }
    public UUID getIncidenteId() { return incidenteId; }
    public UUID getSubidaPor() { return subidaPor; }
    public String getNombreOriginal() { return nombreOriginal; }
    public String getRutaPrivada() { return rutaPrivada; }
    public String getMime() { return mime; }
    public long getTamanoBytes() { return tamanoBytes; }
    public String getSha256() { return sha256; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public Instant getCreadaAt() { return creadaAt; }
    public Instant getRetencionHasta() { return retencionHasta; }
    public void setRetencionHasta(Instant retencionHasta) { this.retencionHasta = retencionHasta; }
}
