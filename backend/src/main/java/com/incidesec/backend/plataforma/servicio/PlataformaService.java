package com.incidesec.backend.plataforma.servicio;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Admin;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.mfa.Base32;
import com.incidesec.backend.seguridad.mfa.MfaCripto;
import com.incidesec.backend.seguridad.mfa.Totp;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.servicio.PoliticaPassword;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Plano de PLATAFORMA (SUPERADMIN). Identidad separada de los usuarios de organizacion: su sesion nunca es una SesionAuthentication, asi
 * que ningun endpoint de contenido empresarial (incidentes, evidencias, senales, correos, IA) la acepta.
 * - Autenticacion: contrasena + TOTP SIEMPRE (no existe sesion de plataforma sin segundo factor); anti-reutilizacion atomica del codigo.
 * - Inscripcion (cuenta del bootstrap, PENDIENTE_MFA): contrasena temporal -> semilla TOTP mostrada una vez -> confirmacion con codigo y
 *   contrasena nueva (la temporal deja de servir).
 * - Organizaciones: alta PENDIENTE (organizacion y ADMIN inactivos, sin contrasena utilizable) + invitacion por correo de un solo uso.
 * - Auditoria global en eventos_plataforma: solo ids, dominios y estados; nunca tokens, contrasenas ni codigos.
 */
public class PlataformaService {

    public record Inscripcion(String secretoBase32, String otpauthUri) {
    }

    public record Creada(UUID organizacionId, boolean invitacionEnviada) {
    }

