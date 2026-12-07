package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.incidesec.backend.integraciones.repositorio.CredencialFuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio.Actividad;
import com.incidesec.backend.integraciones.servicio.WazuhPullService.Paso;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;

/**
 * Asistente "Integraciones > Gateway de correo" (D-GW-01). El gateway Postfix/Rspamd se instala y administra FUERA de IncideSec; aqui solo
 * se comprueba, en SOLO LECTURA: configuracion de la fuente CORREO (dominio y nombre del gateway), registros MX publicos del dominio
 * (consulta DNS, nunca se modifican), credencial del colector vigente, fuente activa y recepcion de eventos autenticados por el colector.
 * El estado se DERIVA de esos hechos en cada consulta (no se guarda): PENDIENTE_CONFIGURACION, DNS_NO_VALIDO, ESPERANDO_EVENTOS,
 * OPERATIVO o DEGRADADO. IncideSec nunca libera, borra ni retiene mensajes ni cambia politicas del gateway.
 */
@Service
public class VerificacionGatewayService {

    public record Resultado(String dominio, String gatewayHost, List<String> registrosMx, List<Paso> pasos, Instant ultimoEvento,
            long eventosRecientes, int horasVentana, String estado, String perfil, Instant ultimaComunicacion) {
    }

    // shortcut: sin latido del colector, "operativo" = eventos en las ultimas 24 h; un dominio con poco correo se vera DEGRADADO. Con latido, usarlo.
    static final int VENTANA_HORAS = 24;
    static final int MAX_MX = 20;
    /** Latido: una credencial de la fuente usada en los ultimos 10 minutos prueba que el gateway esta comunicado AHORA, aunque no haya correo reciente. */
    static final Duration LATIDO = Duration.ofMinutes(10);

    private final FuenteRepositorio fuentes;
    private final CredencialFuenteRepositorio credenciales;
    private final IngestaRepositorio ingestas;
    private final AuditoriaService auditoria;
    private final Function<String, List<String>> mx;
    private final Clock reloj;

    @Autowired
    public VerificacionGatewayService(FuenteRepositorio fuentes, CredencialFuenteRepositorio credenciales, IngestaRepositorio ingestas,
            AuditoriaService auditoria) {
        this(fuentes, credenciales, ingestas, auditoria, VerificacionGatewayService::mxSistema, Clock.systemUTC());
    }

    VerificacionGatewayService(FuenteRepositorio fuentes, CredencialFuenteRepositorio credenciales, IngestaRepositorio ingestas,
            AuditoriaService auditoria, Function<String, List<String>> mx, Clock reloj) {
        this.fuentes = fuentes;
        this.credenciales = credenciales;
        this.ingestas = ingestas;
        this.auditoria = auditoria;
        this.mx = mx;
        this.reloj = reloj;
    }

    public Resultado verificar(UsuarioAutenticado actor, UUID fuenteId) {
        UUID org = actor.organizacionId();
        Fila f = fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!f.tipo().equals("CORREO")) throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_VERIFICABLE", "Solo se verifica una fuente CORREO.");
        JsonNode cfg = VinculacionWazuh.leer(f.configuracion());
        String dominio = valido(cfg.path("dominio").asString(null));
        String gateway = valido(cfg.path("gatewayHost").asString(null));
        // Perfil PRIVADO (laboratorio, p. ej. laboratorio-a.test): el correo llega por un canal privado y NO hay MX publico que comprobar; solo exige el dominio. PUBLICO (por defecto): dominio, gateway y MX real.
        boolean privado = "PRIVADO".equals(cfg.path("perfil").asString(null));
        List<Paso> pasos = new ArrayList<>();
        boolean configurada = privado ? dominio != null : dominio != null && gateway != null;
        pasos.add(new Paso("CONFIGURACION", configurada ? "OK" : "FALLO", configurada ? null : privado ? "FALTA_DOMINIO" : "FALTAN_DOMINIO_O_GATEWAY"));

