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
@Table(name = "organizaciones")
public class Organizacion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 160)
    private String nombre;

    @Column(length = 255)
    private String dominio;

    @Column(nullable = false)
    private boolean activa = true;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Organizacion() {
    }

    public Organizacion(String nombre, String dominio) {
        this.nombre = nombre;
        this.dominio = dominio;
    }

    public UUID getId() { return id; }
    public String getNombre() { return nombre; }
    public String getDominio() { return dominio; }
    public boolean isActiva() { return activa; }
    public void setActiva(boolean activa) { this.activa = activa; }
    public Instant getDeletedAt() { return deletedAt; }

    /** Vigente = utilizable para iniciar sesion. */
    public boolean estaVigente() { return activa && deletedAt == null; }
}
