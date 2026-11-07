package com.incidesec.backend.seguridad.seguridad;

import java.util.Collection;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

public class SesionAuthentication extends AbstractAuthenticationToken {

    private final UsuarioAutenticado principal;

    public SesionAuthentication(UsuarioAutenticado principal, Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getPrincipal() {
        return principal;
    }

    @Override
    public Object getCredentials() {
        return "";
    }
}
