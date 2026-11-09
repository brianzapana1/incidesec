package com.incidesec.backend.seguridad.servicio;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.entidad.HistorialContrasena;
import com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.HistorialContrasenaRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.RotadorSesion;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.CambioPasswordRequest;

/**
 * Cambio de contrasena del propio usuario (cualquier usuario autenticado, tambien con la contrasena vencida).
 * La transaccion es programatica: el fallo de la clave actual se audita FUERA de ella (transaccion propia), porque
 * dentro competiria con el bloqueo de la fila del usuario. Nunca se compara por igualdad de hashes (estan salados):
 * siempre PasswordEncoder.matches. Nunca se registra ni se devuelve una clave ni un hash.
 */
@Service
public class CambioPasswordService {

    private final UsuarioRepository usuarios;
    private final HistorialContrasenaRepository historial;
    private final PoliticaAutenticacionService politicas;
    private final PasswordEncoder encoder;
    private final SesionService sesiones;
    private final AuditoriaService auditoria;
    private final LimitadorLogin limitador;
    private final int maxIntentos;
    private final TransactionTemplate tx;
    private final RotadorSesion rotador;

    public CambioPasswordService(UsuarioRepository usuarios, HistorialContrasenaRepository historial,
            PoliticaAutenticacionService politicas, PasswordEncoder encoder, SesionService sesiones, AuditoriaService auditoria,
            LimitadorLogin limitador, SeguridadProperties props, PlatformTransactionManager tm, RotadorSesion rotador) {
        this.rotador = rotador;
        this.usuarios = usuarios;
        this.historial = historial;
        this.politicas = politicas;
        this.encoder = encoder;
        this.sesiones = sesiones;
        this.auditoria = auditoria;
        this.limitador = limitador;
        this.maxIntentos = props.login().maxIntentosCuenta();
        this.tx = new TransactionTemplate(tm);
    }

    public void cambiar(UsuarioAutenticado actor, CambioPasswordRequest req) {
        String clave = "pw:" + actor.usuarioId();
        long espera = limitador.reservar(clave, maxIntentos);
        if (espera > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", espera);
        }
        try {
            tx.executeWithoutResult(s -> aplicar(actor, req));
        } catch (ApiException e) {
            if ("PASSWORD_ACTUAL_INCORRECTA".equals(e.getCodigo())) {
                auditoria.registrar(actor.organizacionId(), actor.usuarioId(), "CAMBIO_PASSWORD_FALLIDO", "usuario", actor.usuarioId(),
                        "PASSWORD_ACTUAL_INCORRECTA");
            }
            throw e;
        }
        // El identificador de la sesion actual se rota: el valor anterior deja de servir (cookie nueva en la respuesta).
        rotador.rotar(actor);
        limitador.reiniciar(clave);
    }

    private void aplicar(UsuarioAutenticado actor, CambioPasswordRequest req) {
        UUID org = actor.organizacionId();
        Usuario u = usuarios.bloquear(actor.usuarioId(), org).filter(Usuario::estaVigente)
                .orElseThrow(() -> ApiException.noEncontrado("Usuario"));
        if (!coincide(req.passwordActual(), u.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_ACTUAL_INCORRECTA", "La contrasena actual no es correcta.");
        }
        PoliticaAutenticacion politica = politicas.efectiva(org);
        List<String> motivos = PoliticaPassword.motivos(req.passwordNueva(), u.getCorreo(), politica);
        if (!motivos.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_DEBIL", "La contrasena nueva no cumple la politica.").conMotivos(motivos);
        }
        // Siempre se rechaza repetir la vigente; con bloqueo activo, tambien los ultimos N hashes conservados
        // (si el historial se habilito hace poco, solo existen los realmente guardados).
        if (coincide(req.passwordNueva(), u.getPasswordHash()) || (politica.isBloquearReutilizacion()
                && historial.ultimos(org, u.getId(), PageRequest.of(0, politica.getHistorialCantidad())).stream()
                        .anyMatch(h -> coincide(req.passwordNueva(), h)))) {
            throw new ApiException(HttpStatus.CONFLICT, "PASSWORD_REUTILIZADA", "No puede reutilizar una contrasena reciente.");
        }
        // Se conserva SIEMPRE el hash reemplazado (aunque el bloqueo este apagado) para poder activarlo despues.
        historial.save(new HistorialContrasena(org, u.getId(), u.getPasswordHash()));
        u.setPasswordHash(encoder.encode(req.passwordNueva()));
        u.setPasswordCambiadaAt(Instant.now());
        u.setCambioPasswordObligatorio(false);
        usuarios.saveAndFlush(u);
        int revocadas = sesiones.revocarOtras(u.getId(), org, actor.sesionId(), Instant.now());
        auditoria.registrarAtomico(org, u.getId(), "CAMBIO_PASSWORD", "usuario", u.getId(), "SESIONES_REVOCADAS:" + revocadas);
    }

    private boolean coincide(String claro, String hash) {
        try {
            return encoder.matches(claro, hash);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
