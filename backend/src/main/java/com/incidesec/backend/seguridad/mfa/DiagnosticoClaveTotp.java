package com.incidesec.backend.seguridad.mfa;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Continuidad de la clave TOTP entre arranques. Los factores nuevos guardan en clave_cifrado_version una huella corta (no reversible) de
 * la clave AES con que se cifraron. Al arrancar con TOTP disponible se cuenta cuantos factores vigentes fueron cifrados con OTRA clave:
 * no podran verificarse. Solo DIAGNOSTICA (nunca regenera, descifra ni modifica nada ni imprime la clave); la base de laboratorio puede
 * tener factores de pruebas automaticas con claves aleatorias, por eso es una advertencia visible y no un bloqueo del arranque.
 */
@Component
public class DiagnosticoClaveTotp implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DiagnosticoClaveTotp.class);

    private final MfaDisponibilidad disp;
    private final JdbcTemplate jdbc;

    public DiagnosticoClaveTotp(MfaDisponibilidad disp, JdbcTemplate jdbc) {
        this.disp = disp;
        this.jdbc = jdbc;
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
}
