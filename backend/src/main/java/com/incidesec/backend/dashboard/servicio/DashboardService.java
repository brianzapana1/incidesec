package com.incidesec.backend.dashboard.servicio;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.dashboard.repositorio.DashboardRepositorio;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Anterior;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Celda;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Correo;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Grave;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Incidentes;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Pendiente;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Periodo;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Punto;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Resumen;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Riesgos;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Seccion;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Wazuh;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Dashboard de Inicio. La organizacion sale SIEMPRE de la sesion; cada seccion exige su permiso (sin el, SIN_PERMISO y ni siquiera se consulta) y falla de forma aislada (ERROR, no cero).
 * Solo agregados de PostgreSQL: sin numeros estaticos ni aleatorios. El periodo se calcula en la zona horaria de la organizacion (UTC si no hay): HOY, SEMANA (lunes a domingo),
 * MES o PERSONALIZADO (maximo 366 dias). «Periodo» = eventos con su fecha propia (recepcion, retencion, liberacion, bloqueo); «ahora» = pendientes actuales.
 */
@Service
public class DashboardService {

    private static final Logger LOG = LoggerFactory.getLogger(DashboardService.class);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:00");
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final DashboardRepositorio repo;
    private final Clock reloj;

    @Autowired
    public DashboardService(DashboardRepositorio repo) {
        this(repo, Clock.systemUTC());
    }

    /** Para pruebas con un reloj fijo. */
    DashboardService(DashboardRepositorio repo, Clock reloj) {
        this.repo = repo;
        this.reloj = reloj;
    }

    private static ApiException invalida(String m) {
        return new ApiException(HttpStatus.BAD_REQUEST, "PERIODO_INVALIDO", m);
    }

    /** Visible para pruebas: calcula el periodo en una zona dada. */
    public static Periodo periodo(String codigo, LocalDate desde, LocalDate hasta, ZoneId zona, Instant ahora) {
        ZonedDateTime hoy = ahora.atZone(zona).truncatedTo(ChronoUnit.DAYS);
        ZonedDateTime d;
        ZonedDateTime h;
        switch (codigo) {
            case "HOY" -> {
                d = hoy;
                h = hoy.plusDays(1);
            }
            case "SEMANA" -> {
                d = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                h = d.plusWeeks(1);
            }
            case "MES" -> {
                d = hoy.withDayOfMonth(1);
                h = d.plusMonths(1);
            }
            case "PERSONALIZADO" -> {
                if (desde == null || hasta == null) throw invalida("Indique desde y hasta.");
                if (hasta.isBefore(desde)) throw invalida("La fecha final es anterior a la inicial.");
                if (ChronoUnit.DAYS.between(desde, hasta) > 365) throw invalida("El periodo personalizado admite como maximo 366 dias.");
                d = desde.atStartOfDay(zona);
                h = hasta.plusDays(1).atStartOfDay(zona);
            }
            default -> throw invalida("Periodo desconocido.");
        }
        return new Periodo(codigo, d.toInstant(), h.toInstant(), zona.getId(), "HOY".equals(codigo) ? "HORA" : "DIA");
    }

    private static List<Punto> serie(Periodo p, Instant ahora, Map<String, Long> a, Map<String, Long> b, Map<String, Long> c, Map<String, Long> d) {
        ZoneId zona = ZoneId.of(p.zona());
        boolean hora = "HORA".equals(p.granularidad());
        List<Punto> r = new ArrayList<>();
        ZonedDateTime t = p.desde().atZone(zona);
        ZonedDateTime fin = p.hasta().atZone(zona);
        while (t.isBefore(fin) && !t.toInstant().isAfter(ahora)) { // nunca cubos futuros: un cero a futuro no es un dato observado
            String k = (hora ? HORA : DIA).format(t);
            r.add(new Punto(k, a.getOrDefault(k, 0L), b.getOrDefault(k, 0L), c.getOrDefault(k, 0L), d.getOrDefault(k, 0L)));
            t = hora ? t.plusHours(1) : t.plusDays(1);
        }
        return r;
    }

    private static <T> Seccion<T> proteger(String nombre, Supplier<T> s) {
        try {
            return Seccion.ok(s.get());
        } catch (RuntimeException e) {
            LOG.warn("dashboard: la seccion {} fallo ({})", nombre, e.getClass().getSimpleName()); // sin mensaje: puede traer SQL o datos
            return Seccion.error();
        }
    }

    private Pendiente cuenta(String codigo, String ambito, String ruta, Supplier<Long> s) {
        try {
            return new Pendiente(codigo, ambito, s.get(), ruta);
        } catch (RuntimeException e) {
            LOG.warn("dashboard: el pendiente {} fallo ({})", codigo, e.getClass().getSimpleName());
            return new Pendiente(codigo, ambito, null, ruta);
        }
    }

