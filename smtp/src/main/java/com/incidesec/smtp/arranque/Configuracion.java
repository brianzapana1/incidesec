package com.incidesec.smtp.arranque;

import com.incidesec.smtp.destinatarios.PoliticaDestinatarios;
import com.incidesec.smtp.protocolo.RutaSmtp;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parámetros del receptor. Por defecto escucha SIEMPRE en 127.0.0.1 y los destinatarios solo pueden pertenecer a
 * dominios reservados (RFC 2606 y 6761). F9 (perfil público, doc 24): {@code --escucha=<IP literal>} y
 * {@code --dominios-piloto=<dominio>} amplían eso de forma explícita; {@code Principal} exige además TLS, evaluación
 * obligatoria y DNS del sistema cuando la escucha no es de loopback.
 * Sin {@code directorioCola} el receptor se comporta como F1 (responde 451 a todo DATA válido); con él, usa la cola
 * durable de F2 ({@code com.incidesec.smtp.cola.ColaDurable}).
 */
public record Configuracion(
        int puerto,
        String nombreServidor,
        Set<String> destinatarios,
        int maxConexiones,
        int maxDestinatarios,
        int maxOctetosMensaje,
        int timeoutLecturaMs,
        long duracionMaxSesionMs,
        int maxErrores,
        Path directorioCola,
        int maxMensajesCola,
        long maxOctetosCola,
        long minLibreOctetos,
        int maxConexionesPorIp,
        int maxComandosSesion,
        int maxMensajesSesion,
        Path politicas,
        InetAddress escucha,
        Set<String> dominiosPiloto) {

    /** Sufijos de dominios reservados que nunca existen en Internet. */
    private static final List<String> DOMINIOS_RESERVADOS = List.of(".invalid", ".test", ".example", ".localhost");

    /**
     * Tope de {@code maxConexiones × maxOctetosMensaje} (32 MiB). En F1 cada mensaje vivía en memoria; desde F2 el
     * contenido va por streaming a disco y el tope se conserva como límite conservador de la carga simultánea.
     * shortcut: tope fijo, no derivado del heap; revisarlo si F4 necesita más memoria por análisis.
     */
    static final long PRESUPUESTO_MENSAJES = 32L * 1024 * 1024;

    public Configuracion {
        if (puerto != 0 && (puerto < 1024 || puerto > 65535)) {
            throw new IllegalArgumentException("puerto fuera de rango (0 o 1024-65535): " + puerto);
        }
        if (nombreServidor == null || !nombreServidor.matches("[A-Za-z0-9.-]{1,253}")) {
            throw new IllegalArgumentException("nombre-servidor invalido");
        }
        if (destinatarios == null || destinatarios.isEmpty()) {
            throw new IllegalArgumentException("se requiere al menos un destinatario permitido");
        }
        dominiosPiloto = dominiosPiloto == null ? Set.of() : Set.copyOf(dominiosPiloto);
        for (String p : dominiosPiloto) {
            // F9: un dominio piloto se nombra entero y explícito (p. ej. incidesec.mayecy.com); nunca un comodín.
            if (!p.matches("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}") || p.length() > 253) {
                throw new IllegalArgumentException("dominio piloto invalido: " + p);
            }
        }
        for (String d : destinatarios) {
            if (!RutaSmtp.buzonValido(d)) {
                throw new IllegalArgumentException("destinatario con sintaxis invalida: " + d);
            }
            String dominio = d.substring(d.lastIndexOf('@')).toLowerCase(Locale.ROOT);
            if (DOMINIOS_RESERVADOS.stream().noneMatch(dominio::endsWith) && !dominiosPiloto.contains(dominio.substring(1))) {
                throw new IllegalArgumentException("destinatario fuera de un dominio reservado o piloto aprobado: " + d);
            }
        }
        if (escucha != null && escucha.isAnyLocalAddress()) {
            throw new IllegalArgumentException("escucha: una direccion concreta, nunca 0.0.0.0 ni ::");
        }
        if (destinatarios.stream().map(PoliticaDestinatarios::clave).distinct().count() != destinatarios.size()) {
            throw new IllegalArgumentException("destinatarios equivalentes repetidos (difieren solo en mayusculas)");
        }
        rango("max-conexiones", maxConexiones, 1, 64);
        rango("max-destinatarios", maxDestinatarios, 1, 100);
        rango("max-octetos-mensaje", maxOctetosMensaje, 1, 10 * 1024 * 1024);
        if ((long) maxConexiones * maxOctetosMensaje > PRESUPUESTO_MENSAJES) {
            throw new IllegalArgumentException("max-conexiones x max-octetos-mensaje supera "
                    + PRESUPUESTO_MENSAJES / (1024 * 1024) + " MiB (carga simultanea maxima)");
        }
        rango("timeout-lectura-ms", timeoutLecturaMs, 100, 600_000);
        rango("duracion-max-sesion-ms", duracionMaxSesionMs, 100, 3_600_000);
        rango("max-errores", maxErrores, 1, 100);
        rango("max-mensajes-cola", maxMensajesCola, 1, 1_000_000);
        rango("max-octetos-cola", maxOctetosCola, maxOctetosMensaje, 64L * 1024 * 1024 * 1024);
        rango("min-libre-octetos", minLibreOctetos, 0, 1024L * 1024 * 1024 * 1024);
        rango("max-conexiones-por-ip", maxConexionesPorIp, 1, maxConexiones);
        rango("max-comandos-sesion", maxComandosSesion, 10, 100_000);
        rango("max-mensajes-sesion", maxMensajesSesion, 1, 1000);
        if (politicas != null && directorioCola == null) {
            throw new IllegalArgumentException("--politicas requiere --directorio-cola (sin cola no se acepta correo)");
        }
        destinatarios = Set.copyOf(destinatarios);
    }

    /** Valores predeterminados de la cola: 1000 mensajes, 256 MiB y 64 MiB libres siempre. */
    public static final int MAX_MENSAJES_COLA = 1000;
    public static final long MAX_OCTETOS_COLA = 256L * 1024 * 1024;
    public static final long MIN_LIBRE_OCTETOS = 64L * 1024 * 1024;

    /**
     * Límites F3 predeterminados: 4 conexiones simultáneas por IP, 1000 comandos y 20 mensajes por sesión.
     * Una sesión legítima de laboratorio usa unas decenas de comandos; estos topes solo cortan abusos.
     */
    public static final int MAX_CONEXIONES_POR_IP = 4;
    public static final int MAX_COMANDOS_SESION = 1000;
    public static final int MAX_MENSAJES_SESION = 20;

    /** Configuración sin cola durable (comportamiento F1); la usan las pruebas de protocolo. */
    public Configuracion(int puerto, String nombreServidor, Set<String> destinatarios, int maxConexiones,
                         int maxDestinatarios, int maxOctetosMensaje, int timeoutLecturaMs, long duracionMaxSesionMs,
                         int maxErrores) {
        this(puerto, nombreServidor, destinatarios, maxConexiones, maxDestinatarios, maxOctetosMensaje, timeoutLecturaMs,
                duracionMaxSesionMs, maxErrores, null, MAX_MENSAJES_COLA, MAX_OCTETOS_COLA, MIN_LIBRE_OCTETOS,
                Math.min(MAX_CONEXIONES_POR_IP, maxConexiones), MAX_COMANDOS_SESION, MAX_MENSAJES_SESION, null, null, Set.of());
    }

    /** La misma configuración con la cola en {@code directorio}. */
    public Configuracion conCola(Path directorio) {
        return new Configuracion(puerto, nombreServidor, destinatarios, maxConexiones, maxDestinatarios, maxOctetosMensaje,
                timeoutLecturaMs, duracionMaxSesionMs, maxErrores, directorio, maxMensajesCola, maxOctetosCola,
                minLibreOctetos, maxConexionesPorIp, maxComandosSesion, maxMensajesSesion, politicas, escucha, dominiosPiloto);
    }

    /** La misma configuración con otros límites de abuso (F3). */
    public Configuracion conLimitesAbuso(int porIp, int comandos, int mensajes) {
        return new Configuracion(puerto, nombreServidor, destinatarios, maxConexiones, maxDestinatarios, maxOctetosMensaje,
                timeoutLecturaMs, duracionMaxSesionMs, maxErrores, directorioCola, maxMensajesCola, maxOctetosCola,
                minLibreOctetos, porIp, comandos, mensajes, politicas, escucha, dominiosPiloto);
    }

    /**
     * Construye la configuración a partir de argumentos {@code --clave=valor}.
     * Sin argumentos devuelve los valores predeterminados de laboratorio.
     */
    public static Configuracion desdeArgumentos(String... args) {
        int puerto = 2525;
        String nombre = "smtp.lab.invalid";
        Set<String> destinatarios = Set.of("buzon@lab.invalid", "postmaster@lab.invalid");
        int maxConexiones = 8;
        int maxDestinatarios = 10;
        int maxOctetos = 1024 * 1024;
        int timeoutLectura = 30_000;
        long duracionMax = 300_000;
        int maxErrores = 10;
        Path directorioCola = null;
        int maxMensajesCola = MAX_MENSAJES_COLA;
        long maxOctetosCola = MAX_OCTETOS_COLA;
        long minLibre = MIN_LIBRE_OCTETOS;
        Integer porIp = null;
        int maxComandos = MAX_COMANDOS_SESION;
        int maxMensajesSesion = MAX_MENSAJES_SESION;
        Path politicas = null;
        InetAddress escucha = null;
        Set<String> dominiosPiloto = Set.of();
        for (String a : args) {
            int igual = a.indexOf('=');
            if (!a.startsWith("--") || igual < 0) {
                throw new IllegalArgumentException("argumento invalido: " + a + " (formato --clave=valor)");
            }
            String clave = a.substring(2, igual);
            String valor = a.substring(igual + 1);
            switch (clave) {
                case "puerto" -> puerto = entero(clave, valor);
                case "nombre-servidor" -> nombre = valor;
                case "destinatarios" -> destinatarios = new LinkedHashSet<>(List.of(valor.split(",")));
                case "max-conexiones" -> maxConexiones = entero(clave, valor);
                case "max-destinatarios" -> maxDestinatarios = entero(clave, valor);
                case "max-octetos-mensaje" -> maxOctetos = entero(clave, valor);
                case "timeout-lectura-ms" -> timeoutLectura = entero(clave, valor);
                case "duracion-max-sesion-ms" -> duracionMax = entero(clave, valor);
                case "max-errores" -> maxErrores = entero(clave, valor);
                case "directorio-cola" -> directorioCola = ruta(clave, valor);
                case "max-mensajes-cola" -> maxMensajesCola = entero(clave, valor);
                case "max-octetos-cola" -> maxOctetosCola = largo(clave, valor);
                case "min-libre-octetos" -> minLibre = largo(clave, valor);
                case "max-conexiones-por-ip" -> porIp = entero(clave, valor);
                case "max-comandos-sesion" -> maxComandos = entero(clave, valor);
                case "max-mensajes-sesion" -> maxMensajesSesion = entero(clave, valor);
                case "politicas" -> politicas = ruta(clave, valor);
                case "escucha" -> escucha = literal(valor);
                case "dominios-piloto" -> dominiosPiloto = new LinkedHashSet<>(List.of(valor.toLowerCase(Locale.ROOT).split(",")));
                default -> throw new IllegalArgumentException("clave desconocida: " + clave);
            }
        }
        return new Configuracion(puerto, nombre, destinatarios, maxConexiones, maxDestinatarios,
                maxOctetos, timeoutLectura, duracionMax, maxErrores, directorioCola, maxMensajesCola, maxOctetosCola,
                minLibre, porIp == null ? Math.min(MAX_CONEXIONES_POR_IP, maxConexiones) : porIp, maxComandos,
                maxMensajesSesion, politicas, escucha, dominiosPiloto);
    }

    private static long largo(String clave, String valor) {
        try {
            return Long.parseLong(valor);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(clave + " debe ser un numero entero: " + valor);
        }
    }

    /** Ruta indicada por el operador (nunca por un cliente SMTP); se rechaza vacía o con octetos de control. */
    private static Path ruta(String clave, String valor) {
        if (valor.isBlank() || valor.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(clave + " invalido");
        }
        try {
            return Path.of(valor);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException(clave + " invalido: " + e.getReason());
        }
    }

    /** F9: dirección IP literal (sin DNS: un nombre dependería del resolutor). */
    private static InetAddress literal(String v) {
        if (!v.matches("[0-9.]{7,15}|[0-9A-Fa-f:]{2,39}")) {
            throw new IllegalArgumentException("escucha debe ser una IP literal");
        }
        try {
            return InetAddress.getByName(v);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("escucha invalida");
        }
    }

    private static int entero(String clave, String valor) {
        try {
            return Integer.parseInt(valor);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(clave + " debe ser un numero entero: " + valor);
        }
    }

    private static void rango(String clave, long valor, long min, long max) {
        if (valor < min || valor > max) {
            throw new IllegalArgumentException(clave + " fuera de rango (" + min + "-" + max + "): " + valor);
        }
    }
}
