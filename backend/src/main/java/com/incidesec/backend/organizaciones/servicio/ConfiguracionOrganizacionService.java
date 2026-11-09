package com.incidesec.backend.organizaciones.servicio;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.incidesec.backend.organizaciones.entidad.ConfiguracionOrganizacion;
import com.incidesec.backend.organizaciones.repositorio.ConfiguracionOrganizacionRepository;
import com.incidesec.backend.organizaciones.web.dto.OrganizacionDtos.ActualizarConfiguracionRequest;
import com.incidesec.backend.organizaciones.web.dto.OrganizacionDtos.ConfiguracionResponse;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Configuracion de identidad de la organizacion. La organizacion SIEMPRE sale del principal autenticado (la clave primaria
 * de la tabla es la organizacion: no hay forma de leer ni escribir la de otra). Sin fila, se devuelven los valores de la
 * plataforma con personalizada=false. Cada cambio guarda actualizada_por y escribe un evento de auditoria atomico.
 */
@Service
public class ConfiguracionOrganizacionService {

    private static final Logger log = LoggerFactory.getLogger(ConfiguracionOrganizacionService.class);

    public record Logo(byte[] bytes, String mime, String sha256) {
    }

    private final ConfiguracionOrganizacionRepository repo;
    private final OrganizacionRepository organizaciones;
    private final AuditoriaService auditoria;
    private final LogoAlmacen almacen;

    public ConfiguracionOrganizacionService(ConfiguracionOrganizacionRepository repo, OrganizacionRepository organizaciones,
            AuditoriaService auditoria, LogoAlmacen almacen) {
        this.repo = repo;
        this.organizaciones = organizaciones;
        this.auditoria = auditoria;
        this.almacen = almacen;
    }

    @Transactional(readOnly = true)
    public ConfiguracionResponse obtener(UsuarioAutenticado actor) {
        UUID org = actor.organizacionId();
        return respuesta(org, repo.findById(org).orElse(null));
    }

    @Transactional
    public ConfiguracionResponse actualizar(UsuarioAutenticado actor, ActualizarConfiguracionRequest req) {
        UUID org = actor.organizacionId();
        String nombre = normalizarNombre(req.nombreVisible());
        organizaciones.bloquear(org); // serializa escrituras de la organizacion (primer PUT, reemplazos de logo, diff de auditoria)
        String zona = req.zonaHoraria().trim();
        if (!ZoneId.getAvailableZoneIds().contains(zona)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Solicitud invalida. Campos: zonaHoraria.");
        }
        try {
            ZoneId.of(zona);
        } catch (DateTimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Solicitud invalida. Campos: zonaHoraria.");
        }
        ConfiguracionOrganizacion c = repo.findById(org).orElse(null);
        boolean nueva = c == null;
        if (nueva) c = new ConfiguracionOrganizacion(org);

        List<String> cambios = new ArrayList<>();
        String primario = req.colorPrimario().toUpperCase();
        String secundario = req.colorSecundario().toUpperCase();
        if (!Objects.equals(c.getNombreVisible(), nombre)) { c.setNombreVisible(nombre); cambios.add("nombreVisible"); }
        if (!c.getColorPrimario().equalsIgnoreCase(primario)) { c.setColorPrimario(primario); cambios.add("colorPrimario"); }
        if (!c.getColorSecundario().equalsIgnoreCase(secundario)) { c.setColorSecundario(secundario); cambios.add("colorSecundario"); }
        if (!c.getModoInterfaz().equals(req.modoInterfaz())) { c.setModoInterfaz(req.modoInterfaz()); cambios.add("modoInterfaz"); }
        if (!c.getIdioma().equals(req.idioma())) { c.setIdioma(req.idioma()); cambios.add("idioma"); }
        if (!c.getZonaHoraria().equals(zona)) { c.setZonaHoraria(zona); cambios.add("zonaHoraria"); }

        if (nueva || !cambios.isEmpty()) {
            c.setActualizadaPor(actor.usuarioId());
            c = repo.saveAndFlush(c);
            auditoria.registrarAtomico(org, actor.usuarioId(), "CONFIGURACION_ORGANIZACION_ACTUALIZADA", "configuracion_organizacion", org,
                    "campos:" + (cambios.isEmpty() ? "ninguno" : String.join(",", cambios)) + (nueva ? ",creada" : ""));
        }
        return respuesta(org, c);
    }

