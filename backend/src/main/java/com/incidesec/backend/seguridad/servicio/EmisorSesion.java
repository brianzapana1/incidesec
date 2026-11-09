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

/** Unico punto que crea sesiones y emite el token opaco completo (login directo o tras superar el segundo factor). */
@Service
public class EmisorSesion {

    private final SesionRepository sesiones;
    private final SesionService sesionService;
    private final AuditoriaService auditoria;

    private final UsuarioRepository usuarios;

    public EmisorSesion(SesionRepository sesiones, SesionService sesionService, AuditoriaService auditoria,
            UsuarioRepository usuarios) {
        this.sesiones = sesiones;
        this.sesionService = sesionService;
        this.auditoria = auditoria;
        this.usuarios = usuarios;
    }

    /**
     * Transaccion corta SOLO de base de datos (sin red): bloquea la fila del usuario y emite solo si el hash validado por el
     * llamador sigue siendo el vigente. Serializa contra CambioPasswordService (que bloquea la misma fila): o la sesion se
     * confirma antes y el cambio la revoca, o el cambio gana y esta emision se rechaza. Sin sesiones tardias con la clave vieja.
     * La respuesta JSON NO lleva el token: viaja solo en la cookie HttpOnly (la pone el controlador).
     */
    @Transactional
    public ResultadoLogin emitir(Organizacion org, Usuario usuario) {
        Usuario actual = usuarios.bloquear(usuario.getId(), org.getId()).filter(Usuario::estaVigente)
                .orElseThrow(ApiException::credencialesInvalidas);
        if (!java.util.Objects.equals(actual.getPasswordHash(), usuario.getPasswordHash())) {
            throw ApiException.credencialesInvalidas();
        }
        UUID sesionId = UUID.randomUUID();
        String token = TokenService.generar();
        Instant ahora = Instant.now();
        sesiones.save(new Sesion(sesionId, org.getId(), usuario.getId(), TokenService.hash(token), ahora,
                sesionService.expiracionInicial(ahora, sesionService.techoAbsoluto(ahora))));
        auditoria.registrar(org.getId(), usuario.getId(), "LOGIN_EXITOSO", "sesion", sesionId, null);
        long ttl = sesionService.ttlSegundos();
        return new ResultadoLogin(LoginResponse.completo(null, ttl), token, ttl);
    }
}
