package com.incidesec.smtp;

/**
 * Puente con Maven sin JUnit: Surefire ejecuta las clases {@code *Test} como pruebas POJO
 * (métodos públicos {@code test*}; una excepción es un fallo). Así {@code mvn verify} ejecuta la suite
 * completa de {@link PruebasSmtp} y falla si alguna prueba falla.
 */
public class PruebasSmtpTest {

    public void testSuiteCompletaF1() {
        int fallos = PruebasSmtp.ejecutar();
        if (fallos != 0) {
            throw new AssertionError(fallos + " prueba(s) de la suite F1 fallaron; ver la salida anterior");
        }
    }
}
