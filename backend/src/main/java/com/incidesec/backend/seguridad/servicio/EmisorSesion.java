package com.incidesec.backend.seguridad.servicio;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

/** Unico punto que crea sesiones y emite el JWT completo (login directo o tras superar el segundo factor). */
@Service
public class EmisorSesion {

    private final TokenService tokens;
    private final SesionRepository sesiones;
    private final SesionService sesionService;
    private final AuditoriaService auditoria;

    private final UsuarioRepository usuarios;

    public EmisorSesion(TokenService tokens, SesionRepository sesiones, SesionService sesionService, AuditoriaService auditoria,
            UsuarioRepository usuarios) {
        this.tokens = tokens;
        this.sesiones = sesiones;
        this.sesionService = sesionService;
        this.auditoria = auditoria;
        this.usuarios = usuarios;
    }

    /**
     * Transaccion corta SOLO de base de datos (sin red): bloquea la fila del usuario y emite solo si el hash validado por el
     * llamador sigue siendo el vigente. Serializa contra CambioPasswordService (que bloquea la misma fila): o la sesion se
     * confirma antes y el cambio la revoca, o el cambio gana y esta emision se rechaza. Sin sesiones tardias con la clave vieja.
     * emitidoAt viene truncado a segundos (claim iat/exp); la inactividad se mide desde el instante real, o la
     * ventana quedaria recortada hasta 1 s segun la fraccion del segundo en que ocurre el login.
     */
    @Transactional
    public LoginResponse emitir(Organizacion org, Usuario usuario) {
        Usuario actual = usuarios.bloquear(usuario.getId(), org.getId()).filter(Usuario::estaVigente)
                .orElseThrow(ApiException::credencialesInvalidas);
        if (!java.util.Objects.equals(actual.getPasswordHash(), usuario.getPasswordHash())) {
            throw ApiException.credencialesInvalidas();
        }
        UUID sesionId = UUID.randomUUID();
        TokenService.TokenEmitido token = tokens.emitir(usuario.getId(), org.getId(), sesionId);
        sesiones.save(new Sesion(sesionId, org.getId(), usuario.getId(), TokenService.hash(token.valor()),
                token.emitidoAt(), sesionService.expiracionInicial(Instant.now(), token.expiraAt())));
        auditoria.registrar(org.getId(), usuario.getId(), "LOGIN_EXITOSO", "sesion", sesionId, null);
        return LoginResponse.completo(token.valor(), tokens.ttlSegundos());
    }
}
