package com.incidesec.backend.organizaciones.servicio;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Almacenamiento PRIVADO de logotipos en el sistema de archivos, fuera del repositorio y de cualquier carpeta publica.
 * Directorio base solo por entorno (INCIDESEC_LOGO_DIR); vacio = subida deshabilitada (503). La ruta guardada en BD es
 * RELATIVA ("{organizacionId}/{uuid}.{ext}"), generada por el servidor; el cliente nunca aporta nombres ni rutas.
 * Cada lectura/borrado re-resuelve la ruta y exige que quede dentro de {base}/{organizacionId} (anti path traversal).
 */
@Component
public class LogoAlmacen {

    private static final Logger log = LoggerFactory.getLogger(LogoAlmacen.class);
    private static final Pattern RUTA = Pattern.compile("^[0-9a-f-]{36}/[0-9a-f-]{36}\\.(png|jpg|webp)$");

    private final Path base;

    public LogoAlmacen(@Value("${incidesec.organizacion.logo-directorio:}") String directorio) {
        this.base = directorio == null || directorio.isBlank() ? null : validarBase(directorio.trim());
    }

    /**
     * Fail-fast: la ruta debe ser ABSOLUTA (una relativa dependeria del directorio de trabajo y podria caer dentro del
     * repositorio o de recursos publicos). Que este fuera del repositorio y de carpetas publicas es responsabilidad de
     * quien despliega (backend/README.md); aqui solo se evita la configuracion ambigua.
     */
    static Path validarBase(String directorio) {
        Path p = Path.of(directorio);
        if (!p.isAbsolute()) {
            throw new IllegalStateException("incidesec.organizacion.logo-directorio debe ser una ruta absoluta");
        }
        return AlmacenPrivado.validarFueraDeRepositorioYPublico(p.normalize(), "incidesec.organizacion.logo-directorio");
    }

    public boolean configurado() {
        return base != null;
    }

    /** Escribe en un temporal del mismo directorio y mueve (atomico si el sistema lo permite). Devuelve la ruta relativa. */
    public String guardar(UUID organizacionId, byte[] datos, String extension) {
        Path dir = directorioDe(organizacionId);
        String relativa = organizacionId + "/" + UUID.randomUUID() + "." + extension;
        Path destino = resolver(organizacionId, relativa);
        Path temporal = null;
        try {
            Files.createDirectories(dir);
            temporal = Files.createTempFile(dir, ".tmp-", ".part");
            Files.write(temporal, datos);
            try {
                Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporal, destino);
            }
            return relativa;
        } catch (IOException e) {
            log.error("LOGO_ESCRITURA_FALLIDA org={} causa={}", organizacionId, e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "No se pudo guardar el logotipo.");
        } finally {
            if (temporal != null) {
                try {
                    Files.deleteIfExists(temporal);
                } catch (IOException ignorada) {
                    // el temporal ya no existe tras el movimiento; si falla el borrado queda un .part privado sin referencias
                }
            }
        }
    }

    /** Lee el archivo; null si no existe. Nunca expone la ruta en el error. */
    public byte[] leer(UUID organizacionId, String relativa) {
        try {
            return Files.readAllBytes(resolver(organizacionId, relativa));
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            log.error("LOGO_LECTURA_FALLIDA org={} causa={}", organizacionId, e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "El logotipo no esta disponible.");
        }
    }

    /** Borrado de mejor esfuerzo: una huerfana privada es preferible a perder el estado consistente en BD. */
    public void borrar(UUID organizacionId, String relativa) {
        if (base == null || relativa == null) return;
        try {
            Files.deleteIfExists(resolver(organizacionId, relativa));
        } catch (IOException | ApiException e) {
            log.warn("LOGO_BORRADO_FALLIDO org={} causa={}", organizacionId, e.getClass().getSimpleName());
        }
    }

    private Path directorioDe(UUID organizacionId) {
        exigirConfigurado();
        return base.resolve(organizacionId.toString()).normalize();
    }

    private Path resolver(UUID organizacionId, String relativa) {
        exigirConfigurado();
        if (relativa == null || !RUTA.matcher(relativa).matches() || !relativa.startsWith(organizacionId + "/")) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "El logotipo no esta disponible.");
        }
        Path p = base.resolve(relativa).normalize();
        if (!p.startsWith(directorioDe(organizacionId))) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "El logotipo no esta disponible.");
        }
        return p;
    }

    private void exigirConfigurado() {
        if (base == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ALMACENAMIENTO_NO_CONFIGURADO",
                    "El almacenamiento de logotipos no esta configurado.");
        }
    }
}
