package com.incidesec.backend.seguridad.mfa;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.SecretKey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.incidesec.backend.seguridad.config.JwtConfig;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.EmisorSesion;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

/**
 * Segundo factor por correo. El JWT completo solo sale de {@link #verificar}.
 * - Codigo de 6 digitos de SecureRandom, de un solo uso, con caducidad, maximo de intentos y de reenvios.
 * - En BD solo se guarda HMAC-SHA256(clave del servidor, id del desafio : codigo); un volcado de la tabla no permite
 *   recuperar codigos ni probarlos fuera de linea sin la clave.
 * - Todos los fallos de verificacion devuelven el mismo 401 (no revelan si el desafio existe, vencio o se agoto).
 * - El codigo nunca se escribe en logs ni en auditoria.
 */
@Service
@ConditionalOnProperty(prefix = "incidesec.mfa", name = "enabled", havingValue = "true")
public class MfaService {

    private static final Logger log = LoggerFactory.getLogger(MfaService.class);
    private static final SecureRandom RNG = new SecureRandom();
    static final int DIGITOS = 6;
    private static final int MAX_VERIFICACIONES_POR_IP = 30;
    private static final int MAX_DESAFIOS_POR_VENTANA = 5;
    /** Verificaciones por USUARIO y ventana: no se reinicia por login ni por desafio nuevo, solo tras verificar bien. */
    private static final int MAX_VERIFICACIONES_POR_USUARIO = 10;
    private static final int MAX_AUDITORIA_FALLOS_POR_ORG = 100;

    private final DesafioRepositorio repo;
    private final MfaMailer mailer;
    private final EmisorSesion emisor;
    private final OrganizacionRepository organizaciones;
    private final UsuarioRepository usuarios;
    private final AuditoriaService auditoria;
    private final LimitadorLogin limitador;
    private final SecretKey clave;
    private final Duration vigencia;
    private final int maxIntentos;
    private final int maxReenvios;
    private final Duration intervaloReenvio;

    public MfaService(DesafioRepositorio repo, MfaMailer mailer, EmisorSesion emisor, OrganizacionRepository organizaciones,
            UsuarioRepository usuarios, AuditoriaService auditoria, LimitadorLogin limitador, SeguridadProperties props) {
        this.repo = repo;
        this.mailer = mailer;
        this.emisor = emisor;
        this.organizaciones = organizaciones;
        this.usuarios = usuarios;
        this.auditoria = auditoria;
        this.limitador = limitador;
        this.clave = JwtConfig.claveDesdeBase64(props.mfa().secret(), "INCIDESEC_MFA_SECRET");
        if (props.mfa().secret().trim().equals(String.valueOf(props.jwt().secret()).trim())) {
            throw new IllegalStateException("INCIDESEC_MFA_SECRET debe ser distinta de INCIDESEC_JWT_SECRET.");
        }
        this.vigencia = Duration.ofMinutes(props.mfa().ttlMinutos());
        this.maxIntentos = props.mfa().maxIntentos();
        this.maxReenvios = props.mfa().maxReenvios();
        this.intervaloReenvio = Duration.ofSeconds(props.mfa().intervaloReenvioSegundos());
    }

    public boolean requerido(UUID organizacionId) {
        return repo.mfaHabilitado(organizacionId);
    }

    /** Credenciales ya verificadas: crea el desafio (anula los previos), envia el codigo y NO emite token. */
    public LoginResponse iniciar(Organizacion org, Usuario u) {
        // Quien conozca la contrasena no puede usar el login para inundar de correos al titular.
        if (limitador.reservar("mfaini:" + u.getId(), MAX_DESAFIOS_POR_VENTANA) > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", 60L);
        }
        Instant ahora = Instant.now();
        repo.invalidarPendientes(org.getId(), u.getId(), ahora);
        UUID id = UUID.randomUUID();
        String codigo = generarCodigo();
        repo.crear(new Desafio(id, org.getId(), u.getId(), hash(id, codigo), ahora, ahora, ahora.plus(vigencia), 0,
                maxIntentos, 0, null, null));
        enviarOInvalidar(id, org.getId(), u, codigo, ahora);
        auditoria.registrar(org.getId(), u.getId(), "MFA_DESAFIO_ENVIADO", "desafio", id, null);
        return LoginResponse.requiereMfa(id);
    }

