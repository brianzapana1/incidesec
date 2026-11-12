package com.incidesec.backend.plataforma.servicio;

import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Invitacion;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.servicio.PoliticaPassword;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Activacion del ADMIN inicial (verificacion de su CORREO, no del dominio). Publico pero acotado:
 * - Abrir el enlace NO activa nada (el token va en el fragmento #, la pagina lo envia por POST): un escaner de enlaces del proveedor de
 *   correo no puede consumir la invitacion.
 * - validar() solo informa a quien posee el token; aceptar() exige elegir contrasena (politica del sistema) y consume el token de forma
 *   ATOMICA (una sola peticion gana; doble activacion imposible). No crea sesion: la persona inicia sesion despues con dominio, correo y
 *   contrasena, y el MFA sigue la politica de su organizacion.
 * - Token desconocido, usado, revocado o vencido: la MISMA respuesta (404 INVITACION_NO_VALIDA). Limite por IP. Nada de tokens en registros.
 */
public class InvitacionService {

    public record Datos(String organizacion, String dominio, String correo) {
    }

    private final PlataformaRepositorio repo;
    private final PasswordEncoder encoder;
    private final LimitadorLogin limitador;
    private final TransactionTemplate tx;

    public InvitacionService(PlataformaRepositorio repo, PasswordEncoder encoder, LimitadorLogin limitador, TransactionTemplate tx) {
        this.repo = repo;
        this.encoder = encoder;
        this.limitador = limitador;
        this.tx = tx;
    }

    private static ApiException noValida() {
        return new ApiException(HttpStatus.NOT_FOUND, "INVITACION_NO_VALIDA", "El enlace no es valido, ya se uso o vencio. Pida uno nuevo.");
    }

    private void limitar(String ip) {
        long espera = limitador.reservarTodos(List.of(new LimitadorLogin.Cupo("inv:ip:" + ip, 20)));
        if (espera > 0) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos; espere.", espera);
    }

    private Invitacion vigente(String token) {
        if (token == null || !Tokens.FORMATO.matcher(token).matches()) throw noValida();
        Invitacion i = repo.invitacionPorHash(Tokens.hash(token)).orElseThrow(InvitacionService::noValida);
        if (!"PENDIENTE".equals(i.estado()) || !i.expiraAt().isAfter(Instant.now())) throw noValida();
        return i;
    }

    public Datos validar(String token, String ip) {
        limitar(ip);
        Invitacion i = vigente(token);
        return new Datos(i.organizacion(), i.dominio(), i.correo());
    }

    public Datos aceptar(String token, String password, String ip) {
        limitar(ip);
        Invitacion previa = vigente(token);
        try {
            PoliticaPassword.validar(password, previa.correo());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_DEBIL", "La contrasena no cumple la politica.");
        }
        String hash = encoder.encode(password);
        tx.executeWithoutResult(s -> {
            repo.bloquearOrganizacion(previa.organizacionId()); // mismo orden de bloqueo que el reenvio
            if (!repo.consumir(previa.id())) throw noValida(); // otra peticion la consumio, se revoco o vencio entre medio
            if (!repo.activarAdmin(previa.organizacionId(), previa.usuarioId(), hash)) throw noValida(); // ya activado: no se pisa su contrasena
            repo.evento(null, "ADMIN_INICIAL_ACTIVADO", previa.organizacionId(), "{}");
        });
        return new Datos(previa.organizacion(), previa.dominio(), previa.correo());
    }
}
