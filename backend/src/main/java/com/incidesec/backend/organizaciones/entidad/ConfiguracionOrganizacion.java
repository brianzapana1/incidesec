package com.incidesec.backend.organizaciones.entidad;

import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Tabla configuracion_organizacion (1:1 con organizaciones). Solo se mapean las columnas que administra este modulo:
 * preferencias (JSONB; el MFA ya NO lo usa: ver factores_mfa y politicas_autenticacion) y modelo_riesgo_predeterminado_id NO se mapean, por lo que Hibernate
 * nunca las lee ni las escribe. updated_at lo mantiene el trigger de la BD. logo_ruta_privada nunca sale por la API.
 */
@Entity
@Table(name = "configuracion_organizacion")
public class ConfiguracionOrganizacion {

    public static final String COLOR_PRIMARIO_BASE = "#1769E0";
    public static final String COLOR_SECUNDARIO_BASE = "#0FB5CE";

    @Id
    @Column(name = "organizacion_id", nullable = false, updatable = false)
    private UUID organizacionId;

    @Column(name = "nombre_visible", length = 160)
    private String nombreVisible;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "color_primario", nullable = false, columnDefinition = "char(7)", length = 7)
    private String colorPrimario = COLOR_PRIMARIO_BASE;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "color_secundario", nullable = false, columnDefinition = "char(7)", length = 7)
    private String colorSecundario = COLOR_SECUNDARIO_BASE;

    @Column(name = "modo_interfaz", nullable = false, length = 8)
    private String modoInterfaz = "CLARO";

    @Column(name = "logo_ruta_privada", columnDefinition = "text")
    private String logoRutaPrivada;

    @Column(name = "logo_mime", length = 120)
    private String logoMime;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "logo_sha256", columnDefinition = "char(64)", length = 64)
    private String logoSha256;

    @Column(nullable = false, length = 15)
    private String idioma = "es-BO";

    @Column(name = "zona_horaria", nullable = false, length = 80)
    private String zonaHoraria = "America/La_Paz";

    @Column(name = "actualizada_por")
    private UUID actualizadaPor;

    protected ConfiguracionOrganizacion() {
    }

    public ConfiguracionOrganizacion(UUID organizacionId) {
        this.organizacionId = organizacionId;
    }

    public UUID getOrganizacionId() { return organizacionId; }
    public String getNombreVisible() { return nombreVisible; }
    public void setNombreVisible(String nombreVisible) { this.nombreVisible = nombreVisible; }
    public String getColorPrimario() { return colorPrimario; }
    public void setColorPrimario(String colorPrimario) { this.colorPrimario = colorPrimario; }
    public String getColorSecundario() { return colorSecundario; }
    public void setColorSecundario(String colorSecundario) { this.colorSecundario = colorSecundario; }
    public String getModoInterfaz() { return modoInterfaz; }
    public void setModoInterfaz(String modoInterfaz) { this.modoInterfaz = modoInterfaz; }
    public String getLogoRutaPrivada() { return logoRutaPrivada; }
    public String getLogoMime() { return logoMime; }
    public String getLogoSha256() { return logoSha256; }
    public String getIdioma() { return idioma; }
    public void setIdioma(String idioma) { this.idioma = idioma; }
    public String getZonaHoraria() { return zonaHoraria; }
    public void setZonaHoraria(String zonaHoraria) { this.zonaHoraria = zonaHoraria; }
    public UUID getActualizadaPor() { return actualizadaPor; }
    public void setActualizadaPor(UUID actualizadaPor) { this.actualizadaPor = actualizadaPor; }

    public boolean tieneLogo() {
        return logoRutaPrivada != null && logoSha256 != null && logoMime != null;
    }

    public void asignarLogo(String rutaRelativa, String mime, String sha256) {
        this.logoRutaPrivada = rutaRelativa;
        this.logoMime = mime;
        this.logoSha256 = sha256;
    }

    public void quitarLogo() {
        asignarLogo(null, null, null);
    }
}
