package com.incidesec.backend.seguridad.entidad;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Politica de autenticacion de UNA organizacion (la PK es la organizacion). Si no hay fila, la politica vigente es la
 * POR DEFECTO virtual ({@link #porDefecto}): no se inserta nada. Los valores por defecto equivalen al comportamiento
 * previo (rotacion apagada, minimo 12, sin clases obligatorias).
 */
@Entity
@Table(name = "politicas_autenticacion")
public class PoliticaAutenticacion {

    @Id
    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(name = "rotacion_habilitada", nullable = false)
    private boolean rotacionHabilitada;

    @Column(name = "rotacion_intervalo_valor", nullable = false)
    private short rotacionIntervaloValor = 90;

    /** DIAS | MESES | ANIOS (CHECK en BD). */
    @Column(name = "rotacion_intervalo_unidad", nullable = false, length = 6)
    private String rotacionIntervaloUnidad = "DIAS";

    @Column(name = "rotacion_activada_at")
    private Instant rotacionActivadaAt;

    @Column(name = "longitud_minima", nullable = false)
    private short longitudMinima = 15; // minimo del sistema; la columna admite 12..128 (filas antiguas con 12 se elevan a 15 al leerse)

    @Column(name = "exigir_mayusculas", nullable = false)
    private boolean exigirMayusculas;

    @Column(name = "exigir_minusculas", nullable = false)
    private boolean exigirMinusculas;

    @Column(name = "exigir_numeros", nullable = false)
    private boolean exigirNumeros;

    @Column(name = "exigir_simbolos", nullable = false)
    private boolean exigirSimbolos;

    @Column(name = "bloquear_reutilizacion", nullable = false)
    private boolean bloquearReutilizacion;

    @Column(name = "historial_cantidad", nullable = false)
    private short historialCantidad = 3;

    @Column(name = "mfa_obligatorio", nullable = false)
    private boolean mfaObligatorio;

    @Column(name = "totp_permitido", nullable = false)
    private boolean totpPermitido;

    @Column(name = "correo_otp_permitido", nullable = false)
    private boolean correoOtpPermitido;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "actualizada_por")
    private UUID actualizadaPor;

    protected PoliticaAutenticacion() {
    }

    public PoliticaAutenticacion(UUID organizacionId) {
        this.organizacionId = organizacionId;
    }

    /** Politica virtual (sin fila en BD). */
    public static PoliticaAutenticacion porDefecto(UUID organizacionId) {
        return new PoliticaAutenticacion(organizacionId);
    }

    public UUID getOrganizacionId() { return organizacionId; }
    public boolean isRotacionHabilitada() { return rotacionHabilitada; }
    public void setRotacionHabilitada(boolean v) { this.rotacionHabilitada = v; }
    public int getRotacionIntervaloValor() { return rotacionIntervaloValor; }
    public void setRotacionIntervaloValor(int v) { this.rotacionIntervaloValor = (short) v; }
    public String getRotacionIntervaloUnidad() { return rotacionIntervaloUnidad; }
    public void setRotacionIntervaloUnidad(String v) { this.rotacionIntervaloUnidad = v; }
    public Instant getRotacionActivadaAt() { return rotacionActivadaAt; }
    public void setRotacionActivadaAt(Instant v) { this.rotacionActivadaAt = v; }
    /** Nunca por debajo del minimo del sistema (15), aunque la fila guarde un valor anterior. */
    public int getLongitudMinima() { return Math.max(15, longitudMinima); }
    public void setLongitudMinima(int v) { this.longitudMinima = (short) v; }
    public boolean isExigirMayusculas() { return exigirMayusculas; }
    public void setExigirMayusculas(boolean v) { this.exigirMayusculas = v; }
    public boolean isExigirMinusculas() { return exigirMinusculas; }
    public void setExigirMinusculas(boolean v) { this.exigirMinusculas = v; }
    public boolean isExigirNumeros() { return exigirNumeros; }
    public void setExigirNumeros(boolean v) { this.exigirNumeros = v; }
    public boolean isExigirSimbolos() { return exigirSimbolos; }
    public void setExigirSimbolos(boolean v) { this.exigirSimbolos = v; }
    public boolean isBloquearReutilizacion() { return bloquearReutilizacion; }
    public void setBloquearReutilizacion(boolean v) { this.bloquearReutilizacion = v; }
    public int getHistorialCantidad() { return historialCantidad; }
    public void setHistorialCantidad(int v) { this.historialCantidad = (short) v; }
    public boolean isMfaObligatorio() { return mfaObligatorio; }
    public void setMfaObligatorio(boolean v) { this.mfaObligatorio = v; }
    public boolean isTotpPermitido() { return totpPermitido; }
    public void setTotpPermitido(boolean v) { this.totpPermitido = v; }
    public boolean isCorreoOtpPermitido() { return correoOtpPermitido; }
    public void setCorreoOtpPermitido(boolean v) { this.correoOtpPermitido = v; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant v) { this.updatedAt = v; }
    public void setActualizadaPor(UUID v) { this.actualizadaPor = v; }
}