    /** Valida por contenido, guarda en almacenamiento privado y actualiza la fila; el archivo previo se borra tras confirmar. */
    @Transactional
    public ConfiguracionResponse subirLogo(UsuarioAutenticado actor, byte[] datos) {
        UUID org = actor.organizacionId();
        if (!almacen.configurado()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ALMACENAMIENTO_NO_CONFIGURADO",
                    "El almacenamiento de logotipos no esta configurado.");
        }
        LogoValidador.Imagen original = LogoValidador.analizar(datos);
        // Se guarda (y se hashea) el archivo SANEADO, sin EXIF ni datos anexos; se vuelve a analizar el resultado.
        datos = LogoSanitizador.sanear(datos, original);
        LogoValidador.Imagen imagen = LogoValidador.analizar(datos);
        organizaciones.bloquear(org);
        ConfiguracionOrganizacion c = repo.findById(org).orElseGet(() -> new ConfiguracionOrganizacion(org));
        String anterior = c.getLogoRutaPrivada();
        String ruta = almacen.guardar(org, datos, imagen.extension());
        alTerminarTransaccion(fin -> {
            if (fin == TransactionSynchronization.STATUS_COMMITTED) almacen.borrar(org, anterior);
            else if (fin == TransactionSynchronization.STATUS_ROLLED_BACK) almacen.borrar(org, ruta); // no dejar huerfano el archivo nuevo
        });
        c.asignarLogo(ruta, imagen.mime(), sha256(datos));
        c.setActualizadaPor(actor.usuarioId());
        c = repo.saveAndFlush(c);
        auditoria.registrarAtomico(org, actor.usuarioId(), "LOGO_ORGANIZACION_ACTUALIZADO", "configuracion_organizacion", org,
                "tipo:" + imagen.extension() + ",bytes:" + datos.length);
        return respuesta(org, c);
    }

    @Transactional
    public ConfiguracionResponse quitarLogo(UsuarioAutenticado actor) {
        UUID org = actor.organizacionId();
        organizaciones.bloquear(org);
        ConfiguracionOrganizacion c = repo.findById(org).orElse(null);
        if (c == null || !c.tieneLogo()) return respuesta(org, c);
        String anterior = c.getLogoRutaPrivada();
        c.quitarLogo();
        c.setActualizadaPor(actor.usuarioId());
        c = repo.saveAndFlush(c);
        alTerminarTransaccion(fin -> {
            if (fin == TransactionSynchronization.STATUS_COMMITTED) almacen.borrar(org, anterior);
        });
        auditoria.registrarAtomico(org, actor.usuarioId(), "LOGO_ORGANIZACION_RETIRADO", "configuracion_organizacion", org, null);
        return respuesta(org, c);
    }

    /** Bytes del logotipo de la organizacion del actor, verificando integridad (SHA-256) y tipo en lista blanca. */
    @Transactional(readOnly = true)
    public Logo leerLogo(UsuarioAutenticado actor) {
        UUID org = actor.organizacionId();
        ConfiguracionOrganizacion c = repo.findById(org).orElse(null);
        if (c == null || !c.tieneLogo()) throw ApiException.noEncontrado("Logotipo");
        byte[] datos = almacen.leer(org, c.getLogoRutaPrivada());
        if (datos == null) throw ApiException.noEncontrado("Logotipo");
        String mime = c.getLogoMime();
        if (!List.of("image/png", "image/jpeg", "image/webp").contains(mime) || !sha256(datos).equalsIgnoreCase(c.getLogoSha256())) {
            log.error("LOGO_INTEGRIDAD_FALLIDA org={}", org);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "LOGO_NO_DISPONIBLE", "El logotipo no esta disponible.");
        }
        return new Logo(datos, mime, c.getLogoSha256().toLowerCase());
    }

    private ConfiguracionResponse respuesta(UUID org, ConfiguracionOrganizacion c) {
        if (c == null) {
            String nombre = organizaciones.findByIdAndDeletedAtIsNull(org).map(o -> o.getNombre()).orElse("");
            return new ConfiguracionResponse(nombre, ConfiguracionOrganizacion.COLOR_PRIMARIO_BASE, ConfiguracionOrganizacion.COLOR_SECUNDARIO_BASE,
                    "CLARO", "es-BO", "America/La_Paz", false, null, false);
        }
        String nombre = c.getNombreVisible() != null ? c.getNombreVisible()
                : organizaciones.findByIdAndDeletedAtIsNull(org).map(o -> o.getNombre()).orElse("");
        return new ConfiguracionResponse(nombre, c.getColorPrimario(), c.getColorSecundario(), c.getModoInterfaz(), c.getIdioma(),
                c.getZonaHoraria(), c.tieneLogo(), c.tieneLogo() ? c.getLogoSha256().toLowerCase() : null, true);
    }

    private static String normalizarNombre(String n) {
        if (n == null || n.isBlank()) return null;
        // Se revisa el texto original: trim() tambien quita caracteres de control en los extremos y los ocultaria.
        // Tambien se rechazan caracteres de formato invisibles/bidireccionales (U+200B, U+202E...) y separadores de linea/parrafo.
        if (n.chars().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Solicitud invalida. Campos: nombreVisible.");
        }
        return n.trim();
    }

    static String sha256(byte[] datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void alTerminarTransaccion(java.util.function.IntConsumer accion) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int estado) {
                accion.accept(estado);
            }
        });
    }
}
