package com.incidesec.backend.seguridad.mfa;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.seguridad.RotadorSesion;
import com.incidesec.backend.seguridad.servicio.EmisorSesion;
import com.incidesec.backend.seguridad.servicio.ResultadoLogin;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin.Cupo;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.CodigosRecuperacionResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.FactorMfaResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.InscripcionCorreoResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.InscripcionTotpResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.MetodosMfaDisponibles;
import com.incidesec.backend.seguridad.web.dto.Dtos.MfaEstadoResponse;

/**
 * Segundo factor (TOTP RFC 6238 y OTP por correo) sobre el esquema V36. La sesion completa solo sale de {@link #verificar}
 * (o del login directo si el usuario no tiene factor usable). Reglas comunes:
 *  - Codigos de un solo uso, con caducidad, intentos y reenvios acotados; TOTP ademas con anti-reutilizacion en BD.
 *  - Todos los fallos de verificacion de login devuelven el mismo 401 MFA_INVALIDO.
 *  - Nunca se escriben en logs, auditoria ni respuestas: codigos, secretos, URI otpauth ni hashes.
 *  - La organizacion sale de la sesion (o del desafio), nunca del cliente; un factor ajeno es 404.
 */
@Service
public class MfaService {

    private static final Logger log = LoggerFactory.getLogger(MfaService.class);
    private static final int MAX_DESAFIOS_POR_VENTANA = 5;
    private static final int MAX_FALLOS_ENVIO_POR_VENTANA = 20;
    /** Verificaciones por USUARIO y ventana: no se reinicia por login ni por desafio nuevo, solo tras verificar bien. */
    private static final int MAX_VERIFICACIONES_POR_USUARIO = 10;
    private static final int MAX_INSCRIPCIONES_POR_VENTANA = 10;
    private static final int MAX_AUDITORIA_FALLOS_POR_ORG = 100;

    private final DesafioRepositorio desafios;
    private final FactorMfaRepositorio factores;
    private final MfaMailer mailer;
    private final MfaCripto cripto;
    private final MfaDisponibilidad disp;
    private final EmisorSesion emisor;
    private final RotadorSesion rotador;
    private final OrganizacionRepository organizaciones;
    private final UsuarioRepository usuarios;
    private final AuditoriaService auditoria;
    private final LimitadorLogin limitador;
    private final PoliticaAutenticacionService politicas;
    private final TransactionTemplate tx;
    private final Duration vigencia;
    private final int maxIntentos;
    private final int maxVerificacionesIp;
    private final int maxReenvios;
    private final Duration intervaloReenvio;

    public MfaService(DesafioRepositorio desafios, FactorMfaRepositorio factores, MfaMailer mailer, MfaCripto cripto,
            MfaDisponibilidad disp, EmisorSesion emisor, OrganizacionRepository organizaciones, UsuarioRepository usuarios,
            AuditoriaService auditoria, LimitadorLogin limitador, PoliticaAutenticacionService politicas, SeguridadProperties props,
            PlatformTransactionManager tm, RotadorSesion rotador) {
        this.rotador = rotador;
        this.desafios = desafios;
        this.factores = factores;
        this.mailer = mailer;
        this.cripto = cripto;
        this.disp = disp;
        this.emisor = emisor;
        this.organizaciones = organizaciones;
        this.usuarios = usuarios;
        this.auditoria = auditoria;
        this.limitador = limitador;
        this.politicas = politicas;
        this.tx = new TransactionTemplate(tm);
        this.vigencia = Duration.ofMinutes(props.mfa().ttlMinutos());
        this.maxIntentos = props.mfa().maxIntentos();
        this.maxVerificacionesIp = props.mfa().maxVerificacionesIp();
        this.maxReenvios = props.mfa().maxReenvios();
        this.intervaloReenvio = Duration.ofSeconds(props.mfa().intervaloReenvioSegundos());
    }

    // ------------------------------------------------------------------ disponibilidad y politica

    private boolean usable(String tipo, PoliticaAutenticacion p) {
        return FactorMfa.TOTP.equals(tipo) ? disp.totp() && p.isTotpPermitido() : disp.correo() && p.isCorreoOtpPermitido();
    }