    static final Pattern DOMINIO = Pattern.compile("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$");
    static final Pattern CORREO = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,255}$");
    static final int MAX_INTENTOS = 5;
    /** Ventana para completar el alta (inscribir TOTP y cambiar la contrasena temporal) desde created_at (auditoria 2026-11-13, A1). */
    public static final Duration VENTANA_ALTA = Duration.ofMinutes(60);

    private final PlataformaRepositorio repo;
    private final PasswordEncoder encoder;
    private final MfaCripto cripto;
    private final LimitadorLogin limitador;
    private final TransactionTemplate tx;
    private final EnvioInvitacion envio;
    private final String urlPublica;
    private final Duration vigenciaInvitacion;
    private final Duration vigenciaSesion;
    private final String hashFicticio;

    public PlataformaService(PlataformaRepositorio repo, PasswordEncoder encoder, MfaCripto cripto, LimitadorLogin limitador, TransactionTemplate tx,
            EnvioInvitacion envio, String urlPublica, Duration vigenciaInvitacion, Duration vigenciaSesion) {
        this.repo = repo;
        this.encoder = encoder;
        this.cripto = cripto;
        this.limitador = limitador;
        this.tx = tx;
        this.envio = envio;
        this.urlPublica = urlPublica;
        this.vigenciaInvitacion = vigenciaInvitacion;
        this.vigenciaSesion = vigenciaSesion;
        this.hashFicticio = encoder.encode(Tokens.nuevo()); // para comparar en tiempo similar si el correo no existe
    }

    public long segundosSesion() {
        return vigenciaSesion.toSeconds();
    }

    // ------------------------------------------------------------------------------------------------- autenticacion

    private void limitar(String correo, String ip) {
        // Cupo estricto por correo+IP: un tercero que conoce el correo no bloquea al SUPERADMIN legitimo desde otra IP (auditoria A1).
        // El cupo global por correo es alto (frena el reparto entre muchas IP); el TOTP obligatorio sigue siendo la barrera principal.
        String c = correo.toLowerCase(Locale.ROOT);
        long espera = limitador.reservarTodos(List.of(new LimitadorLogin.Cupo("plat:ci:" + c + "|" + ip, MAX_INTENTOS),
                new LimitadorLogin.Cupo("plat:c:" + c, 50), new LimitadorLogin.Cupo("plat:ip:" + ip, 50)));
        if (espera > 0) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos; espere.", espera);
    }

    private static ApiException credenciales() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "PLATAFORMA_CREDENCIALES_INVALIDAS", "Credenciales o codigo no validos.");
    }

    /** Tope de eventos de fallo por ventana: eventos_plataforma es append-only y un atacante podria llenarla (H-PLA-04 / P-BD-9). */
    static final int MAX_AUDITORIA_FALLOS = 30;

    /**
     * P-BD-9: audita un fallo de autenticacion y devuelve la MISMA respuesta 401 exista o no la cuenta. El detalle solo lleva un motivo
     * fijo (nunca correo, contrasena, codigo ni IP); el administrador_id queda NULL si la cuenta no existe. El exceso se resume en un evento por ventana.
     */
    private ApiException fallo(UUID adminId, String motivo) {
        if (limitador.reservar("aud:plat", MAX_AUDITORIA_FALLOS) == 0) {
            repo.evento(adminId, "SUPERADMIN_LOGIN_FALLIDO", null, "{\"motivo\":\"" + motivo + "\"}");
        } else if (limitador.reservar("audres:plat", 1) == 0) {
            repo.evento(null, "SUPERADMIN_LOGIN_FALLIDO_LIMITADO", null, "{}");
        }
        return credenciales();
    }

    /** H-PLA-04: tras una autenticacion COMPLETA (contrasena + TOTP) se devuelven los cupos, igual que AuthService. Los fallos siguen contando. */
    private void liberarTrasExito(String correo, String ip) {
        String c = correo.toLowerCase(Locale.ROOT);
        limitador.reiniciar("plat:ci:" + c + "|" + ip);
        limitador.reiniciar("plat:c:" + c);
        limitador.liberar("plat:ip:" + ip);
    }

    /** Misma respuesta para correo inexistente o contrasena incorrecta; se compara siempre un hash (tiempo similar). */
    private Admin verificarPassword(String correo, String password) {
        Optional<Admin> a = repo.adminPorCorreo(correo);
        boolean ok = encoder.matches(password, a.map(Admin::passwordHash).orElse(hashFicticio)) && a.isPresent();
        UUID id = a.map(Admin::id).orElse(null);
        if (!ok) throw fallo(id, "CREDENCIALES");
        if ("SUSPENDIDO".equals(a.get().estado())) throw fallo(id, "SUSPENDIDA");
        return a.get();
    }

    /** Una contrasena temporal filtrada no basta pasada la ventana: el alta vencida se renueva solo con un nuevo bootstrap del operador. */
    private void exigirAltaVigente(Admin a) {
        if (a.creadoAt() == null || a.creadoAt().plus(VENTANA_ALTA).isBefore(Instant.now())) {
            repo.evento(a.id(), "SUPERADMIN_ALTA_VENCIDA", null, "{}");
            throw credenciales();
        }
    }

    public Inscripcion inscribir(String correo, String password, String ip) {
        limitar(correo, ip);
        Admin a = verificarPassword(correo, password);
        if (!"PENDIENTE_MFA".equals(a.estado())) {
            throw new ApiException(HttpStatus.CONFLICT, "PLATAFORMA_MFA_YA_ACTIVO", "La cuenta ya tiene el segundo factor activo.");
        }
        exigirAltaVigente(a);
        byte[] secreto = Totp.nuevoSecreto();
        repo.guardarTotpPendiente(a.id(), Base64.getEncoder().encodeToString(cripto.cifrar(secreto, a.id(), a.id())));
        repo.evento(a.id(), "SUPERADMIN_MFA_INSCRIPCION_INICIADA", null, "{}");
        return new Inscripcion(Base32.codificar(secreto), Totp.uri(a.correo(), secreto));
    }

    public void confirmar(String correo, String password, String nuevaPassword, String codigo, String ip) {
        limitar(correo, ip);
        Admin a = verificarPassword(correo, password);
        if (!"PENDIENTE_MFA".equals(a.estado()) || a.totpCifrado() == null) throw fallo(a.id(), "ESTADO");
        exigirAltaVigente(a);
        try {
            PoliticaPassword.validar(nuevaPassword, a.correo());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_DEBIL", "La contrasena nueva no cumple la politica.");
        }
        if (encoder.matches(nuevaPassword, a.passwordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_DEBIL", "La contrasena nueva debe ser distinta de la temporal.");
        }
        long paso = Totp.verificar(cripto.descifrar(Base64.getDecoder().decode(a.totpCifrado()), a.id(), a.id()), codigo, Instant.now(), a.ultimoPaso());
        if (paso < 0 || !repo.confirmarTotp(a.id(), paso, encoder.encode(nuevaPassword))) throw fallo(a.id(), "TOTP");
        liberarTrasExito(correo, ip);
        repo.evento(a.id(), "SUPERADMIN_MFA_ACTIVADO", null, "{}");
    }

    /** Devuelve el token de sesion (solo viaja en la cookie HttpOnly). Exige contrasena + TOTP de una cuenta ACTIVA. */
    public String iniciarSesion(String correo, String password, String codigo, String ip) {
        limitar(correo, ip);
        Admin a = verificarPassword(correo, password);
        if (!"ACTIVO".equals(a.estado()) || a.totpCifrado() == null || codigo == null) throw fallo(a.id(), "ESTADO");
        long paso = Totp.verificar(cripto.descifrar(Base64.getDecoder().decode(a.totpCifrado()), a.id(), a.id()), codigo, Instant.now(), a.ultimoPaso());
        if (paso < 0 || !repo.consumirPaso(a.id(), paso)) throw fallo(a.id(), "TOTP");
        String token = Tokens.nuevo();
        repo.crearSesion(a.id(), Tokens.hash(token), Instant.now().plus(vigenciaSesion), ip);
        liberarTrasExito(correo, ip);
        repo.evento(a.id(), "SUPERADMIN_SESION_INICIADA", null, "{}");
        return token;
    }

    public Optional<Admin> sesion(String token) {
        if (token == null || !Tokens.FORMATO.matcher(token).matches()) return Optional.empty();
        Optional<Admin> a = repo.adminDeSesion(Tokens.hash(token));
        a.ifPresent(x -> repo.tocarSesion(Tokens.hash(token)));
        return a;
    }

    public void cerrarSesion(Admin actor, String token) {
        repo.revocarSesion(Tokens.hash(token));
        repo.evento(actor.id(), "SUPERADMIN_SESION_CERRADA", null, "{}");
    }

    // ------------------------------------------------------------------------------------------------ organizaciones

    public List<PlataformaRepositorio.OrganizacionResumen> organizaciones() {
        return repo.organizaciones(500);
    }

    public Creada crearOrganizacion(Admin actor, String nombre, String dominioCrudo, String correoAdmin, String nombreAdmin) {
        String dominio = dominioCrudo == null ? "" : dominioCrudo.trim().toLowerCase(Locale.ROOT);
        String correo = correoAdmin == null ? "" : correoAdmin.trim().toLowerCase(Locale.ROOT);
        if (!DOMINIO.matcher(dominio).matches()) throw new ApiException(HttpStatus.BAD_REQUEST, "DOMINIO_INVALIDO", "Dominio no valido.");
        if (!CORREO.matcher(correo).matches()) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Correo no valido.");
        String token = Tokens.nuevo();
        UUID[] ids = tx.execute(s -> {
            if (repo.dominioOcupado(dominio)) throw new ApiException(HttpStatus.CONFLICT, "DOMINIO_DUPLICADO", "Ya existe una organizacion con ese dominio.");
            // Contrasena inutilizable: hash de 256 bits aleatorios que nadie conoce; la real la elige el invitado al activar.
            UUID[] r = repo.crearOrganizacionPendiente(nombre.trim(), dominio, correo, nombreAdmin == null || nombreAdmin.isBlank() ? "Administrador" : nombreAdmin.trim(),
                    encoder.encode(Tokens.nuevo()), Permisos.CATALOGO);
            UUID inv = repo.crearInvitacion(r[0], r[1], correo, Tokens.hash(token), Instant.now().plus(vigenciaInvitacion), actor.id());
            repo.evento(actor.id(), "ORGANIZACION_CREADA", r[0], "{\"dominio\":\"" + dominio + "\"}");
            return new UUID[] { r[0], inv };
        });
        return new Creada(ids[0], enviar(actor, ids[0], ids[1], correo, nombre.trim(), token));
    }

    /** Reenvio: invalida los enlaces anteriores y emite uno nuevo. Solo mientras la organizacion no se haya activado. */
    public boolean reenviarInvitacion(Admin actor, UUID org) {
        String token = Tokens.nuevo();
        Object[] r = tx.execute(s -> {
            repo.bloquearOrganizacion(org); // serializa con aceptar(): sin esto, una aceptacion concurrente dejaria una invitacion nueva vigente
            PlataformaRepositorio.Invitacion ultima = repo.ultimaInvitacion(org).orElseThrow(() -> ApiException.noEncontrado("Organizacion"));
            if ("USADA".equals(ultima.estado())) throw new ApiException(HttpStatus.CONFLICT, "INVITACION_YA_USADA", "La organizacion ya fue activada.");
            repo.revocarPendientes(org);
            UUID inv = repo.crearInvitacion(org, ultima.usuarioId(), ultima.correo(), Tokens.hash(token), Instant.now().plus(vigenciaInvitacion), actor.id());
            repo.evento(actor.id(), "INVITACION_REENVIADA", org, "{}");
            return new Object[] { inv, ultima.correo(), ultima.organizacion() };
        });
        return enviar(actor, org, (UUID) r[0], (String) r[1], (String) r[2], token);
    }

    private boolean enviar(Admin actor, UUID org, UUID invitacion, String correo, String organizacion, String token) {
        String enlace = urlPublica + "/activar#t=" + token;
        try {
            envio.enviar(correo, organizacion, enlace, vigenciaInvitacion);
            repo.marcarEnvio(invitacion, "ENVIADO");
            repo.evento(actor.id(), "INVITACION_ENVIADA", org, "{}");
            return true;
        } catch (RuntimeException e) {
            repo.marcarEnvio(invitacion, "FALLIDO");
            repo.evento(actor.id(), "INVITACION_ENVIO_FALLIDO", org, "{}"); // se puede reenviar; el detalle tecnico no se guarda
            return false;
        }
    }

    /**
     * D-F8-PERM-03: concede al rol ADMIN de una organizacion los permisos empresariales del catalogo que aun no tenga (permisos nuevos tras V8/V9, etc.).
     * No toca otros roles, usuarios ni contenido, no crea permisos fuera de {@link Permisos#CATALOGO} y deja un evento de plataforma y uno de auditoria por permiso.
     * Idempotente: una segunda llamada devuelve una lista vacia. El techo de privilegios de los usuarios de la organizacion no cambia.
     */
    public List<String> sincronizarPermisos(Admin actor, UUID org) {
        return tx.execute(s -> {
            UUID rol = repo.rolAdmin(org).orElseThrow(() -> ApiException.noEncontrado("Organizacion"));
            List<String> agregados = repo.sincronizarPermisosAdmin(org, rol, Permisos.CATALOGO);
            repo.evento(actor.id(), "PERMISOS_SINCRONIZADOS", org, "{\"agregados\":" + agregados.size() + "}");
            return agregados;
        });
    }

    /** Suspender o reactivar solo organizaciones ya activadas por su ADMIN; no toca su contenido. */
    public void fijarEstado(Admin actor, UUID org, boolean activa) {
        tx.executeWithoutResult(s -> {
            PlataformaRepositorio.Invitacion ultima = repo.ultimaInvitacion(org).orElseThrow(() -> ApiException.noEncontrado("Organizacion"));
            if (!"USADA".equals(ultima.estado())) {
                throw new ApiException(HttpStatus.CONFLICT, "ORGANIZACION_PENDIENTE", "La organizacion aun no fue activada por su administrador.");
            }
            if (repo.fijarActiva(org, activa) != 1) throw ApiException.noEncontrado("Organizacion");
            repo.evento(actor.id(), activa ? "ORGANIZACION_REACTIVADA" : "ORGANIZACION_SUSPENDIDA", org, "{}");
        });
    }
}
