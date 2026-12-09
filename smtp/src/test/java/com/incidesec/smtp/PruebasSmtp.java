package com.incidesec.smtp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Ejecutor mínimo de pruebas sin dependencias (JUnit no está aprobado para F1).
 * Uso: {@code java -cp target/classes<sep>target/test-classes com.incidesec.smtp.PruebasSmtp}.
 * Código de salida 0 si todas pasan; 1 si alguna falla.
 */
public final class PruebasSmtp {

    @FunctionalInterface
    interface Prueba {
        void ejecutar() throws Exception;
    }

    /** Una prueba que no aplica en este sistema (por ejemplo, enlaces simbólicos sin privilegio en Windows). No es un éxito. */
    static final class Omitida extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Omitida(String motivo) {
            super(motivo);
        }
    }

    private static final Map<String, Prueba> PRUEBAS = new LinkedHashMap<>();
    /** Mensajes de registro capturados de todo el paquete, para comprobar que no filtran contenido. */
    static final List<String> REGISTRO = java.util.Collections.synchronizedList(new ArrayList<>());

    private PruebasSmtp() {
    }

    static void prueba(String nombre, Prueba p) {
        if (PRUEBAS.put(nombre, p) != null) {
            throw new IllegalStateException("prueba duplicada: " + nombre);
        }
    }

    public static void main(String[] args) {
        System.exit(ejecutar() == 0 ? 0 : 1);
    }

    /**
     * Ejecuta todas las pruebas una vez por JVM y devuelve el número de fallos. Lo usan {@link #main}
     * y {@link PruebasSmtpTest} (Surefire), así que {@code mvn verify} y la ejecución manual son la misma suite.
     */
    static synchronized int ejecutar() {
        if (!PRUEBAS.isEmpty()) {
            throw new IllegalStateException("la suite ya se ejecuto en esta JVM");
        }
        capturarRegistro();
        PruebasUnitarias.registrar();
        PruebasIntegracion.registrar();
        PruebasCola.registrar();
        PruebasAbuso.registrar();
        PruebasPoliticas.registrar();
        PruebasF5.registrar();
        PruebasF6.registrar();
        PruebasF7.registrar();
        PruebasF7.registrarRevisionDocumental();
        PruebasF8.registrar();
        PruebasAbuso.registrarRevisionDelRegistro(); // siempre la última
        int fallos = 0;
        int omitidas = 0;
        for (Map.Entry<String, Prueba> e : PRUEBAS.entrySet()) {
            long inicio = System.nanoTime();
            try {
                e.getValue().ejecutar();
                System.out.printf("OK     %-70s %5d ms%n", e.getKey(), (System.nanoTime() - inicio) / 1_000_000);
            } catch (Omitida o) {
                omitidas++;
                System.out.printf("OMITIDA %-69s %s%n", e.getKey(), o.getMessage());
            } catch (Throwable t) {
                fallos++;
                System.out.printf("FALLO  %-70s %s%n", e.getKey(), t);
            }
        }
        System.out.printf("%nPruebas ejecutadas: %d, correctas: %d, fallos: %d, omitidas: %d%n",
                PRUEBAS.size() - omitidas, PRUEBAS.size() - fallos - omitidas, fallos, omitidas);
        return fallos;
    }

    /** java.util.logging guarda los Logger con referencia debil: sin una referencia fuerte el recolector puede descartar el registrador (y su handler) antes de las pruebas de privacidad del registro. */
    private static final Logger LOGGER_RAIZ = Logger.getLogger("com.incidesec.smtp");

    private static void capturarRegistro() {
        Logger raiz = LOGGER_RAIZ;
        raiz.setUseParentHandlers(false);
        raiz.setLevel(Level.ALL);
        raiz.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                REGISTRO.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    static void igual(Object esperado, Object real) {
        if (!Objects.equals(esperado, real)) {
            throw new AssertionError("esperado <" + esperado + "> pero fue <" + real + ">");
        }
    }

    static void empieza(String prefijo, String real) {
        if (real == null || !real.startsWith(prefijo)) {
            throw new AssertionError("esperado que empiece por <" + prefijo + "> pero fue <" + real + ">");
        }
    }

    static void verdadero(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new AssertionError(mensaje);
        }
    }

    static <T extends Throwable> T lanza(Class<T> tipo, Prueba p) {
        try {
            p.ejecutar();
        } catch (Throwable t) {
            if (tipo.isInstance(t)) {
                return tipo.cast(t);
            }
            throw new AssertionError("se esperaba " + tipo.getSimpleName() + " pero se lanzo " + t, t);
        }
        throw new AssertionError("se esperaba " + tipo.getSimpleName() + " y no se lanzo nada");
    }
}