    @Transactional(readOnly = true)
    public Resumen resumen(UsuarioAutenticado actor, Set<String> permisos, String codigo, LocalDate desde, LocalDate hasta) {
        var org = actor.organizacionId();
        ZoneId zona;
        try {
            zona = ZoneId.of(repo.zonaHoraria(org));
        } catch (RuntimeException e) {
            zona = ZoneId.of("UTC");
        }
        Instant ahora = reloj.instant();
        Periodo p = periodo(codigo == null ? "MES" : codigo, desde, hasta, zona, ahora);
        String u = "HORA".equals(p.granularidad()) ? "hour" : "day";
        String z = p.zona();
        boolean senales = permisos.contains("PERM_SENALES_LEER");
        boolean incidentes = permisos.contains("PERM_INCIDENTES_LEER");
        boolean riesgos = permisos.contains("PERM_RIESGOS_LEER");

        Seccion<Correo> correo = !senales ? Seccion.sinPermiso() : proteger("correo", () -> {
            var recibidos = repo.recibidosPorCubo(org, p.desde(), p.hasta(), u, z);
            var retenciones = repo.retencionesPorCubo(org, p.desde(), p.hasta(), u, z);
            var liberados = repo.liberadosPorCubo(org, p.desde(), p.hasta(), u, z);
            var bloqueados = repo.bloqueadosPorCubo(org, p.desde(), p.hasta(), u, z);
            return new Correo(suma(recibidos), repo.entregadosDirectos(org, p.desde(), p.hasta()), repo.advertencias(org, p.desde(), p.hasta()), suma(retenciones), suma(liberados),
                    repo.entregadosTrasLiberacion(org, p.desde(), p.hasta()), suma(bloqueados), repo.noLiberables(org, p.desde(), p.hasta()), repo.inciertos(org, p.desde(), p.hasta()),
                    repo.erroresDeLiberacion(org, p.desde(), p.hasta()), repo.pendientesEvaluacionAhora(org), repo.retenidosAhora(org), serie(p, ahora, recibidos, retenciones, liberados, bloqueados),
                    repo.tratamientos(org, p.desde(), p.hasta()), repo.categorias(org, p.desde(), p.hasta()));
        });

        Seccion<Incidentes> inc = !incidentes ? Seccion.sinPermiso() : proteger("incidentes", () -> new Incidentes(repo.incidentesAbiertos(org), repo.incidentesAbiertosPeriodo(org, p.desde(), p.hasta()),
                repo.incidentesCerradosPeriodo(org, p.desde(), p.hasta()), repo.incidentesSinResponsable(org), repo.incidentesCriticosAbiertos(org), repo.incidentesMios(org, actor.usuarioId()),
                repo.incidentesPorEstado(org), repo.incidentesPorCriticidad(org), repo.incidentesPorCategoria(org), repo.incidentesPorProcedencia(org),
                serie(p, ahora, repo.incidentesAbiertosPorCubo(org, p.desde(), p.hasta(), u, z), repo.incidentesCerradosPorCubo(org, p.desde(), p.hasta(), u, z), Map.of(), Map.of()),
                repo.graves(org).stream().map(g -> new Grave(g.id(), g.codigo(), g.titulo(), g.estado(), g.nivel(), g.sinResponsable())).toList()));

        Seccion<Riesgos> rie = !riesgos ? Seccion.sinPermiso() : proteger("riesgos", () -> new Riesgos(repo.riesgosPorNivel(org),
                repo.riesgosCeldas(org).stream().map(c -> new Celda(c.p(), c.i(), c.nivel(), c.cantidad())).toList(), repo.incidentesAbiertosSinEvaluar(org),
                repo.evaluacionesPeriodo(org, p.desde(), p.hasta()), repo.modeloVigente(org), repo.registroRiesgos(org)));

        Seccion<Wazuh> waz = !senales ? Seccion.sinPermiso() : proteger("wazuh", () -> {
            var ag = repo.agentes(org);
            return new Wazuh(repo.wazuhAlertasPeriodo(org, p.desde(), p.hasta()), repo.wazuhPendientes(org), repo.wazuhUltimaSincronizacion(org), repo.wazuhPorSeveridad(org, p.desde(), p.hasta()),
                    serie(p, ahora, repo.wazuhPorCubo(org, p.desde(), p.hasta(), u, z), Map.of(), Map.of(), Map.of()), ag, ag.values().stream().mapToLong(Long::longValue).sum(),
                    repo.wazuhPorSospecha(org, p.desde(), p.hasta()), repo.wazuhIncidentesDerivados(org, p.desde(), p.hasta()), serieSospecha(p, ahora, repo.wazuhSospechaPorCubo(org, p.desde(), p.hasta(), u, z)),
                    repo.wazuhReglas(org, p.desde(), p.hasta(), 8));
        });

        List<Pendiente> atencion = new ArrayList<>();
        if (senales) {
            atencion.add(cuenta("CORREOS_PENDIENTES_EVALUACION", "ORGANIZACION", "/correo/retenidos", () -> repo.pendientesEvaluacionAhora(org)));
            atencion.add(cuenta("CORREOS_RETENIDOS_PENDIENTES", "ORGANIZACION", "/correo/retenidos", () -> repo.retenidosAhora(org)));
            if (permisos.contains("PERM_CORREO_LIBERAR_APROBAR")) atencion.add(cuenta("SOLICITUDES_POR_APROBAR", "ORGANIZACION", "/correo/retenidos", () -> repo.solicitudesPorAprobar(org, actor.usuarioId())));
            atencion.add(cuenta("ORDENES_PENDIENTES_EJECUCION", "ORGANIZACION", "/correo/retenidos", () -> repo.ordenesPendientesDeEjecucion(org)));
            atencion.add(cuenta("ORDENES_FALLIDAS_7D", "ORGANIZACION", "/correo/retenidos", () -> repo.ordenesFallidasRecientes(org, ahora.minus(7, ChronoUnit.DAYS))));
            atencion.add(cuenta("SENALES_SIN_REVISAR", "ORGANIZACION", "/senales?estado=PENDIENTE", () -> repo.senalesPendientes(org)));
        }
        if (incidentes) {
            atencion.add(cuenta("INCIDENTES_CRITICOS_ABIERTOS", "ORGANIZACION", riesgos ? "/riesgos?nivel=CRITICO" : "/incidentes", () -> repo.incidentesCriticosAbiertos(org)));
            atencion.add(cuenta("INCIDENTES_SIN_RESPONSABLE", "ORGANIZACION", "/incidentes", () -> repo.incidentesSinResponsable(org)));
            atencion.add(cuenta("INCIDENTES_MIOS", "PERSONAL", "/incidentes", () -> repo.incidentesMios(org, actor.usuarioId())));
        }
        if (riesgos) atencion.add(cuenta("RIESGOS_SIN_EVALUAR", "ORGANIZACION", "/riesgos", () -> repo.incidentesAbiertosSinEvaluar(org)));

        Periodo ant = anterior(p, zona);
        Anterior comparacion = new Anterior(ant, senales ? contar(() -> suma(repo.recibidosPorCubo(org, ant.desde(), ant.hasta(), u, z))) : null,
                senales ? contar(() -> suma(repo.retencionesPorCubo(org, ant.desde(), ant.hasta(), u, z))) : null, senales ? contar(() -> suma(repo.liberadosPorCubo(org, ant.desde(), ant.hasta(), u, z))) : null,
                senales ? contar(() -> suma(repo.bloqueadosPorCubo(org, ant.desde(), ant.hasta(), u, z))) : null, senales ? contar(() -> repo.wazuhAlertasPeriodo(org, ant.desde(), ant.hasta())) : null,
                senales ? contar(() -> { var m = repo.wazuhPorSospecha(org, ant.desde(), ant.hasta()); return m.getOrDefault("SOSPECHOSA", 0L) + m.getOrDefault("ALTA", 0L); }) : null,
                incidentes ? contar(() -> repo.incidentesAbiertosPeriodo(org, ant.desde(), ant.hasta())) : null, incidentes ? contar(() -> repo.incidentesCerradosPeriodo(org, ant.desde(), ant.hasta())) : null);
        return new Resumen(p, correo, inc, rie, waz, atencion, ahora, comparacion);
    }