        List<String> registros = List.of();
        boolean dnsOk = false;
        if (!configurada) {
            pasos.add(new Paso("DNS_MX", "OMITIDO", null));
        } else if (privado) {
            dnsOk = true;
            pasos.add(new Paso("DNS_MX", "OMITIDO", "PERFIL_PRIVADO_SIN_MX_PUBLICO"));
        } else {
            List<String> r = mx.apply(dominio);
            if (r == null) {
                pasos.add(new Paso("DNS_MX", "FALLO", "DNS_NO_DISPONIBLE"));
            } else {
                registros = r.stream().limit(MAX_MX).toList();
                dnsOk = registros.contains(gateway);
                pasos.add(new Paso("DNS_MX", dnsOk ? "OK" : "FALLO", dnsOk ? null : registros.isEmpty() ? "SIN_MX" : "MX_NO_APUNTA_AL_GATEWAY"));
            }
        }
        // H-INT-13: solo cuenta la clave de INGESTA; una clave POLITICAS u ORDENES no permite enviar eventos
        boolean credencial = credenciales.contarVigentes(org, f.id(), "INGESTA") > 0;
        pasos.add(new Paso("CREDENCIAL_COLECTOR", credencial ? "OK" : "FALLO", credencial ? null : "SIN_CREDENCIAL_VIGENTE"));
        pasos.add(new Paso("FUENTE_ACTIVA", f.activa() ? "OK" : "FALLO", f.activa() ? null : "FUENTE_INACTIVA"));

        Instant ahora = Instant.now(reloj);
        Actividad a = ingestas.actividad(org, f.id(), ahora.minus(Duration.ofHours(VENTANA_HORAS)));
        boolean reciente = a.recientes() > 0;
        pasos.add(new Paso("EVENTOS", reciente ? "OK" : "FALLO", reciente ? null : a.ultimoEvento() == null ? "SIN_EVENTOS" : "SIN_EVENTOS_RECIENTES"));

        Instant comunicacion = credenciales.ultimoUsoAutenticado(org, f.id());
        boolean latido = comunicacion != null && comunicacion.isAfter(ahora.minus(LATIDO));
        pasos.add(new Paso("COMUNICACION_ACTUAL", latido ? "OK" : "FALLO", latido ? null : comunicacion == null ? "SIN_USO_DE_CREDENCIAL" : "SIN_COMUNICACION_RECIENTE"));

        String estado;
        if (!configurada || !credencial || !f.activa()) estado = "PENDIENTE_CONFIGURACION";
        else if (!dnsOk) estado = "DNS_NO_VALIDO";
        else if (a.ultimoEvento() == null && !latido) estado = "ESPERANDO_EVENTOS";
        else estado = reciente || latido ? "OPERATIVO" : "DEGRADADO";

        auditoria.registrar(org, actor.usuarioId(), "GATEWAY_VERIFICACION", "fuente_integracion", f.id(), "ESTADO:" + estado);
        return new Resultado(dominio, gateway, registros, List.copyOf(pasos), a.ultimoEvento(), a.recientes(), VENTANA_HORAS, estado, privado ? "PRIVADO" : "PUBLICO", comunicacion);
    }

    private static String valido(String v) {
        return v != null && v.length() <= 253 && FuenteValidador.DOMINIO.matcher(v).matches() ? v : null;
    }

    /** Registros MX publicos (destinos en minusculas, sin punto final); null si el DNS no respondio. Solo consulta. */
    static List<String> mxSistema(String dominio) {
        Hashtable<String, String> env = new Hashtable<>();
        env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        env.put("com.sun.jndi.dns.timeout.initial", "2000");
        env.put("com.sun.jndi.dns.timeout.retries", "1");
        DirContext ctx = null;
        try {
            ctx = new InitialDirContext(env);
            Attribute a = ctx.getAttributes(dominio + ".", new String[] { "MX" }).get("MX");
            List<String> r = new ArrayList<>();
            if (a == null) return r;
            NamingEnumeration<?> e = a.getAll();
            while (e.hasMore() && r.size() < MAX_MX) r.add(destinoMx(String.valueOf(e.next())));
            return r.stream().filter(java.util.Objects::nonNull).toList();
        } catch (javax.naming.NameNotFoundException e) {
            return List.of();
        } catch (NamingException e) {
            return null;
        } finally {
            if (ctx != null) try {
                ctx.close();
            } catch (NamingException ignorada) {
                // sin efecto: solo lectura
            }
        }
    }

    /** "10 mx.ejemplo.com." -> "mx.ejemplo.com"; null si no tiene forma de registro MX. */
    static String destinoMx(String registro) {
        String[] p = registro.strip().split("\\s+");
        if (p.length != 2 || !p[0].matches("\\d{1,5}")) return null;
        String h = p[1].toLowerCase(Locale.ROOT);
        return h.endsWith(".") ? h.substring(0, h.length() - 1) : h;
    }
}
