package com.incidesec.backend.organizaciones.servicio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/** Comprobaciones comunes de los directorios de almacenamiento privado (logotipos y evidencias). Solo arranque, sin I/O de datos. */
public final class AlmacenPrivado {

    private static final Set<String> CARPETAS_PUBLICAS = Set.of("static", "public", "webapp", "www", "wwwroot", "htdocs", "html", "resources");

    private AlmacenPrivado() {
    }

    /**
     * Fail-fast al arrancar: la ruta (ya absoluta y normalizada) no puede quedar dentro del repositorio git en el que se ejecuta
     * la aplicacion ni bajo carpetas tipicamente publicas, y si existe debe ser un directorio. Que el sistema operativo la
     * proteja (permisos del usuario del servicio) es responsabilidad del despliegue.
     */
    public static Path validarFueraDeRepositorioYPublico(Path base, String propiedad) {
        Path raiz = raizGit(Path.of("").toAbsolutePath().normalize());
        if (raiz != null && base.startsWith(raiz)) {
            throw new IllegalStateException(propiedad + " no puede estar dentro del repositorio");
        }
        for (Path parte : base) {
            if (CARPETAS_PUBLICAS.contains(parte.toString().toLowerCase())) {
                throw new IllegalStateException(propiedad + " no puede estar bajo una carpeta publica (" + parte + ")");
            }
        }
        if (Files.exists(base) && !Files.isDirectory(base)) {
            throw new IllegalStateException(propiedad + " debe ser un directorio");
        }
        return base;
    }

    private static Path raizGit(Path desde) {
        for (Path p = desde; p != null; p = p.getParent()) {
            if (Files.exists(p.resolve(".git"))) return p;
        }
        return null;
    }
}
