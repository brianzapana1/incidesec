package com.incidesec.smtp.arranque;

import com.incidesec.smtp.destinatarios.PoliticaDestinatarios;
import com.incidesec.smtp.protocolo.RutaSmtp;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parámetros del receptor F1. La dirección de escucha NO es configurable: siempre 127.0.0.1.
 * Los destinatarios permitidos solo pueden pertenecer a dominios reservados (RFC 2606 y 6761).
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
        int maxErrores) {

    /** Sufijos de dominios reservados que nunca existen en Internet. */
    private static final List<String> DOMINIOS_RESERVADOS = List.of(".invalid", ".test", ".example", ".localhost");

    /**
     * Tope de {@code maxConexiones × maxOctetosMensaje} (32 MiB). En F1 cada mensaje vive en memoria y
     * puede ocupar hasta unas 3 veces su tamaño mientras se lee (crecimiento del búfer y copia final).
     * shortcut: tope fijo, no derivado del heap; F2 lo sustituye por streaming a disco.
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
        for (String d : destinatarios) {
            if (!RutaSmtp.buzonValido(d)) {
                throw new IllegalArgumentException("destinatario con sintaxis invalida: " + d);
            }
            String dominio = d.substring(d.lastIndexOf('@')).toLowerCase(Locale.ROOT);
            if (DOMINIOS_RESERVADOS.stream().noneMatch(dominio::endsWith)) {
                throw new IllegalArgumentException("destinatario fuera de un dominio reservado de laboratorio: " + d);
            }
        }
        if (destinatarios.stream().map(PoliticaDestinatarios::clave).distinct().count() != destinatarios.size()) {
            throw new IllegalArgumentException("destinatarios equivalentes repetidos (difieren solo en mayusculas)");
        }
        rango("max-conexiones", maxConexiones, 1, 64);
        rango("max-destinatarios", maxDestinatarios, 1, 100);
        rango("max-octetos-mensaje", maxOctetosMensaje, 1, 10 * 1024 * 1024);
        if ((long) maxConexiones * maxOctetosMensaje > PRESUPUESTO_MENSAJES) {
            throw new IllegalArgumentException("max-conexiones x max-octetos-mensaje supera "
                    + PRESUPUESTO_MENSAJES / (1024 * 1024) + " MiB (los mensajes de F1 se guardan en memoria)");
        }
        rango("timeout-lectura-ms", timeoutLecturaMs, 100, 600_000);
        rango("duracion-max-sesion-ms", duracionMaxSesionMs, 100, 3_600_000);
        rango("max-errores", maxErrores, 1, 100);
        destinatarios = Set.copyOf(destinatarios);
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
                default -> throw new IllegalArgumentException("clave desconocida: " + clave);
            }
        }
        return new Configuracion(puerto, nombre, destinatarios, maxConexiones, maxDestinatarios,
                maxOctetos, timeoutLectura, duracionMax, maxErrores);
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