    public LoginResponse verificar(UUID desafioId, String codigo, String ip) {
        if (limitador.reservar("mfa:" + ip, MAX_VERIFICACIONES_POR_IP) > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", 60L);
        }
        Instant ahora = Instant.now();
        Desafio d = repo.buscar(desafioId).orElse(null);
        // Se calcula siempre un HMAC para no distinguir por tiempo "no existe" de "codigo incorrecto".
        String calculado = hash(desafioId, codigo);
        if (d == null) {
            throw invalido();
        }
        if (limitador.reservar("mfa:u:" + d.usuarioId(), MAX_VERIFICACIONES_POR_USUARIO) > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", 60L);
        }
        int intento = repo.registrarIntento(desafioId, ahora);
        if (intento < 0) {
            fallo(d, "DESAFIO_NO_ACTIVO");
        }
        if (!MessageDigest.isEqual(calculado.getBytes(StandardCharsets.UTF_8), d.codigoHash().getBytes(StandardCharsets.UTF_8))) {
            if (intento >= d.maxIntentos()) {
                repo.invalidar(desafioId, ahora);
            }
            fallo(d, "CODIGO_INCORRECTO");
        }
        if (!repo.consumir(desafioId, ahora)) {
            fallo(d, "CODIGO_YA_USADO");
        }
        Organizacion org = organizaciones.findByIdAndDeletedAtIsNull(d.organizacionId()).filter(Organizacion::estaVigente).orElse(null);
        Usuario u = org == null ? null
                : usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(d.usuarioId(), d.organizacionId()).filter(Usuario::estaVigente).orElse(null);
        if (u == null) {
            fallo(d, "CUENTA_NO_DISPONIBLE");
        }
        limitador.liberar("mfa:" + ip);
        limitador.reiniciar("mfa:u:" + d.usuarioId());
        auditoria.registrar(org.getId(), u.getId(), "MFA_VERIFICADO", "desafio", desafioId, null);
        return emisor.emitir(org, u);
    }

    /** Responde igual (429) exista o no el desafio, para no permitir su enumeracion. */
    public void reenviar(UUID desafioId, String ip) {
        if (limitador.reservar("mfa:" + ip, MAX_VERIFICACIONES_POR_IP) > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", 60L);
        }
        Instant ahora = Instant.now();
        Desafio d = repo.buscar(desafioId).orElse(null);
        Usuario u = d == null ? null : usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(d.usuarioId(), d.organizacionId())
                .filter(Usuario::estaVigente).orElse(null);
        String codigo = generarCodigo();
        boolean ok = u != null && repo.reemplazarCodigo(desafioId, hash(desafioId, codigo), ahora.plus(vigencia), ahora,
                maxReenvios, ahora.minus(intervaloReenvio));
        if (!ok) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "REENVIO_NO_PERMITIDO",
                    "No es posible reenviar el codigo ahora.", intervaloReenvio.toSeconds() + 1);
        }
        enviarOInvalidar(desafioId, d.organizacionId(), u, codigo, ahora);
        auditoria.registrar(d.organizacionId(), u.getId(), "MFA_REENVIADO", "desafio", desafioId, null);
    }

    private void enviarOInvalidar(UUID id, UUID orgId, Usuario u, String codigo, Instant ahora) {
        try {
            mailer.enviar(u.getCorreo(), codigo, vigencia);
        } catch (MfaEnvioException e) {
            repo.invalidar(id, ahora);
            auditoria.registrar(orgId, u.getId(), "MFA_ENVIO_FALLIDO", "desafio", id, null);
            log.error("MFA: fallo de envio SMTP desafio={} tipo={}", id, e.getCause() == null ? "?" : e.getCause().getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MFA_ENVIO_FALLIDO",
                    "No se pudo enviar el codigo de verificacion. Intente mas tarde.");
        }
    }

    /** Auditoria acotada por organizacion y ventana (la tabla es append-only): el exceso se resume en un solo evento. */
    private void fallo(Desafio d, String motivo) {
        if (limitador.reservar("audmfa:" + d.organizacionId(), MAX_AUDITORIA_FALLOS_POR_ORG) == 0) {
            auditoria.registrar(d.organizacionId(), d.usuarioId(), "MFA_FALLIDO", "desafio", d.id(), motivo);
        } else if (limitador.reservar("audmfares:" + d.organizacionId(), 1) == 0) {
            auditoria.registrar(d.organizacionId(), null, "MFA_FALLIDO_LIMITADO", "organizacion", d.organizacionId(), "LIMITE_AUDITORIA_ALCANZADO");
        }
        throw invalido();
    }

    private static ApiException invalido() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "MFA_INVALIDO", "Codigo invalido o vencido.");
    }

    static String generarCodigo() {
        int max = 1;
        for (int i = 0; i < DIGITOS; i++) max *= 10;
        return String.format("%0" + DIGITOS + "d", RNG.nextInt(max));
    }

    String hash(UUID desafioId, String codigo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(clave);
            return HexFormat.of().formatHex(mac.doFinal((desafioId + ":" + codigo).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
