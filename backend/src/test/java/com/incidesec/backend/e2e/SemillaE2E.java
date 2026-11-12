package com.incidesec.backend.e2e;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

/**
 * Semilla de cuentas para Playwright REAL (no es una prueba; el nombre no termina en IT para que la suite normal no la ejecute).
 * Solo se corre a pedido: mvn -Pintegracion verify -Dit.test=SemillaE2E -Dtest=NoUnitTest -Dsurefire.failIfNoSpecifiedTests=false
 * Crea en Incidesec_test (GuardiaBdPruebas lo exige) dos organizaciones NUEVAS con sufijo aleatorio, igual que las pruebas de integracion:
 * ADMIN A (todos los permisos), LECTOR A (solo INCIDENTES_LEER), ADMIN B y MFA (organizacion propia con TOTP permitido). No toca cuentas existentes. Las contrasenas son aleatorias y
 * se escriben SOLO en %LOCALAPPDATA%\IncideSec\e2e\cuentas.json (fuera del repo y de OneDrive); nunca se imprimen.
 */
class SemillaE2E extends IntegracionBase {

    @Test
    void crearCuentas() throws Exception {
        OrgPrueba a = crearOrg(), b = crearOrg();
        UsuarioPrueba adminA = crearUsuario(a, crearRol(a, "ADMIN", Permisos.CATALOGO.keySet().toArray(String[]::new)));
        UsuarioPrueba lectorA = crearUsuario(a, crearRol(a, "LECTOR", Permisos.INCIDENTES_LEER));
        Rol rb = crearRol(b, "ADMIN", Permisos.CATALOGO.keySet().toArray(String[]::new));
        UsuarioPrueba adminB = crearUsuario(b, rb);
        // Cuenta SOLO para e2e/mfa-totp.spec.ts (el spec le inscribe TOTP): organizacion propia cuya politica permite TOTP, para que
        // inscribir MFA no altere las cuentas de real.spec.ts. mfaObligatorio queda en false.
        OrgPrueba m = crearOrg();
        UsuarioPrueba mfa = crearUsuario(m, crearRol(m, "ADMIN", Permisos.CATALOGO.keySet().toArray(String[]::new)));
        jdbc.update("INSERT INTO politicas_autenticacion (organizacion_id, totp_permitido) VALUES (?, true)", m.id());
        Map<String, Object> cuentas = new LinkedHashMap<>();
        cuentas.put("generado", java.time.Instant.now().toString());
        cuentas.put("aviso", "Cuentas de PRUEBA en Incidesec_test, organizaciones nuevas it-*.example. No usar en staging ni produccion.");
        for (var e : Map.of("adminA", adminA, "lectorA", lectorA, "adminB", adminB, "mfa", mfa).entrySet()) {
            UsuarioPrueba u = e.getValue();
            cuentas.put(e.getKey(), Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password(), "usuarioId", u.id().toString()));
        }
        Path dir = Path.of(System.getenv("LOCALAPPDATA"), "IncideSec", "e2e");
        Files.createDirectories(dir);
        Path tmp = dir.resolve("cuentas-" + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, JSON.writeValueAsString(cuentas));
        Files.move(tmp, dir.resolve("cuentas.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
}
