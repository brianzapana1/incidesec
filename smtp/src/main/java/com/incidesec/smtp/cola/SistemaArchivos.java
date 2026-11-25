package com.incidesec.smtp.cola;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.Locale;

/**
 * Las cinco operaciones de disco de las que depende la durabilidad de la cola. Existe como interfaz para que las
 * pruebas inyecten fallos en un paso concreto; en producción solo se usa {@link #REAL}.
 */
public interface SistemaArchivos {

    /** Crea un archivo nuevo (falla si ya existe, también si es un enlace) solo para escritura; 0600 en POSIX. */
    FileChannel crear(Path archivo) throws IOException;

    /** Lleva al almacenamiento el contenido y los metadatos del archivo ({@code fsync}). */
    void forzar(FileChannel canal) throws IOException;

    /** Renombrado atómico dentro del mismo sistema de archivos; nunca reemplaza un destino existente. */
    void mover(Path origen, Path destino) throws IOException;

    /**
     * Renombrado atómico que SÍ sustituye un destino existente (F5: nueva versión de un estado o de una caché).
     * rename(2) en POSIX; MoveFileEx con reemplazo en Windows. Quien lee ve el archivo viejo o el nuevo, nunca uno a medias.
     */
    default void reemplazar(Path origen, Path destino) throws IOException {
        Files.move(origen, destino, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Lleva al almacenamiento las entradas del directorio (nombres creados, renombrados o borrados). */
    void sincronizarDirectorio(Path directorio) throws IOException;

    /** Octetos disponibles para este proceso en el sistema de archivos de {@code directorio}. */
    long espacioUtil(Path directorio) throws IOException;

    /** {@code false} si {@link #sincronizarDirectorio} no puede hacer nada en esta plataforma. */
    boolean sincronizaDirectorios();

    SistemaArchivos REAL = new Real();

    /** Implementación sobre {@code java.nio.file}. */
    final class Real implements SistemaArchivos {

        private static final boolean POSIX = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
        /**
         * Windows no permite abrir un directorio como {@link FileChannel}, así que Java no puede hacer {@code fsync}
         * de un directorio allí. NTFS registra los renombrados en su diario, pero esa garantía no se comprueba aquí.
         */
        private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

        private Real() {
        }

        static FileAttribute<?>[] permisos(String rwx) {
            return POSIX ? new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(rwx))}
                    : new FileAttribute<?>[0];
        }

        @Override
        public FileChannel crear(Path archivo) throws IOException {
            // CREATE_NEW = O_CREAT|O_EXCL: no sigue un enlace simbólico ya existente en ese nombre, falla.
            return FileChannel.open(archivo, EnumSet.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                    permisos("rw-------"));
        }

        @Override
        public void forzar(FileChannel canal) throws IOException {
            canal.force(true);
        }

        @Override
        public void mover(Path origen, Path destino) throws IOException {
            // rename(2) reemplaza el destino en silencio: se comprueba antes. Un solo proceso usa la cola (cerrojo).
            if (Files.exists(destino, LinkOption.NOFOLLOW_LINKS)) {
                throw new FileAlreadyExistsException(destino.getFileName().toString());
            }
            Files.move(origen, destino, StandardCopyOption.ATOMIC_MOVE);
        }

        @Override
        public void sincronizarDirectorio(Path directorio) throws IOException {
            if (WINDOWS) {
                return;
            }
            try (FileChannel canal = FileChannel.open(directorio, StandardOpenOption.READ)) {
                canal.force(true);
            }
        }

        @Override
        public long espacioUtil(Path directorio) throws IOException {
            return Files.getFileStore(directorio).getUsableSpace();
        }

        @Override
        public boolean sincronizaDirectorios() {
            return !WINDOWS;
        }
    }
}