    private static Long contar(Supplier<Long> s) {
        try {
            return s.get();
        } catch (RuntimeException e) {
            LOG.warn("dashboard: un indicador del periodo anterior fallo ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    /** Periodo anterior de igual duracion y misma granularidad. Visible para pruebas. */
    public static Periodo anterior(Periodo p, ZoneId zona) {
        ZonedDateTime d = p.desde().atZone(zona), h = p.hasta().atZone(zona);
        ZonedDateTime ad, ah = d;
        switch (p.codigo()) {
            case "HOY" -> ad = d.minusDays(1);
            case "SEMANA" -> ad = d.minusWeeks(1);
            case "MES" -> ad = d.minusMonths(1);
            default -> ad = d.minusDays(Math.max(1, ChronoUnit.DAYS.between(d, h)));
        }
        return new Periodo(p.codigo(), ad.toInstant(), ah.toInstant(), p.zona(), p.granularidad());
    }

    /** a = informativas, b = sospechosas, c = altas por cubo (hasta ahora). */
    private static List<Punto> serieSospecha(Periodo p, Instant ahora, Map<String, Map<String, Long>> m) {
        Map<String, Long> a = new java.util.HashMap<>(), b = new java.util.HashMap<>(), c = new java.util.HashMap<>();
        m.forEach((k, v) -> { a.put(k, v.getOrDefault("INFORMATIVA", 0L)); b.put(k, v.getOrDefault("SOSPECHOSA", 0L)); c.put(k, v.getOrDefault("ALTA", 0L)); });
        return serie(p, ahora, a, b, c, Map.of());
    }

    private static long suma(Map<String, Long> m) {
        return m.values().stream().mapToLong(Long::longValue).sum();
    }
}
