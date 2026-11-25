package com.incidesec.smtp.cola;

import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Cola durable en archivos (F2, DP-SMTP-03 autorizado el 2026-11-25). Disposición bajo el directorio configurado:
 * <pre>
 *   cola.lock                   cerrojo: un solo proceso usa la cola
 *   tmp/&lt;id&gt;.eml, .properties  recepción en curso; nunca está aceptado; se borra al arrancar
 *   mensajes/&lt;id&gt;.eml          contenido tal como se recibió (sin dot-stuffing); inmutable
 *   estado/&lt;id&gt;.properties     {@link Metadatos}; su publicación es el PUNTO DE ACEPTACIÓN
 *   corruptos/                  pares inconsistentes detectados al arrancar (nunca se borran)
 *   huerfanos/                  contenidos sin estado: nunca recibieron 250 (se conservan para revisión)
 * </pre>
 * Orden de compromiso de {@link Borrador#confirmar}: escribir y {@code fsync} del contenido y del estado en {@code tmp/};
 * renombrar el contenido a {@code mensajes/} y {@code fsync} del directorio; renombrar el estado a {@code estado/} y
 * {@code fsync} del directorio; solo entonces {@code 250}. Así un estado publicado siempre tiene su contenido completo.
 */
public final class ColaDurable implements Aceptacion, AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ColaDurable.class.getName());
    static final String TMP = "tmp";
    static final String MENSAJES = "mensajes";
    static final String ESTADO = "estado";
    static final String CORRUPTOS = "corruptos";
    static final String HUERFANOS = "huerfanos";
    static final String EXT_CUERPO = ".eml";
    static final String EXT_ESTADO = ".properties";
    static final String CERROJO = "cola.lock";
    private static final int BUFER = 64 * 1024;

    /**
     * @param maxMensajes       mensajes aceptados como máximo (más los que están en recepción)
     * @param maxOctetos        octetos guardados como máximo, contando una reserva de {@code maxOctetosMensaje} por recepción
     * @param minLibre          espacio libre que se deja siempre en el sistema de archivos
     * @param maxOctetosMensaje tamaño máximo de un mensaje (el de SIZE)
     */
    public record Limites(int maxMensajes, long maxOctetos, long minLibre, int maxOctetosMensaje) {
    }

    /** Resultado de la recuperación al abrir la cola. */
    public record Recuperacion(int validos, int temporalesBorrados, int corruptos, int huerfanos, int ignorados) {
    }

    /**
     * Resultado de clasificar un mensaje válido antes de aceptarlo (F4).
     *
     * @param estado    estado con el que se acepta; {@code null} si se rechaza
     * @param rechazo   respuesta SMTP completa (4xx o 5xx) si NO se acepta; {@code null} si se acepta
     * @param atributos atributos {@code analisis.*} y {@code decision.*} para el estado
     */
    public record Clasificacion(EstadoMensaje estado, String rechazo, Map<String, String> atributos) {
        public Clasificacion {
            if ((estado == null) == (rechazo == null)) {
                throw new IllegalArgumentException("o se acepta con un estado o se rechaza con una respuesta");
            }
            if (rechazo != null && !(rechazo.startsWith("4") || rechazo.startsWith("5"))) {
                throw new IllegalArgumentException("un rechazo debe ser 4xx o 5xx");
            }
            atributos = Map.copyOf(atributos);
        }
    }

    /**
     * Decide, con el contenido ya en disco ({@code tmp/<id>.eml}, forzado y cerrado), si se acepta y con qué estado.
     * Se ejecuta ANTES del punto de aceptación: un rechazo no deja rastro.
     */
    @FunctionalInterface
    public interface Clasificador {
        Clasificacion clasificar(Path contenido, Sobre sobre) throws IOException;

        /** F7: con la IP real del cliente (SPF). Por defecto la ignora. */
        default Clasificacion clasificar(Path contenido, Sobre sobre, String ipCliente) throws IOException {
            return clasificar(contenido, sobre);
        }

        /** F2: acepta todo mensaje válido con estado ACEPTADO, sin análisis. */
        Clasificador SIN_ANALISIS = (contenido, sobre) -> new Clasificacion(EstadoMensaje.ACEPTADO, null, Map.of());
    }

    private final Path base;
    private final Path tmp;
    private final Path mensajes;
    private final Path estado;
    private final Path corruptos;
    private final Path huerfanos;
    private final Limites limites;
    private final SistemaArchivos fs;
    private final Clasificador clasificador;
    private final IdCola ids = new IdCola();
    private final FileChannel canalCerrojo;
    private final FileLock cerrojo;
    private final Set<String> enCurso = new HashSet<>();
    private final Recuperacion recuperacion;
    private int aceptados;
    private long octetos;
    private boolean cerrada;

    private ColaDurable(Path base, Limites limites, SistemaArchivos fs, Clasificador clasificador, FileChannel canalCerrojo,
                        FileLock cerrojo) throws IOException {
        this.clasificador = clasificador;
        this.base = base;
        this.tmp = base.resolve(TMP);
        this.mensajes = base.resolve(MENSAJES);
        this.estado = base.resolve(ESTADO);
        this.corruptos = base.resolve(CORRUPTOS);
        this.huerfanos = base.resolve(HUERFANOS);
        this.limites = limites;
        this.fs = fs;
        this.canalCerrojo = canalCerrojo;
        this.cerrojo = cerrojo;
        this.recuperacion = recuperar();
    }

    /**
     * Crea la estructura si falta, toma el cerrojo y recupera el estado tras cualquier interrupción anterior.
     *
     * @throws IOException si la estructura es insegura (enlaces simbólicos), otro proceso usa la cola o falla el disco
     */
    public static ColaDurable abrir(Path directorio, Limites limites, SistemaArchivos fs) throws IOException {
        return abrir(directorio, limites, fs, Clasificador.SIN_ANALISIS);
    }

    /** Como {@link #abrir(Path, Limites, SistemaArchivos)}, con un clasificador que decide antes de aceptar (F4). */
    public static ColaDurable abrir(Path directorio, Limites limites, SistemaArchivos fs, Clasificador clasificador)
            throws IOException {
        Files.createDirectories(directorio, SistemaArchivos.Real.permisos("rwx------"));
        Path base = directorio.toRealPath();
        restringir(base);
        for (String nombre : List.of(TMP, MENSAJES, ESTADO, CORRUPTOS, HUERFANOS)) {
            Path d = base.resolve(nombre);
            if (Files.isSymbolicLink(d)) {
                throw new IOException("la cola contiene un enlace simbolico: " + nombre);
            }
            if (!Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectory(d, SistemaArchivos.Real.permisos("rwx------"));
            }
            if (!Files.isDirectory(d, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("la cola contiene un archivo donde se esperaba un directorio: " + nombre);
            }
            restringir(d);
        }
        FileChannel canal = FileChannel.open(base.resolve(CERROJO),
                Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS),
                SistemaArchivos.Real.permisos("rw-------"));
        FileLock lock;
        try {
            lock = canal.tryLock();
        } catch (OverlappingFileLockException e) {
            lock = null; // la misma JVM ya la tiene abierta
        }
        if (lock == null) {
            canal.close();
            throw new IOException("la cola ya la usa otro proceso o instancia");
        }
        try {
            return new ColaDurable(base, limites, fs, clasificador, canal, lock);
        } catch (IOException | RuntimeException e) {
            canal.close(); // libera también el cerrojo
            throw e;
        }
    }

    private static void restringir(Path d) throws IOException {
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(d, PosixFilePermissions.fromString("rwx------"));
        }
    }

    /**
     * Recuperación al arrancar. Nunca borra un mensaje que pudo recibir 250: solo borra {@code tmp/} (jamás aceptado)
     * y aparta a {@code corruptos/} o {@code huerfanos/} lo que no se puede verificar.
     */
    private Recuperacion recuperar() throws IOException {
        int temporales = 0;
        int ignorados = 0;
        // NUEVO-06: un archivo que no se puede borrar o apartar ya no impide arrancar: se avisa, se cuenta como ignorado
        // y queda donde estaba (nunca se toma como aceptado, porque verificar() lo vuelve a comprobar).
        for (Path p : listar(tmp)) {
            if (Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(p)) {
                try {
                    Files.delete(p);
                    temporales++;
                } catch (IOException e) {
                    LOG.warning("cola: no se pudo borrar un temporal (" + e.getClass().getSimpleName() + ")");
                    ignorados++;
                }
            } else {
                ignorados++;
            }
        }
        Set<String> conEstado = new HashSet<>();
        List<String> malos = new ArrayList<>();
        int validos = 0;
        for (Path p : listar(estado)) {
            String id = idDe(p, EXT_ESTADO);
            if (id == null) {
                ignorados++;
                continue;
            }
            conEstado.add(id);
            long tamano = verificar(id);
            if (tamano < 0) {
                malos.add(id);
            } else {
                validos++;
                aceptados++;
                octetos += tamano;
            }
        }
        for (String id : malos) {
            if (!apartarSilencioso(id, corruptos)) {
                ignorados++;
            }
        }
        int huerfanosMovidos = 0;
        for (Path p : listar(mensajes)) {
            String id = idDe(p, EXT_CUERPO);
            if (id == null) {
                ignorados++;
            } else if (!conEstado.contains(id)) {
                if (apartarSilencioso(id, huerfanos)) {
                    huerfanosMovidos++;
                } else {
                    ignorados++;
                }
            }
        }
        octetos += tamanoDe(corruptos) + tamanoDe(huerfanos);
        for (Path d : List.of(tmp, mensajes, estado, corruptos, huerfanos)) {
            fs.sincronizarDirectorio(d);
        }
        Recuperacion r = new Recuperacion(validos, temporales, malos.size(), huerfanosMovidos, ignorados);
        LOG.info("cola: recuperacion validos=" + r.validos() + " temporales_borrados=" + r.temporalesBorrados()
                + " corruptos=" + r.corruptos() + " huerfanos=" + r.huerfanos() + " ignorados=" + r.ignorados());
        if (r.corruptos() > 0 || r.huerfanos() > 0 || r.ignorados() > 0) {
            LOG.warning("cola: hay archivos apartados o desconocidos; revisarlos a mano (nunca se borran solos)");
        }
        if (!fs.sincronizaDirectorios()) {
            LOG.warning("cola: esta plataforma no permite sincronizar directorios desde Java; la durabilidad del "
                    + "renombrado no queda garantizada por el programa (solo laboratorio)");
        }
        return r;
    }

    /** @return el tamaño del contenido si el par estado/contenido es coherente; -1 si no lo es */
    private long verificar(String id) {
        Path e = estado.resolve(id + EXT_ESTADO);
        Path c = mensajes.resolve(id + EXT_CUERPO);
        try {
            if (!Files.isRegularFile(e, LinkOption.NOFOLLOW_LINKS) || !Files.isRegularFile(c, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(e) > Metadatos.MAX_OCTETOS_ARCHIVO) {
                return -1;
            }
            Metadatos md = Metadatos.leer(Files.readAllBytes(e), id, limites.maxOctetosMensaje());
            long tamano = Files.size(c);
            if (tamano != md.octetos() || !md.sha256().equals(sha256(c))) {
                return -1;
            }
            return tamano;
        } catch (IOException ex) {
            return -1;
        }
    }

    private boolean apartarSilencioso(String id, Path destino) {
        try {
            apartar(id, destino);
            return true;
        } catch (IOException e) {
            LOG.warning("cola: no se pudo apartar " + id + " (" + e.getClass().getSimpleName() + "); queda sin aceptar");
            return false;
        }
    }

    private void apartar(String id, Path destino) throws IOException {
        for (Path origen : List.of(estado.resolve(id + EXT_ESTADO), mensajes.resolve(id + EXT_CUERPO))) {
            if (Files.exists(origen, LinkOption.NOFOLLOW_LINKS)) {
                Path d = destino.resolve(origen.getFileName().toString());
                if (Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
                    d = destino.resolve(origen.getFileName() + "." + System.nanoTime());
                }
                fs.mover(origen, d);
            }
        }
        LOG.warning("cola: mensaje " + id + " apartado a " + destino.getFileName() + "/");
    }

    private static List<Path> listar(Path d) throws IOException {
        List<Path> r = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            ds.forEach(r::add);
        }
        return r;
    }

    /** El identificador si el nombre es exactamente {@code <id><extension>}; {@code null} en otro caso. */
    private static String idDe(Path p, String extension) {
        String n = p.getFileName().toString();
        if (!n.endsWith(extension)) {
            return null;
        }
        String id = n.substring(0, n.length() - extension.length());
        return IdCola.valido(id) ? id : null;
    }

    private static long tamanoDe(Path d) throws IOException {
        long t = 0;
        for (Path p : listar(d)) {
            if (Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
                t += Files.size(p);
            }
        }
        return t;
    }

    static String sha256(Path archivo) throws IOException {
        MessageDigest md = digest();
        try (InputStream in = Files.newInputStream(archivo, LinkOption.NOFOLLOW_LINKS)) {
            byte[] b = new byte[BUFER];
            for (int n; (n = in.read(b)) > 0; ) {
                md.update(b, 0, n);
            }
        }
        return HexFormat.of().formatHex(md.digest());
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("el JDK no ofrece SHA-256", e);
        }
    }

    @Override
    public Borrador abrir(Sobre sobre, String sesion, String ipCliente) throws IOException {
        String id;
        synchronized (this) {
            if (cerrada) {
                throw new IOException("cola cerrada");
            }
            if (aceptados + enCurso.size() >= limites.maxMensajes()) {
                throw new SinEspacio("maximo de mensajes en cola");
            }
            if (octetos + (long) (enCurso.size() + 1) * limites.maxOctetosMensaje() > limites.maxOctetos()) {
                throw new SinEspacio("cuota de octetos de la cola");
            }
            // NUEVO-05: el disco debe tener sitio para TODAS las recepciones en curso más esta, no solo para una.
            // Conservador: lo ya escrito por las recepciones en curso se descuenta dos veces.
            if (fs.espacioUtil(base) < limites.minLibre() + (long) (enCurso.size() + 1) * limites.maxOctetosMensaje()) {
                throw new SinEspacio("espacio libre insuficiente en el disco");
            }
            do {
                id = ids.nuevo();
            } while (enCurso.contains(id) || existe(id));
            enCurso.add(id);
        }
        try {
            return new BorradorDurable(id, sobre, sesion, ipCliente);
        } catch (IOException | RuntimeException e) {
            liberar(id);
            throw e;
        }
    }

    private boolean existe(String id) {
        for (Path p : List.of(tmp.resolve(id + EXT_CUERPO), tmp.resolve(id + EXT_ESTADO), mensajes.resolve(id + EXT_CUERPO),
                estado.resolve(id + EXT_ESTADO), corruptos.resolve(id + EXT_CUERPO), corruptos.resolve(id + EXT_ESTADO),
                huerfanos.resolve(id + EXT_CUERPO))) {
            if (Files.exists(p, LinkOption.NOFOLLOW_LINKS)) {
                return true;
            }
        }
        return false;
    }

    private synchronized void liberar(String id) {
        enCurso.remove(id);
    }

    public Recuperacion recuperacion() {
        return recuperacion;
    }

    public synchronized int aceptados() {
        return aceptados;
    }

    public synchronized long octetos() {
        return octetos;
    }

    public synchronized int enCurso() {
        return enCurso.size();
    }

    public Path directorio() {
        return base;
    }

    public SistemaArchivos sistemaArchivos() {
        return fs;
    }

    /** Recibe los mensajes NO aceptados por la política (F5: evento de rechazo); nunca altera la respuesta SMTP. */
    @FunctionalInterface
    public interface ObservadorRechazos {
        void rechazado(Sobre sobre, String sesion, String ipCliente, String respuesta, Map<String, String> atributos);
    }

    private volatile ObservadorRechazos observador;

    public void observarRechazos(ObservadorRechazos o) {
        this.observador = o;
    }

    /** Identificadores con estado publicado, ordenados (los más antiguos no tienen prioridad: el id es aleatorio). */
    public List<String> identificadores() throws IOException {
        List<String> r = new ArrayList<>();
        for (Path p : listar(estado)) {
            String id = idDe(p, EXT_ESTADO);
            if (id != null) {
                r.add(id);
            }
        }
        r.sort(null);
        return r;
    }

    /** Estado del mensaje {@code id}; vacío si no existe (o no es un identificador válido). */
    public java.util.Optional<Metadatos> leer(String id) throws IOException {
        if (!IdCola.valido(id)) {
            return java.util.Optional.empty();
        }
        Path e = estado.resolve(id + EXT_ESTADO);
        if (!Files.isRegularFile(e, LinkOption.NOFOLLOW_LINKS)) {
            return java.util.Optional.empty();
        }
        if (Files.size(e) > Metadatos.MAX_OCTETOS_ARCHIVO) {
            throw new IOException("estado demasiado grande");
        }
        return java.util.Optional.of(Metadatos.leer(Files.readAllBytes(e), id, limites.maxOctetosMensaje()));
    }

    /** Contenido inmutable del mensaje {@code id} tal como se recibió (para F5 contenido bajo demanda y F6). */
    public Path contenido(String id) {
        if (!IdCola.valido(id)) {
            throw new IllegalArgumentException("identificador de cola invalido");
        }
        return mensajes.resolve(id + EXT_CUERPO);
    }

    /**
     * Transición de estado durable y atómica (F5/F6). Solo se aplica si el estado actual está en {@code desde}
     * (comparar y cambiar). Escribe {@code tmp/<id>.cambio} con {@code fsync}, lo renombra sobre {@code estado/<id>} y
     * sincroniza el directorio. Una caída en medio deja el estado anterior completo (el temporal se borra al arrancar).
     * Nunca toca el contenido.
     *
     * @return el estado nuevo, o vacío si el mensaje no existe o no estaba en un estado de {@code desde}
     */
    public synchronized java.util.Optional<Metadatos> cambiarEstado(String id, Set<EstadoMensaje> desde, EstadoMensaje nuevo,
                                                                     Map<String, String> cambios) throws IOException {
        if (cerrada) {
            throw new IOException("cola cerrada");
        }
        java.util.Optional<Metadatos> actual = leer(id);
        if (actual.isEmpty() || !desde.contains(actual.get().estado())) {
            return java.util.Optional.empty();
        }
        Metadatos md = actual.get().con(nuevo, cambios);
        byte[] datos = md.serializar();
        if (datos.length > Metadatos.MAX_OCTETOS_ARCHIVO) {
            throw new IOException("estado resultante demasiado grande");
        }
        Path temporal = tmp.resolve(id + ".cambio");
        Files.deleteIfExists(temporal); // de un intento anterior fallido en esta misma ejecución
        try (FileChannel c = fs.crear(temporal)) {
            ByteBuffer b = ByteBuffer.wrap(datos);
            while (b.hasRemaining()) {
                c.write(b);
            }
            fs.forzar(c);
        }
        fs.reemplazar(temporal, estado.resolve(id + EXT_ESTADO));
        fs.sincronizarDirectorio(estado);
        return java.util.Optional.of(md);
    }

    /** Suelta el cerrojo. Los borradores abiertos ya no pueden reservar; los compromisos en curso terminan solos. */
    @Override
    public synchronized void close() {
        if (cerrada) {
            return;
        }
        cerrada = true;
        try {
            cerrojo.release();
            canalCerrojo.close();
        } catch (IOException e) {
            LOG.fine("cola: error al soltar el cerrojo: " + e.getClass().getSimpleName());
        }
    }

    /** Un mensaje en recepción: {@code tmp/<id>.eml} abierto para escritura. */
    private final class BorradorDurable implements Borrador {
        private final String id;
        private final Sobre sobre;
        private final String sesion;
        private final String ipCliente;
        private final Path cuerpoTmp;
        private final Path estadoTmp;
        private final Path cuerpoFinal;
        private final Path estadoFinal;
        private final FileChannel canal;
        private final OutputStream salida;
        private boolean cuerpoPublicado;
        private boolean estadoPublicado;
        private boolean confirmado;
        private boolean cerrado;

        BorradorDurable(String id, Sobre sobre, String sesion, String ipCliente) throws IOException {
            this.id = id;
            this.sobre = sobre;
            this.sesion = sesion;
            this.ipCliente = ipCliente;
            this.cuerpoTmp = tmp.resolve(id + EXT_CUERPO);
            this.estadoTmp = tmp.resolve(id + EXT_ESTADO);
            this.cuerpoFinal = mensajes.resolve(id + EXT_CUERPO);
            this.estadoFinal = estado.resolve(id + EXT_ESTADO);
            this.canal = fs.crear(cuerpoTmp);
            this.salida = new BufferedOutputStream(Channels.newOutputStream(canal), BUFER);
        }

        @Override
        public OutputStream salida() {
            return salida;
        }

        @Override
        public Respuesta confirmar(long octetosMensaje, String sha256) throws IOException {
            if (confirmado || cerrado) {
                throw new IllegalStateException("borrador ya confirmado o cerrado");
            }
            try {
                salida.flush();
                if (canal.size() != octetosMensaje) {
                    throw new IOException("el tamano escrito no coincide con el leido");
                }
                fs.forzar(canal);
                canal.close();
                // F4: análisis y política sobre el contenido ya escrito, antes del punto de aceptación.
                Clasificacion cl = clasificador.clasificar(cuerpoTmp, sobre, ipCliente);
                if (cl.rechazo() != null) {
                    deshacer();
                    ObservadorRechazos o = observador;
                    if (o != null) {
                        try {
                            o.rechazado(sobre, sesion, ipCliente, cl.rechazo(), cl.atributos());
                        } catch (RuntimeException ex) { // el evento es informativo: nunca cambia la respuesta
                            LOG.warning("cola: el observador de rechazos fallo: " + ex.getClass().getSimpleName());
                        }
                    }
                    return new Respuesta(cl.rechazo(), null);
                }
                Map<String, String> atributos = cl.atributos();
                if (!sobre.tls().isEmpty()) { // F7: el mensaje llegó por una sesión cifrada
                    atributos = new java.util.TreeMap<>(atributos);
                    atributos.put("autenticacion.tls", sobre.tls());
                }
                Metadatos md = new Metadatos(id, cl.estado(), Instant.now(), sobre.helo(), sobre.remitente(),
                        sobre.destinatarios(), octetosMensaje, sha256, sesion, ipCliente, atributos);
                try (FileChannel e = fs.crear(estadoTmp)) {
                    ByteBuffer b = ByteBuffer.wrap(md.serializar());
                    while (b.hasRemaining()) {
                        e.write(b);
                    }
                    fs.forzar(e);
                }
                fs.mover(cuerpoTmp, cuerpoFinal);
                cuerpoPublicado = true;
                fs.sincronizarDirectorio(mensajes);
                fs.mover(estadoTmp, estadoFinal); // punto de aceptación (durable tras el fsync siguiente)
                estadoPublicado = true;
                fs.sincronizarDirectorio(estado);
                synchronized (ColaDurable.this) {
                    aceptados++;
                    octetos += octetosMensaje;
                }
                confirmado = true;
                return new Respuesta("250 2.0.0 OK queued as " + id, id);
            } catch (IOException | RuntimeException e) {
                deshacer();
                throw e;
            }
        }

        /**
         * Borra todo lo de este borrador. Solo se llama sin 250, así que borrar el estado ya publicado es correcto:
         * si el borrado no llega al disco antes de una caída, la recuperación lo verá aceptado (duplicado, no pérdida).
         */
        private void deshacer() {
            cerrarSilencioso();
            // NUEVO-07: se borran las rutas finales aunque el indicador no llegara a activarse (un mover que lanza tras
            // renombrar). Es seguro: el identificador es exclusivo de este borrador (abrir comprobó que no existía).
            if (estadoPublicado || Files.exists(estadoFinal, LinkOption.NOFOLLOW_LINKS)) {
                borrar(estadoFinal);
                sincronizarSilencioso(estado);
            }
            if (cuerpoPublicado || Files.exists(cuerpoFinal, LinkOption.NOFOLLOW_LINKS)) {
                borrar(cuerpoFinal);
                sincronizarSilencioso(mensajes);
            }
            borrar(cuerpoTmp);
            borrar(estadoTmp);
            estadoPublicado = false;
            cuerpoPublicado = false;
        }

        private void cerrarSilencioso() {
            try {
                canal.close();
            } catch (IOException e) {
                LOG.fine("cola: error al cerrar el borrador: " + e.getClass().getSimpleName());
            }
        }

        private void borrar(Path p) {
            try {
                Files.deleteIfExists(p);
            } catch (IOException e) {
                LOG.warning("cola: no se pudo borrar un archivo del borrador " + id + "; la recuperacion lo apartara");
            }
        }

        private void sincronizarSilencioso(Path d) {
            try {
                fs.sincronizarDirectorio(d);
            } catch (IOException e) {
                LOG.warning("cola: no se pudo sincronizar " + d.getFileName() + " al deshacer " + id);
            }
        }

        @Override
        public void close() {
            if (cerrado) {
                return;
            }
            cerrado = true;
            if (!confirmado) {
                deshacer();
            }
            liberar(id);
        }
    }
}
