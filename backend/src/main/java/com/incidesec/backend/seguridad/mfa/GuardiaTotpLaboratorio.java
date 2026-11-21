package com.incidesec.backend.seguridad.mfa;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * TOTP esta autorizado en laboratorio (perfil "test") y, con autorizacion EXPLICITA, en la demostracion privada (perfil "staging",
 * docs/despliegue/MFA_STAGING.md): incidesec.seguridad.mfa.totp-autorizado-staging=true, cookie Secure y modo-local=false. En cualquier
 * otro caso, si incidesec.seguridad.mfa.totp-disponible=true el arranque FALLA. Asi una variable olvidada no habilita TOTP en dev ni en
 * otro despliegue.
 */
@Component
public class GuardiaTotpLaboratorio {

    public GuardiaTotpLaboratorio(Environment env, @Value("${incidesec.seguridad.mfa.totp-disponible:false}") boolean totp) {
        // test y staging juntos: el perfil de laboratorio no puede relajar los requisitos de staging.
        if (env.acceptsProfiles(Profiles.of("test")) && env.acceptsProfiles(Profiles.of("staging"))) {
            throw new IllegalStateException("Los perfiles 'test' y 'staging' no pueden estar activos a la vez.");
        }
        verificar(totp, env.acceptsProfiles(Profiles.of("test")), env.acceptsProfiles(Profiles.of("staging"))
                && env.getProperty("incidesec.seguridad.mfa.totp-autorizado-staging", Boolean.class, false)
                && env.getProperty("incidesec.sesion.cookie.secure", Boolean.class, true)
                && !env.getProperty("incidesec.sesion.modo-local", Boolean.class, false));
    }

    static void verificar(boolean totpDisponible, boolean perfilLaboratorio) {
        verificar(totpDisponible, perfilLaboratorio, false);
    }

    static void verificar(boolean totpDisponible, boolean perfilLaboratorio, boolean stagingAutorizado) {
        if (totpDisponible && !perfilLaboratorio && !stagingAutorizado) {
            throw new IllegalStateException("MFA TOTP solo esta autorizado en laboratorio (perfil 'test') o en staging con "
                    + "incidesec.seguridad.mfa.totp-autorizado-staging=true, cookie Secure y sin modo local. Quite INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE "
                    + "o arranque con iniciar.cmd lab (habilita TOTP de laboratorio).");
        }
    }
}
