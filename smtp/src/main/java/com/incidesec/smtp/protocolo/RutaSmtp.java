package com.incidesec.smtp.protocolo;

import java.util.regex.Pattern;

/**
 * Ruta de MAIL FROM o RCPT TO (RFC 5321 §4.1.2), en su forma más estricta: {@code <local@dominio>}.
 * No admite rutas de origen ({@code <@a:b@c>}), cadenas entre comillas ni literales de dirección IP.
 *
 * @param direccion  buzón sin los corchetes angulares; vacío para la ruta nula {@code <>}
 * @param parametros texto tras el {@code >}, sin espacios iniciales ni finales; vacío si no hay
 */
public record RutaSmtp(String direccion, String parametros) {

    private static final Pattern ATOMO = Pattern.compile("[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+");
    private static final Pattern ETIQUETA = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?");
    private static final int MAX_RUTA = 256;
    private static final int MAX_LOCAL = 64;
    private static final int MAX_DOMINIO = 255;

    /**
     * @param argumento texto tras el verbo, por ejemplo {@code FROM:<a@b.test> SIZE=10}
     * @param prefijo   {@code "FROM:"} o {@code "TO:"} (sin distinguir mayúsculas)
     * @return la ruta, o {@code null} si la sintaxis no es válida
     */
    public static RutaSmtp analizar(String argumento, String prefijo) {
        if (!argumento.regionMatches(true, 0, prefijo, 0, prefijo.length())) {
            return null;
        }
        // Tolerancia: espacios entre ':' y '<' (RFC 5321 no los permite, pero muchos clientes los envían).
        String resto = argumento.substring(prefijo.length()).stripLeading();
        if (!resto.startsWith("<")) {
            return null;
        }
        int cierre = resto.indexOf('>');
        if (cierre < 0 || cierre + 1 > MAX_RUTA) {
            return null;
        }
        String direccion = resto.substring(1, cierre);
        String despues = resto.substring(cierre + 1);
        if (!despues.isEmpty() && !despues.startsWith(" ")) {
            return null;
        }
        if (!direccion.isEmpty() && !buzonValido(direccion)) {
            return null;
        }
        return new RutaSmtp(direccion, despues.strip());
    }

    /** {@code local@dominio}: parte local dot-atom (sin comillas) y dominio con al menos dos etiquetas. */
    public static boolean buzonValido(String buzon) {
        int arroba = buzon.lastIndexOf('@');
        if (arroba <= 0 || arroba > MAX_LOCAL || buzon.length() - arroba - 1 > MAX_DOMINIO) {
            return false;
        }
        for (String atomo : buzon.substring(0, arroba).split("\\.", -1)) {
            if (!ATOMO.matcher(atomo).matches()) {
                return false;
            }
        }
        String[] etiquetas = buzon.substring(arroba + 1).split("\\.", -1);
        if (etiquetas.length < 2) {
            return false;
        }
        for (String etiqueta : etiquetas) {
            if (!ETIQUETA.matcher(etiqueta).matches()) {
                return false;
            }
        }
        return true;
    }
}
