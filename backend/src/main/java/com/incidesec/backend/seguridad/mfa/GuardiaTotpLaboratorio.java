package com.incidesec.backend.seguridad.mfa;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * TOTP esta autorizado SOLO para laboratorio: si incidesec.seguridad.mfa.totp-disponible=true y el perfil activo no es "test", el arranque
 * FALLA. Asi una variable de entorno olvidada no habilita TOTP en dev ni en un despliegue. Cuando exista decision para habilitarlo fuera
 * del laboratorio se reemplaza esta guardia por la que corresponda (con su prueba), no se la salta.
 */
@Component
public class GuardiaTotpLaboratorio {

    public GuardiaTotpLaboratorio(Environment env, @Value("${incidesec.seguridad.mfa.totp-disponible:false}") boolean totp) {
        verificar(totp, env.acceptsProfiles(Profiles.of("test")));
    }

    static void verificar(boolean totpDisponible, boolean perfilLaboratorio) {
        if (totpDisponible && !perfilLaboratorio) {
            throw new IllegalStateException("MFA TOTP solo esta autorizado en laboratorio (perfil 'test'). Quite INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE o arranque con iniciar.cmd lab (habilita TOTP de laboratorio).");
        }
    }
}