    /** Factor ACTIVO que el despliegue y la politica permiten usar ahora (TOTP primero). Un PENDIENTE nunca cuenta. */
    private Optional<FactorMfa> factorUsable(UUID org, UUID usuario, PoliticaAutenticacion p) {
        List<FactorMfa> activos = factores.vigentes(org, usuario).stream().filter(FactorMfa::activo).filter(f -> usable(f.tipo(), p)).toList();
        return activos.stream().filter(f -> FactorMfa.TOTP.equals(f.tipo())).findFirst().or(() -> activos.stream().findFirst());
    }

    private static ApiException noDisponible() {
        return new ApiException(HttpStatus.CONFLICT, "MFA_NO_DISPONIBLE", "El segundo factor no esta disponible en este despliegue.");
    }

    /** 409 si el metodo no esta disponible en el despliegue o la politica de la organizacion no lo permite. */
    private void exigirMetodo(UUID org, String tipo) {
        boolean disponible = FactorMfa.TOTP.equals(tipo) ? disp.totp() : disp.correoInscribible();
        if (!disponible) throw noDisponible();
        PoliticaAutenticacion p = politicas.efectiva(org);
        if (!(FactorMfa.TOTP.equals(tipo) ? p.isTotpPermitido() : p.isCorreoOtpPermitido())) {
            throw new ApiException(HttpStatus.CONFLICT, "METODO_MFA_NO_PERMITIDO", "La politica de la organizacion no permite este metodo.");
        }
    }

    /**
     * Con la politica en mfaObligatorio, el usuario debe inscribir un factor si no tiene ninguno usable. Si ningun metodo es
     * inscribible (despliegue o politica), NO se exige: nadie podria cumplirlo y la cuenta quedaria bloqueada sin salida.
     */
    public boolean inscripcionRequerida(Usuario u) {
        if (!disp.alguno()) return false;
        PoliticaAutenticacion p = politicas.efectiva(u.getOrganizacionId());
        if (!p.isMfaObligatorio()) return false;
        // Inscribible = disponible para INSCRIBIR: con el SMTP rechazado al arrancar el correo no cuenta (auditoria A2: evita cuentas sin salida).
        boolean correoInscribible = disp.correoInscribible() && p.isCorreoOtpPermitido();
        if (!usable(FactorMfa.TOTP, p) && !correoInscribible) return false;
        return factorUsable(u.getOrganizacionId(), u.getId(), p).isEmpty();
    }

    // ------------------------------------------------------------------ login

