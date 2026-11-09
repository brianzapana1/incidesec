package com.incidesec.backend.evidencias.servicio;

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

import com.incidesec.backend.organizaciones.servicio.AlmacenPrivado;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Almacenamiento PRIVADO de evidencias de incidentes, en un directorio propio (INCIDESEC_EVIDENCIAS_DIR) distinto del de
 * los logotipos. Ruta relativa generada por el servidor: "{organizacionId}/{incidenteId}/{uuid}.dat" (sin extension del
 * cliente). Cada lectura/borrado re-resuelve la ruta y exige que pertenezca a la organizacion e incidente indicados.
 * Vacio = carga deshabilitada (503).
 */
@Component
public class EvidenciaAlmacen {

    private static final Logger log = LoggerFactory.getLogger(EvidenciaAlmacen.class);
    private static final Pattern RUTA = Pattern.compile("^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\\.dat$");

    private final Path base;

    public EvidenciaAlmacen(@Value("${incidesec.evidencias.directorio:}") String directorio) {
        this.base = directorio == null || directorio.isBlank() ? null : validarBase(directorio.trim());
    }

    static Path validarBase(String directorio) {
        Path p = Path.of(directorio);
        if (!p.isAbsolute()) throw new IllegalStateException("incidesec.evidencias.directorio debe ser una ruta absoluta");
        return AlmacenPrivado.validarFueraDeRepositorioYPublico(p.normalize(), "incidesec.evidencias.directorio");
    }

    public boolean configurado() {
        return base != null;
    }

    public String guardar(UUID organizacionId, UUID incidenteId, byte[] datos) {
        String relativa = organizacionId + "/" + incidenteId + "/" + UUID.randomUUID() + ".dat";
        Path destino = resolver(organizacionId, incidenteId, relativa);
        Path temporal = null;
        try {
            Files.createDirectories(destino.getParent());
            temporal = Files.createTempFile(destino.getParent(), ".tmp-", ".part");
            Files.write(temporal, datos);
            try {
                Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporal, destino);
            }
            return relativa;
        } catch (IOException e) {
            log.error("EVIDENCIA_ESCRITURA_FALLIDA org={} causa={}", organizacionId, e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "No se pudo guardar la evidencia.");
        } finally {
            if (temporal != null) {
                try {
                    Files.deleteIfExists(temporal);
                } catch (IOException ignorada) {
                    // sin referencias: queda a lo sumo un .part privado
                }
            }
        }
    }

    /** null si el archivo no existe; otro error de E/S es un 500 (no se disfraza de "no encontrado"). */
    public byte[] leer(UUID organizacionId, UUID incidenteId, String relativa, long maxBytes) {
        try {
            Path p = resolver(organizacionId, incidenteId, relativa);
            if (Files.size(p) > maxBytes) { // nunca se carga en memoria un archivo mayor que el tope (disco manipulado)
                log.error("EVIDENCIA_TAMANO_EXCESIVO org={}", organizacionId);
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "La evidencia no esta disponible.");
            }
            return Files.readAllBytes(p);
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            log.error("EVIDENCIA_LECTURA_FALLIDA org={} causa={}", organizacionId, e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "La evidencia no esta disponible.");
        }
    }

    public void borrar(UUID organizacionId, UUID incidenteId, String relativa) {
        if (base == null || relativa == null) return;
        try {
            Files.deleteIfExists(resolver(organizacionId, incidenteId, relativa));
        } catch (IOException | ApiException e) {
            log.warn("EVIDENCIA_BORRADO_FALLIDO org={} causa={}", organizacionId, e.getClass().getSimpleName());
        }
    }

    private Path resolver(UUID organizacionId, UUID incidenteId, String relativa) {
        if (base == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ALMACENAMIENTO_NO_CONFIGURADO",
                    "El almacenamiento de evidencias no esta configurado.");
        }
        String prefijo = organizacionId + "/" + incidenteId + "/";
        if (relativa == null || !RUTA.matcher(relativa).matches() || !relativa.startsWith(prefijo)) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "La evidencia no esta disponible.");
        }
        Path p = base.resolve(relativa).normalize();
        if (!p.startsWith(base.resolve(organizacionId.toString()).resolve(incidenteId.toString()).normalize())) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ALMACENAMIENTO_FALLIDO", "La evidencia no esta disponible.");
        }
        return p;
    }
}
