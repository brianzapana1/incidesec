package com.incidesec.backend.seguridad.servicio;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

/** Unico punto que crea sesiones y emite el JWT completo (login directo o tras superar el segundo factor). */
@Service
public class EmisorSesion {

    private final TokenService tokens;
    private final SesionRepository sesiones;
    private final SesionService sesionService;
    private final AuditoriaService auditoria;

    public EmisorSesion(TokenService tokens, SesionRepository sesiones, SesionService sesionService, AuditoriaService auditoria) {
        this.tokens = tokens;
        this.sesiones = sesiones;
        this.sesionService = sesionService;
        this.auditoria = auditoria;
    }

    /**
     * emitidoAt viene truncado a segundos (claim iat/exp); la inactividad se mide desde el instante real, o la
     * ventana quedaria recortada hasta 1 s segun la fraccion del segundo en que ocurre el login.
     */
    public LoginResponse emitir(Organizacion org, Usuario usuario) {
        UUID sesionId = UUID.randomUUID();
        TokenService.TokenEmitido token = tokens.emitir(usuario.getId(), org.getId(), sesionId);
        sesiones.save(new Sesion(sesionId, org.getId(), usuario.getId(), TokenService.hash(token.valor()),
                token.emitidoAt(), sesionService.expiracionInicial(Instant.now(), token.expiraAt())));
        auditoria.registrar(org.getId(), usuario.getId(), "LOGIN_EXITOSO", "sesion", sesionId, null);
        return LoginResponse.completo(token.valor(), tokens.ttlSegundos());
    }
}
