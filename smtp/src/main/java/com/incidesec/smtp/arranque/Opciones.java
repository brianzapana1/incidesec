package com.incidesec.smtp.arranque;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Opciones de F5 a F7, separadas de {@link Configuracion} (F1–F4) para no cambiar su contrato. Mismo formato
 * {@code --clave=valor}; {@link #separar} reparte los argumentos entre las dos.
 *
 * @param incidesecUrl     F5: URL de {@code /api/ingesta/correo}; {@code null} = sin integración
 * @param intervaloMs      F5: pausa entre vueltas del trabajador de integración
 * @param timeoutMs        F5: tiempo máximo de cada petición HTTP
 * @param buzones          F6: directorio raíz de los buzones Maildir de laboratorio; {@code null} = sin entrega
 * @param almacenTls       F7: almacén PKCS12 con la clave y el certificado del servidor; {@code null} = sin STARTTLS
 * @param tlsObligatorio   F7: exigir STARTTLS antes de MAIL (530 si no)
 * @param zonaDns          F7: archivo de zona de laboratorio para SPF/DKIM/DMARC; {@code null} = sin autenticación
 * @param dnsSistema       F7: usar el resolutor del sistema (JNDI) en vez de una zona de laboratorio
 * @param evaluacionObligatoria F8: nada se entrega sin el veredicto de las dos IA de IncideSec (doc 22)
 */
public record Opciones(URI incidesecUrl, long intervaloMs, long timeoutMs, Path buzones, Path almacenTls, boolean tlsObligatorio,
                       Path zonaDns, boolean dnsSistema, boolean evaluacionObligatoria) {

    static final List<String> PREFIJOS = List.of("--incidesec-", "--integracion-", "--buzones", "--tls-", "--dns-", "--evaluacion-");

    public Opciones {
        rango("integracion-intervalo-ms", intervaloMs, 500, 600_000);
        rango("integracion-timeout-ms", timeoutMs, 500, 120_000);
        if (tlsObligatorio && almacenTls == null) {
            throw new IllegalArgumentException("--tls-obligatorio requiere --tls-almacen");
        }
        if (zonaDns != null && dnsSistema) {
            throw new IllegalArgumentException("--dns-zona y --dns-sistema son excluyentes");
        }
        if (evaluacionObligatoria && incidesecUrl == null) {
            throw new IllegalArgumentException("--evaluacion-obligatoria requiere --incidesec-url");
        }
    }

    public static final Opciones NINGUNA = new Opciones(null, 10_000, 15_000, null, null, false, null, false, false);

    public boolean autenticacion() {
        return zonaDns != null || dnsSistema;
    }

    /** Reparte {@code args}: [0] para {@link Configuracion#desdeArgumentos}, [1] para {@link #desdeArgumentos}. */
    static List<List<String>> separar(String... args) {
        List<String> base = new ArrayList<>();
        List<String> extra = new ArrayList<>();
        for (String a : args) {
            (PREFIJOS.stream().anyMatch(a::startsWith) ? extra : base).add(a);
        }
        return List.of(base, extra);
    }

    public static Opciones desdeArgumentos(List<String> args) {
        URI url = null;
        long intervalo = NINGUNA.intervaloMs();
        long timeout = NINGUNA.timeoutMs();
        Path buzones = null;
        Path almacen = null;
        boolean obligatorio = false;
        Path zona = null;
        boolean sistema = false;
        boolean evaluacion = false;
        for (String a : args) {
            int igual = a.indexOf('=');
            if (igual < 0) {
                throw new IllegalArgumentException("argumento invalido: " + a + " (formato --clave=valor)");
            }
            String clave = a.substring(2, igual);
            String valor = a.substring(igual + 1);
            switch (clave) {
                case "incidesec-url" -> url = uri(valor);
                case "integracion-intervalo-ms" -> intervalo = largo(clave, valor);
                case "integracion-timeout-ms" -> timeout = largo(clave, valor);
                case "buzones" -> buzones = ruta(clave, valor);
                case "tls-almacen" -> almacen = ruta(clave, valor);
                case "tls-obligatorio" -> obligatorio = booleano(clave, valor);
                case "dns-zona" -> zona = ruta(clave, valor);
                case "dns-sistema" -> sistema = booleano(clave, valor);
                case "evaluacion-obligatoria" -> evaluacion = booleano(clave, valor);
                default -> throw new IllegalArgumentException("clave desconocida: " + clave);
            }
        }
        return new Opciones(url, intervalo, timeout, buzones, almacen, obligatorio, zona, sistema, evaluacion);
    }

    private static URI uri(String v) {
        try {
            return new URI(v);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("incidesec-url invalida");
        }
    }

    private static boolean booleano(String clave, String v) {
        return switch (v) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException(clave + " debe ser true o false");
        };
    }

    private static long largo(String clave, String v) {
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(clave + " debe ser un numero entero: " + v);
        }
    }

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

    private static void rango(String clave, long valor, long min, long max) {
        if (valor < min || valor > max) {
            throw new IllegalArgumentException(clave + " fuera de rango (" + min + "-" + max + "): " + valor);
        }
    }
}
