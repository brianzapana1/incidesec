package com.incidesec.smtp.cola;

import java.security.SecureRandom;
import java.util.regex.Pattern;

/**
 * Identificador de cola: 20 caracteres de {@code [0-9A-Z]} generados por el servidor con {@link SecureRandom}.
 * Cabe en el contrato actual del backend ({@code [0-9A-Za-z]{6,20}}, ver {@code 07_INTEGRACIONES} §9) y evita
 * mayúsculas y minúsculas mezcladas, que colisionarían en sistemas de archivos que no distinguen entre ellas (NTFS).
 * Nunca procede del cliente: es la única parte del nombre de los archivos de la cola.
 */
public final class IdCola {

    public static final int LONGITUD = 20;
    private static final char[] ALFABETO = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
    private static final Pattern FORMA = Pattern.compile("[0-9A-Z]{" + LONGITUD + "}");

    private final SecureRandom azar = new SecureRandom();

    /** Un identificador nuevo e impredecible (36^20, unos 103 bits). La unicidad la comprueba {@link ColaDurable}. */
    public String nuevo() {
        char[] c = new char[LONGITUD];
        for (int i = 0; i < LONGITUD; i++) {
            c[i] = ALFABETO[azar.nextInt(ALFABETO.length)];
        }
        return new String(c);
    }

    /** {@code true} solo si {@code id} tiene exactamente la forma de un identificador de cola. */
    public static boolean valido(String id) {
        return id != null && FORMA.matcher(id).matches();
    }
}