    /** Credenciales ya verificadas: si hay factor usable crea el desafio (anula los previos) y NO emite token. */
    public Optional<LoginResponse> iniciarLogin(Organizacion org, Usuario u) {
        PoliticaAutenticacion p = politicas.efectiva(org.getId());
        Optional<FactorMfa> factor = disp.alguno() ? factorUsable(org.getId(), u.getId(), p) : Optional.empty();
        if (factor.isEmpty()) {
            // Falla cerrado (auditoria C1): con un factor ACTIVO cuyo metodo el despliegue o la politica no permiten usar, la cuenta NO
            // entra solo con contrasena. Se recupera habilitando el metodo en el servidor o por el procedimiento del administrador.
            if (factores.vigentes(org.getId(), u.getId()).stream().anyMatch(FactorMfa::activo)) {
                auditoria.registrar(org.getId(), u.getId(), "MFA_FACTOR_NO_DISPONIBLE", "usuario", u.getId(), null);
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MFA_FACTOR_NO_DISPONIBLE",
                        "Su segundo factor no esta disponible en este servidor. Avise al administrador.");
            }
            return Optional.empty();
        }
        // Quien conozca la contrasena no puede usar el login para inundar de correos al titular.
        FactorMfa f = factor.get();
        boolean correo = FactorMfa.CORREO.equals(f.tipo());
        // Todo o nada y atomico: con correo se reserva ademas el tope de ENVIOS FALLIDOS (mfaenvf); si el envio sale bien se devuelve.
        Cupo desafio = new Cupo("mfaini:" + u.getId(), MAX_DESAFIOS_POR_VENTANA);
        long espera = limitador.reservarTodos(correo
                ? List.of(desafio, new Cupo("mfaenvf:" + u.getId(), MAX_FALLOS_ENVIO_POR_VENTANA)) : List.of(desafio));
        if (espera > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", espera);
        }
        Instant ahora = Instant.now();
        desafios.invalidarPendientes(org.getId(), u.getId(), Desafio.MFA_LOGIN, ahora);
        UUID id = UUID.randomUUID();
        String codigo = correo ? MfaCripto.codigoCorreo() : null;
        String hash = correo ? cripto.hashCodigoCorreo(id, codigo) : cripto.relleno();
        desafios.crear(new Desafio(id, org.getId(), u.getId(), f.id(), Desafio.MFA_LOGIN, hash, ahora, ahora.plus(vigencia), 0,
                maxIntentos, 0, maxReenvios, null, null));
        if (correo) {
            try {
                enviarOInvalidar(id, org.getId(), u, codigo, ahora);
            } catch (ApiException e) {
                // Fallo de infraestructura (SMTP caido), no abuso: no gasta el cupo de desafios; queda contado en mfaenvf.
                limitador.liberar("mfaini:" + u.getId());
                throw e;
            }
            limitador.liberar("mfaenvf:" + u.getId());
        }
        auditoria.registrar(org.getId(), u.getId(), "MFA_DESAFIO_CREADO", "desafio", id, f.tipo());
        return Optional.of(LoginResponse.requiereMfa(id, f.tipo(), correo && mailer.capturaLocal()));
    }

    public ResultadoLogin verificar(UUID desafioId, String codigo, String ip) {
        if (!disp.alguno()) throw noDisponible();
        limitar("mfa:" + ip, maxVerificacionesIp);
        Instant ahora = Instant.now();
        Desafio d = desafios.buscar(desafioId).orElse(null);
        // Se calcula siempre un HMAC para no distinguir por tiempo "no existe" de "codigo incorrecto".
        String calculado = cripto.hashCodigoCorreo(desafioId, codigo);
        if (d == null || !Desafio.MFA_LOGIN.equals(d.finalidad())) {
            throw invalido();
        }
        limitar("mfa:u:" + d.usuarioId(), MAX_VERIFICACIONES_POR_USUARIO);
        int intento = desafios.registrarIntento(desafioId, ahora);
        if (intento < 0) {
            throw falloDesafio(d, "DESAFIO_NO_ACTIVO");
        }
        FactorMfa f = d.factorId() == null ? null
                : factores.buscar(d.organizacionId(), d.usuarioId(), d.factorId()).filter(FactorMfa::activo)
                        .filter(x -> usable(x.tipo(), politicas.efectiva(d.organizacionId()))).orElse(null);
        if (f == null) {
            desafios.invalidar(desafioId, ahora);
            throw falloDesafio(d, "FACTOR_NO_DISPONIBLE");
        }
        Organizacion org = organizaciones.findByIdAndDeletedAtIsNull(d.organizacionId()).filter(Organizacion::estaVigente).orElse(null);
        Usuario u = org == null ? null
                : usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(d.usuarioId(), d.organizacionId()).filter(Usuario::estaVigente).orElse(null);
        if (u == null) {
            throw falloDesafio(d, "CUENTA_NO_DISPONIBLE");
        }
        // Variante MFA de la carrera login/cambio de contrasena: una contrasena cambiada DESPUES de crear el desafio lo invalida.
        if (u.getPasswordCambiadaAt() != null && u.getPasswordCambiadaAt().isAfter(d.creadoAt())) {
            desafios.invalidar(desafioId, ahora);
            throw falloDesafio(d, "PASSWORD_CAMBIADA");
        }
        String metodo;
        if (FactorMfa.CORREO.equals(f.tipo())) {
            boolean ok = MfaCripto.esCodigoNumerico(codigo)
                    && MessageDigest.isEqual(calculado.getBytes(StandardCharsets.UTF_8), d.codigoHash().getBytes(StandardCharsets.UTF_8));
            metodo = ok ? "CORREO" : null;
        } else {
            metodo = comprobarTotpORecuperacion(f, codigo, ahora);
        }
        if (metodo == null) {
            if (intento >= d.maxIntentos()) {
                desafios.invalidar(desafioId, ahora);
            }
            throw falloDesafio(d, "CODIGO_INCORRECTO");
        }
        if (!desafios.consumir(desafioId, ahora)) {
            throw falloDesafio(d, "CODIGO_YA_USADO");
        }
        limitador.liberar("mfa:" + ip);
        limitador.reiniciar("mfa:u:" + d.usuarioId());
        auditoria.registrar(org.getId(), u.getId(), "MFA_VERIFICADO", "desafio", desafioId, metodo);
        if ("RECUPERACION".equals(metodo)) {
            auditoria.registrar(org.getId(), u.getId(), "MFA_RECUPERACION_USADA", "factor_mfa", f.id(), null);
        }
        return emisor.emitir(org, u);
    }

    /**
     * Codigo numerico: TOTP (paso estrictamente mayor que el ultimo usado, registrado de forma atomica). Otro formato: codigo de
     * recuperacion de un solo uso. Devuelve "TOTP", "RECUPERACION" o null.
     */
    private String comprobarTotpORecuperacion(FactorMfa f, String codigo, Instant ahora) {
        if (MfaCripto.esCodigoNumerico(codigo)) {
            byte[] secreto;
            try {
                secreto = cripto.descifrar(f.secretoCifrado(), f.id(), f.usuarioId());
            } catch (IllegalStateException e) {
                log.error("MFA: secreto TOTP ilegible factor={}", f.id());
                return null;
            }
            long ultimo = f.ultimoUsoAt() == null ? -1 : Totp.paso(f.ultimoUsoAt());
            long paso = Totp.verificar(secreto, codigo, ahora, ultimo);
            return paso >= 0 && factores.registrarUsoTotp(f.organizacionId(), f.usuarioId(), f.id(), Totp.inicioDelPaso(paso)) ? "TOTP" : null;
        }
        return factores.consumirCodigo(f.organizacionId(), f.usuarioId(), cripto.hashRecuperacion(codigo), ahora) ? "RECUPERACION" : null;
    }

    /** Responde igual (429) exista o no el desafio, para no permitir su enumeracion. Solo para factores CORREO. */
    public void reenviar(UUID desafioId, String ip) {
        if (!disp.correo()) throw noDisponible();
        limitar("mfa:" + ip, maxVerificacionesIp);
        Instant ahora = Instant.now();
        Desafio d = desafios.buscar(desafioId).orElse(null);
        Usuario u = d == null ? null : usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(d.usuarioId(), d.organizacionId())
                .filter(Usuario::estaVigente).orElse(null);
        boolean factorCorreo = d != null && d.factorId() != null && Desafio.MFA_LOGIN.equals(d.finalidad())
                && factores.buscar(d.organizacionId(), d.usuarioId(), d.factorId())
                        .filter(f -> f.activo() && FactorMfa.CORREO.equals(f.tipo()) && usable(f.tipo(), politicas.efectiva(f.organizacionId()))).isPresent();
        String codigo = MfaCripto.codigoCorreo();
        boolean ok = u != null && factorCorreo
                && desafios.reemplazarCodigo(desafioId, cripto.hashCodigoCorreo(desafioId, codigo), ahora.plus(vigencia), ahora,
                        ahora.minus(intervaloReenvio), vigencia);
        if (!ok) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "REENVIO_NO_PERMITIDO",
                    "No es posible reenviar el codigo ahora.", intervaloReenvio.toSeconds() + 1);
        }
        enviarOInvalidar(desafioId, d.organizacionId(), u, codigo, ahora);
        auditoria.registrar(d.organizacionId(), u.getId(), "MFA_REENVIADO", "desafio", desafioId, null);
    }

    // ------------------------------------------------------------------ inscripcion TOTP

    public InscripcionTotpResponse inscribirTotp(UsuarioAutenticado actor, String passwordActual) {
        UUID org = actor.organizacionId();
        exigirMetodo(org, FactorMfa.TOTP);
        politicas.reautenticar(actor, passwordActual, "MFA_INSCRIPCION");
        limitarInscripciones(actor);
        Usuario u = usuario(actor);
        Instant ahora = Instant.now();
        UUID factorId = UUID.randomUUID();
        byte[] secreto = Totp.nuevoSecreto();
        byte[] cifrado = cripto.cifrar(secreto, factorId, u.getId());
        crearPendiente(org, u.getId(), FactorMfa.TOTP, factorId, cifrado, null, ahora);
        auditoria.registrar(org, u.getId(), "MFA_FACTOR_INSCRITO", "factor_mfa", factorId, FactorMfa.TOTP);
        return new InscripcionTotpResponse(factorId, Base32.codificar(secreto), Totp.uri(u.getCorreo(), secreto));
    }

    public CodigosRecuperacionResponse confirmarTotp(UsuarioAutenticado actor, UUID factorId, String codigo) {
        UUID org = actor.organizacionId();
        exigirMetodo(org, FactorMfa.TOTP);
        limitar("mfaconf:" + factorId, maxIntentos);
        limitar("mfaconfu:" + actor.usuarioId(), MAX_VERIFICACIONES_POR_USUARIO);
        FactorMfa f = factores.buscar(org, actor.usuarioId(), factorId)
                .filter(x -> FactorMfa.TOTP.equals(x.tipo()) && FactorMfa.PENDIENTE.equals(x.estado()))
                .orElseThrow(() -> ApiException.noEncontrado("Factor"));
        byte[] secreto;
        try {
            secreto = cripto.descifrar(f.secretoCifrado(), f.id(), f.usuarioId());
        } catch (IllegalStateException e) {
            // secreto pendiente ilegible (p. ej. otra clave AES): error controlado, sin detalles ni 500; se registra solo el id del factor
            log.error("MFA: secreto TOTP pendiente ilegible factor={}", f.id());
            throw new ApiException(HttpStatus.CONFLICT, "MFA_FACTOR_ILEGIBLE",
                    "No se pudo verificar este factor. Vuelva a iniciar la inscripcion.");
        }
        long paso = Totp.verificar(secreto, codigo, Instant.now(), -1);
        if (paso < 0) {
            auditarFalloAcotado(org, actor.usuarioId(), "factor_mfa", factorId, "CONFIRMACION_TOTP");
            throw codigoIncorrecto();
        }
        Instant ahora = Instant.now();
        List<String> codigos = MfaCripto.generarCodigosRecuperacion();
        tx.executeWithoutResult(s -> {
            if (!factores.activar(org, actor.usuarioId(), factorId, ahora)) {
                throw ApiException.noEncontrado("Factor");
            }
            // El codigo que activa el factor tampoco puede reutilizarse despues para iniciar sesion.
            factores.registrarUsoTotp(org, actor.usuarioId(), factorId, Totp.inicioDelPaso(paso));
            factores.reemplazarCodigos(org, actor.usuarioId(), factorId, codigos.stream().map(cripto::hashRecuperacion).toList(), ahora);
        });
        limitador.reiniciar("mfaconf:" + factorId);
        auditoria.registrar(org, actor.usuarioId(), "MFA_FACTOR_CONFIRMADO", "factor_mfa", factorId, FactorMfa.TOTP);
        rotador.rotar(actor);
        return new CodigosRecuperacionResponse(codigos);
    }

    // ------------------------------------------------------------------ inscripcion por correo

    public InscripcionCorreoResponse inscribirCorreo(UsuarioAutenticado actor, String passwordActual) {
        UUID org = actor.organizacionId();
        exigirMetodo(org, FactorMfa.CORREO);
        politicas.reautenticar(actor, passwordActual, "MFA_INSCRIPCION");
        limitarInscripciones(actor);
        Usuario u = usuario(actor);
        Instant ahora = Instant.now();
        UUID factorId = UUID.randomUUID();
        UUID desafioId = UUID.randomUUID();
        String codigo = MfaCripto.codigoCorreo();
        crearPendiente(org, u.getId(), FactorMfa.CORREO, factorId, null, () -> {
            desafios.invalidarPendientes(org, u.getId(), Desafio.MFA_ALTA, ahora);
            desafios.crear(new Desafio(desafioId, org, u.getId(), factorId, Desafio.MFA_ALTA, cripto.hashCodigoCorreo(desafioId, codigo),
                    ahora, ahora.plus(vigencia), 0, maxIntentos, 0, maxReenvios, null, null));
        }, ahora);
        try {
            mailer.enviar(u.getCorreo(), codigo, vigencia);
        } catch (MfaEnvioException e) {
            tx.executeWithoutResult(s -> {
                desafios.invalidar(desafioId, Instant.now());
                factores.revocar(org, u.getId(), factorId, Instant.now());
            });
            auditoria.registrar(org, u.getId(), "MFA_ENVIO_FALLIDO", "desafio", desafioId, e.codigo());
            log.error("MFA: fallo de envio SMTP desafio={} codigo={}", desafioId, e.codigo());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MFA_ENVIO_FALLIDO", "No se pudo enviar el codigo de verificacion. Intente mas tarde.");
        }
        auditoria.registrar(org, u.getId(), "MFA_FACTOR_INSCRITO", "factor_mfa", factorId, FactorMfa.CORREO);
        return new InscripcionCorreoResponse(factorId, desafioId, mailer.capturaLocal());
    }

    public FactorMfaResponse confirmarCorreo(UsuarioAutenticado actor, UUID desafioId, String codigo) {
        UUID org = actor.organizacionId();
        exigirMetodo(org, FactorMfa.CORREO);
        limitar("mfaconfu:" + actor.usuarioId(), MAX_VERIFICACIONES_POR_USUARIO);
        Instant ahora = Instant.now();
        String calculado = cripto.hashCodigoCorreo(desafioId, codigo);
        // El desafio debe ser de ESTE usuario y esta organizacion y de alta; cualquier otro es "no encontrado".
        Desafio d = desafios.buscar(desafioId).filter(x -> Desafio.MFA_ALTA.equals(x.finalidad()) && x.organizacionId().equals(org)
                && x.usuarioId().equals(actor.usuarioId()) && x.factorId() != null).orElseThrow(() -> ApiException.noEncontrado("Desafio"));
        int intento = desafios.registrarIntento(desafioId, ahora);
        if (intento < 0) {
            throw codigoIncorrecto();
        }
        boolean ok = MessageDigest.isEqual(calculado.getBytes(StandardCharsets.UTF_8), d.codigoHash().getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            if (intento >= d.maxIntentos()) desafios.invalidar(desafioId, ahora);
            auditarFalloAcotado(org, actor.usuarioId(), "desafio", desafioId, "CONFIRMACION_CORREO");
            throw codigoIncorrecto();
        }
        tx.executeWithoutResult(s -> {
            if (!desafios.consumir(desafioId, ahora) || !factores.activar(org, actor.usuarioId(), d.factorId(), ahora)) {
                throw codigoIncorrecto();
            }
        });
        limitador.reiniciar("mfaconfu:" + actor.usuarioId());
        auditoria.registrar(org, actor.usuarioId(), "MFA_FACTOR_CONFIRMADO", "factor_mfa", d.factorId(), FactorMfa.CORREO);
        rotador.rotar(actor);
        return factores.buscar(org, actor.usuarioId(), d.factorId()).map(MfaService::respuesta).orElseThrow(() -> ApiException.noEncontrado("Factor"));
    }

    // ------------------------------------------------------------------ gestion

    public MfaEstadoResponse estado(UsuarioAutenticado actor) {
        UUID org = actor.organizacionId();
        PoliticaAutenticacion p = politicas.efectiva(org);
        List<FactorMfa> vigentes = factores.vigentes(org, actor.usuarioId());
        int codigos = vigentes.stream().anyMatch(f -> f.activo() && FactorMfa.TOTP.equals(f.tipo()))
                ? factores.contarCodigosDisponibles(org, actor.usuarioId()) : 0;
        return new MfaEstadoResponse(p.isMfaObligatorio(), new MetodosMfaDisponibles(disp.totp(), disp.correoInscribible()),
                new MetodosMfaDisponibles(p.isTotpPermitido(), p.isCorreoOtpPermitido()),
                vigentes.stream().map(MfaService::respuesta).toList(), codigos);
    }

    /** Reautenticacion por contrasena + un codigo TOTP o de recuperacion vigente; invalida los codigos anteriores. */
    public CodigosRecuperacionResponse regenerarCodigos(UsuarioAutenticado actor, String passwordActual, String codigo) {
        UUID org = actor.organizacionId();
        if (!disp.totp()) throw noDisponible();
        politicas.reautenticar(actor, passwordActual, "MFA_REGENERAR_CODIGOS");
        FactorMfa totp = factores.vigentePorTipo(org, actor.usuarioId(), FactorMfa.TOTP).filter(FactorMfa::activo)
                .orElseThrow(() -> ApiException.noEncontrado("Factor"));
        exigirSegundoFactor(actor, totp, codigo);
        Instant ahora = Instant.now();
        List<String> codigos = MfaCripto.generarCodigosRecuperacion();
        tx.executeWithoutResult(s -> factores.reemplazarCodigos(org, actor.usuarioId(), totp.id(),
                codigos.stream().map(cripto::hashRecuperacion).toList(), ahora));
        auditoria.registrar(org, actor.usuarioId(), "MFA_RECUPERACION_REGENERADA", "factor_mfa", totp.id(), null);
        rotador.rotar(actor);
        return new CodigosRecuperacionResponse(codigos);
    }

    /**
     * Revoca un factor propio. Exige reautenticacion por contrasena y, si el usuario tiene un TOTP activo, un codigo TOTP o de
     * recuperacion. Un factor PENDIENTE se descarta sin segundo factor. Con la politica en mfaObligatorio no se puede revocar
     * el ultimo factor usable (409). LIMITACION: si el unico factor activo es CORREO, solo se exige la contrasena (no hay
     * codigo que verificar sin enviar uno nuevo); el restablecimiento por administrador cubre la recuperacion.
     */
    public void revocar(UsuarioAutenticado actor, UUID factorId, String passwordActual, String codigo) {
        UUID org = actor.organizacionId();
        politicas.reautenticar(actor, passwordActual, "MFA_REVOCAR");
        FactorMfa f = factores.buscar(org, actor.usuarioId(), factorId).filter(x -> !FactorMfa.REVOCADO.equals(x.estado()))
                .orElseThrow(() -> ApiException.noEncontrado("Factor"));
        if (f.activo()) {
            Optional<FactorMfa> totp = factores.vigentePorTipo(org, actor.usuarioId(), FactorMfa.TOTP).filter(FactorMfa::activo);
            if (totp.isPresent()) {
                if (!disp.totp()) throw noDisponible();
                exigirSegundoFactor(actor, totp.get(), codigo);
            }
            PoliticaAutenticacion p = politicas.efectiva(org);
            boolean otroUsable = factores.vigentes(org, actor.usuarioId()).stream()
                    .anyMatch(x -> x.activo() && !x.id().equals(f.id()) && usable(x.tipo(), p));
            if (p.isMfaObligatorio() && !otroUsable) {
                throw new ApiException(HttpStatus.CONFLICT, "ULTIMO_FACTOR_OBLIGATORIO",
                        "La organizacion exige segundo factor: no puede revocar su ultimo factor.");
            }
        }
        Instant ahora = Instant.now();
        tx.executeWithoutResult(s -> {
            factores.revocar(org, actor.usuarioId(), f.id(), ahora);
            if (FactorMfa.TOTP.equals(f.tipo())) factores.revocarCodigos(org, actor.usuarioId(), ahora);
            desafios.invalidarTodos(org, actor.usuarioId(), ahora);
        });
        auditoria.registrar(org, actor.usuarioId(), "MFA_FACTOR_REVOCADO", "factor_mfa", f.id(), f.tipo());
        rotador.rotar(actor);
    }

    /** Operaciones sensibles: 403 SEGUNDO_FACTOR_INVALIDO (nunca 401: no debe cerrar la sesion) y limite por usuario. */
    private void exigirSegundoFactor(UsuarioAutenticado actor, FactorMfa totp, String codigo) {
        limitar("mfaop:" + actor.usuarioId(), MAX_VERIFICACIONES_POR_USUARIO);
        String metodo = codigo == null ? null : comprobarTotpORecuperacion(totp, codigo, Instant.now());
        if (metodo == null) {
            auditarFalloAcotado(actor.organizacionId(), actor.usuarioId(), "factor_mfa", totp.id(), "SEGUNDO_FACTOR_OPERACION");
            throw new ApiException(HttpStatus.FORBIDDEN, "SEGUNDO_FACTOR_INVALIDO", "El codigo de segundo factor no es valido.");
        }
        limitador.reiniciar("mfaop:" + actor.usuarioId());
        if ("RECUPERACION".equals(metodo)) {
            auditoria.registrar(actor.organizacionId(), actor.usuarioId(), "MFA_RECUPERACION_USADA", "factor_mfa", totp.id(), null);
        }
    }

    // ------------------------------------------------------------------ auxiliares

    private Usuario usuario(UsuarioAutenticado actor) {
        return usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(actor.usuarioId(), actor.organizacionId()).filter(Usuario::estaVigente)
                .orElseThrow(() -> ApiException.noEncontrado("Usuario"));
    }

    private void limitarInscripciones(UsuarioAutenticado actor) {
        limitar("mfains:" + actor.usuarioId(), MAX_INSCRIPCIONES_POR_VENTANA);
    }

    /** Descarta el pendiente anterior del tipo y crea el nuevo (y lo extra, p. ej. el desafio de alta) en UNA transaccion. */
    private void crearPendiente(UUID org, UUID usuario, String tipo, UUID factorId, byte[] cifrado, Runnable extra, Instant ahora) {
        try {
            tx.executeWithoutResult(s -> {
                factores.revocarPendientes(org, usuario, tipo, ahora);
                if (factores.vigentePorTipo(org, usuario, tipo).isPresent()) {
                    throw new ApiException(HttpStatus.CONFLICT, "FACTOR_YA_ACTIVO", "Ya tiene un factor de este tipo: revoquelo antes de inscribir otro.");
                }
                factores.crearPendiente(factorId, org, usuario, tipo, cifrado, ahora);
                if (extra != null) extra.run();
            });
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "FACTOR_YA_ACTIVO", "Ya tiene un factor de este tipo: revoquelo antes de inscribir otro.");
        }
    }

    private static FactorMfaResponse respuesta(FactorMfa f) {
        return new FactorMfaResponse(f.id(), f.tipo(), f.estado(), f.creadoAt(), f.confirmadoAt(), f.ultimoUsoAt());
    }

    private void enviarOInvalidar(UUID id, UUID orgId, Usuario u, String codigo, Instant ahora) {
        try {
            mailer.enviar(u.getCorreo(), codigo, vigencia);
        } catch (MfaEnvioException e) {
            desafios.invalidar(id, ahora);
            auditoria.registrar(orgId, u.getId(), "MFA_ENVIO_FALLIDO", "desafio", id, e.codigo());
            log.error("MFA: fallo de envio SMTP desafio={} codigo={}", id, e.codigo());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MFA_ENVIO_FALLIDO",
                    "No se pudo enviar el codigo de verificacion. Intente mas tarde.");
        }
    }

    /** Auditoria acotada por organizacion y ventana (la tabla es append-only): el exceso se resume en un solo evento. */
    private void auditarFalloAcotado(UUID orgId, UUID usuarioId, String entidad, UUID entidadId, String motivo) {
        if (limitador.reservar("audmfa:" + orgId, MAX_AUDITORIA_FALLOS_POR_ORG) == 0) {
            auditoria.registrar(orgId, usuarioId, "MFA_FALLIDO", entidad, entidadId, motivo);
        } else if (limitador.reservar("audmfares:" + orgId, 1) == 0) {
            auditoria.registrar(orgId, null, "MFA_FALLIDO_LIMITADO", "organizacion", orgId, "LIMITE_AUDITORIA_ALCANZADO");
        }
    }

    private ApiException falloDesafio(Desafio d, String motivo) {
        auditarFalloAcotado(d.organizacionId(), d.usuarioId(), "desafio", d.id(), motivo);
        return invalido();
    }

    /** Reserva un cupo; si la clave esta agotada responde 429 con la espera REAL restante de la ventana (Retry-After). */
    private void limitar(String clave, int maximo) {
        long espera = limitador.reservar(clave, maximo);
        if (espera > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", espera);
        }
    }

    private static ApiException invalido() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "MFA_INVALIDO", "Codigo invalido o vencido.");
    }

    /** En operaciones con sesion (confirmaciones) un 401 cerraria la sesion del cliente: se usa 400. */
    private static ApiException codigoIncorrecto() {
        return new ApiException(HttpStatus.BAD_REQUEST, "MFA_CODIGO_INCORRECTO", "Codigo invalido o vencido.");
    }
}
