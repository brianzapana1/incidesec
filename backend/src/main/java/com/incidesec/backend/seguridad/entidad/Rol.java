package com.incidesec.backend.seguridad.entidad;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "roles")
public class Rol {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(nullable = false, length = 60)
    private String codigo;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Rol() {
    }

    public Rol(UUID organizacionId, String codigo, String nombre) {
        this.organizacionId = organizacionId;
        this.codigo = codigo;
        this.nombre = nombre;
    }

    public UUID getId() { return id; }
    public UUID getOrganizacionId() { return organizacionId; }
    public String getCodigo() { return codigo; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
}
