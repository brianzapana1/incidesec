package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Argumentos: host, ssl.trust, auth, starttls.required, ssl.enable (TLS implicito). */
class GuardiaSmtpRelajadoTest {

    @Test
    void sinSmtpOConValoresSegurosNoHayRestriccion() {
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificar(null, null, "true", "true", "false"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> GuardiaSmtpRelajado.verificarIdentidad("smtp.gmail.com", "false"));
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificarIdentidad("smtp.gmail.com", "true"));
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificarIdentidad("localhost", "false"));
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificar("smtp.proveedor.example", null, "true", "true", "false"));
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificar("smtp.proveedor.example", "", "true", "true", "false"));
    }

    @Test
    void tlsImplicitoEnProveedorRealNoEsUnaRelajacion() {
        // puerto 465: SSL habilitado, STARTTLS no aplica, autenticacion y verificacion de identidad siguen activas
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificar("smtp.proveedor.example", null, "true", "false", "true"));
    }

    @Test
    void laRelajacionSoloSePermiteContraLoopback() {
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificar("localhost", "localhost", "false", "true", "false"));
        assertDoesNotThrow(() -> GuardiaSmtpRelajado.verificar("127.0.0.1", null, "false", "false", "false"));
        assertThrows(IllegalStateException.class, () -> GuardiaSmtpRelajado.verificar("smtp.proveedor.example", "*", "true", "true", "false"));
        assertThrows(IllegalStateException.class, () -> GuardiaSmtpRelajado.verificar("smtp.proveedor.example", null, "false", "true", "false"));
        assertThrows(IllegalStateException.class, () -> GuardiaSmtpRelajado.verificar("10.0.0.5", null, "true", "false", "false"));
    }
}
