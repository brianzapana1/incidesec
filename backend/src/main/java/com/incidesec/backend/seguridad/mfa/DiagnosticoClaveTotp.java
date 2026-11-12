package com.incidesec.backend.seguridad.mfa;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Continuidad de la clave TOTP entre arranques. Los factores nuevos guardan en clave_cifrado_version una huella corta (no reversible) de
 * la clave AES con que se cifraron. Al arrancar con TOTP disponible se cuenta cuantos factores vigentes fueron cifrados con OTRA clave:
 * no podran verificarse. Solo DIAGNOSTICA (nunca regenera, descifra ni modifica nada ni imprime la clave); la base de laboratorio puede
 * tener factores de pruebas automaticas con claves aleatorias, por eso es una advertencia visible y no un bloqueo del arranque.
 * EXCEPCION: para las organizaciones de incidesec.seguridad.mfa.dominios-continuidad (las de laboratorio del estudiante, las fija
 * iniciar.ps1 lab) un factor cifrado con otra clave ABORTA el arranque con diagnostico: es una clave equivocada, no datos de prueba.
 */
@Component
public class DiagnosticoClaveTotp implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DiagnosticoClaveTotp.class);

    private final MfaDisponibilidad disp;
    private final JdbcTemplate jdbc;
    private final List<String> dominiosContinuidad;

    /** MfaCripto se inyecta para que la version de la clave vigente ya este calculada; la continuidad se exige al CONSTRUIR el bean,
     *  antes de que el servidor web escuche (el lanzador nunca anuncia DISPONIBLE con una clave equivocada). */
    public DiagnosticoClaveTotp(MfaDisponibilidad disp, JdbcTemplate jdbc, MfaCripto cripto,
            @Value("${incidesec.seguridad.mfa.dominios-continuidad:}") List<String> dominiosContinuidad) {
        this.disp = disp;
        this.jdbc = jdbc;
        this.dominiosContinuidad = dominiosContinuidad == null ? List.of()
                : dominiosContinuidad.stream().map(String::trim).filter(d -> !d.isEmpty()).map(String::toLowerCase).toList();
        if (disp != null && disp.totp()) exigirContinuidad();
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!disp.totp()) return;
        try {
            String actual = MfaCripto.versionActual();
            Integer otra = jdbc.queryForObject("SELECT count(*) FROM factores_mfa WHERE tipo = 'TOTP' AND estado IN ('PENDIENTE','ACTIVO') "
                    + "AND clave_cifrado_version LIKE 'v1:%' AND clave_cifrado_version <> ?", Integer.class, actual);
            Integer iguales = jdbc.queryForObject("SELECT count(*) FROM factores_mfa WHERE tipo = 'TOTP' AND estado IN ('PENDIENTE','ACTIVO') "
                    + "AND clave_cifrado_version = ?", Integer.class, actual);
            if (otra != null && otra > 0) {
                log.warn("MFA TOTP: {} factor(es) vigente(s) fueron cifrados con OTRA clave AES (version distinta de la actual); {} coinciden. "
                        + "Esos factores no podran verificarse: restaure la clave original (mfa-lab.ps1 Importar) o restablezcalos desde Administracion. "
                        + "No se regenera ninguna clave.", otra, iguales);
            } else {
                log.info("MFA TOTP: continuidad de clave sin diferencias ({} factor(es) con la version actual)", iguales);
            }
        } catch (RuntimeException e) {
            log.warn("MFA TOTP: no se pudo comprobar la continuidad de la clave ({})", e.getClass().getSimpleName());
        }
    }

    /** Aborta si un factor vigente de las organizaciones protegidas fue cifrado con otra clave. No modifica ni descifra nada. */
    void exigirContinuidad() {
        if (dominiosContinuidad.isEmpty()) return;
        String actual = MfaCripto.versionActual();
        Integer distintos = jdbc.queryForObject("""
                SELECT count(*) FROM factores_mfa f JOIN organizaciones o ON o.id = f.organizacion_id
                 WHERE f.tipo = 'TOTP' AND f.estado IN ('PENDIENTE','ACTIVO') AND lower(o.dominio) = ANY (?) AND o.deleted_at IS NULL
                   AND f.clave_cifrado_version IS DISTINCT FROM ?
                """, Integer.class, dominiosContinuidad.toArray(String[]::new), actual);
        if (distintos != null && distintos > 0) {
            throw new IllegalStateException("MFA TOTP: " + distintos + " factor(es) vigente(s) de " + dominiosContinuidad
                    + " estan cifrados con OTRA clave AES distinta de la cargada. Arranque abortado para no dejar cuentas sin poder entrar. "
                    + "No se borro ni regenero nada: restaure la clave original (scripts/mfa-lab.ps1 Importar) o restablezca esos factores.");
        }
    }
}
