package com.incidesec.backend.dashboard.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Contrato del dashboard de Inicio. Todo son AGREGADOS calculados en PostgreSQL con la organizacion de la sesion; nunca registros completos.
 * Cada seccion lleva su propio estado: SIN_PERMISO (el usuario no puede verla), ERROR (la consulta fallo: no es lo mismo que cero) u OK.
 */
public final class DashboardDtos {
    private DashboardDtos() {
    }

    /** granularidad: HORA (hoy) o DIA. desde incluido, hasta excluido. */
    public record Periodo(String codigo, Instant desde, Instant hasta, String zona, String granularidad) {
    }

    public record Seccion<T>(String estado, T datos) {
        public static <T> Seccion<T> ok(T datos) {
            return new Seccion<>("OK", datos);
        }

        public static <T> Seccion<T> sinPermiso() {
            return new Seccion<>("SIN_PERMISO", null);
        }

        public static <T> Seccion<T> error() {
            return new Seccion<>("ERROR", null);
        }
    }

    public record Punto(String etiqueta, long a, long b, long c, long d) {
    }

    /**
     * Indicadores del PERIODO (eventos: se pueden superponer) y del AHORA (pendientes actuales).
     * recibidos = mensajes unicos por su primer evento; entregadosDirectos = entrega confirmada sin liberacion ejecutada; liberados = ordenes de liberar EJECUTADAS (fecha de ejecucion);
     * entregadosTrasLiberacion = liberados del periodo con entrega confirmada despues; bloqueados/noLiberables/inciertos salen de la evaluacion; una orden aprobada NO es una entrega.
     * serie: a = recibidos, b = retenciones, c = liberados, d = bloqueados.
     */
    public record Correo(long recibidos, long entregadosDirectos, long advertencias, long retenciones, long liberados, long entregadosTrasLiberacion, long bloqueados, long noLiberables,
            long inciertos, long errores, long pendientesEvaluacionAhora, long retenidosAhora, List<Punto> serie, Map<String, Long> tratamientos, Map<String, Long> categorias) {
    }

    public record Grave(String id, String codigo, String titulo, String estado, String nivel, boolean sinResponsable) {
    }

    /** Los mapas por estado, criticidad, categoria y procedencia son la FOTO actual; abiertosPeriodo/cerradosPeriodo y la serie (a = abiertos, b = cerrados) son del periodo. */
    public record Incidentes(long abiertos, long abiertosPeriodo, long cerradosPeriodo, long sinResponsable, long criticosAbiertos, long mios, Map<String, Long> porEstado,
            Map<String, Long> porCriticidad, Map<String, Long> porCategoria, Map<String, Long> porProcedencia, List<Punto> serie, List<Grave> graves) {
    }

    public record Celda(int probabilidad, int impacto, String nivel, long cantidad) {
    }

    /**
     * Registro persistente de riesgos (V13): conteos reales de riesgos y controles. Los riesgos propuestos aun no aprobados NO cuentan como valoracion; el residual solo existe con un control
     * VERIFICADO y el objetivo es una meta, nunca un residual alcanzado. Nulo si la base no tiene V13.
     */
    public record Registro(long propuestos, long aprobados, long conResidual, long conObjetivo, Map<String, Long> inherentePorNivel, Map<String, Long> residualPorNivel, long controles,
            long controlesVerificados, long planesPendientes, long planesVencidos, long necesitanSeguimiento) {
    }

    /** Foto de la evaluacion VIGENTE de cada incidente (evaluacion de incidente) y, aparte, el registro persistente de riesgos; ambos conteos son independientes y no se suman. */
    public record Riesgos(Map<String, Long> porNivel, List<Celda> celdas, long sinEvaluar, long evaluadosPeriodo, String modelo, Registro registro) {
    }

    /**
     * serie: a = alertas. Severidad tecnica 0-100 por tramos tal como llega (sin renombrarla). alertasPeriodo incluye TODAS las alertas autorizadas (informativas tambien); porSospecha las separa
     * en INFORMATIVA / SOSPECHOSA / ALTA (reglas explicables, no probabilidad de ataque); pendientesRevision solo cuenta las SOSPECHOSA o ALTA aun PENDIENTES; incidentesDerivados = incidentes abiertos en el periodo cuya primera senal es Wazuh.
     */
    public record Wazuh(long alertasPeriodo, long pendientesRevision, Instant ultimaSincronizacion, Map<String, Long> porSeveridad, List<Punto> serie, Map<String, Long> agentes, long agentesTotal,
            Map<String, Long> porSospecha, long incidentesDerivados, List<Punto> serieSospecha, Map<String, Long> reglas) {
    }

    /**
     * Periodo anterior de igual duracion (HOY: ayer; SEMANA: semana previa; MES: mes previo; PERSONALIZADO: el tramo inmediatamente anterior), con los mismos indicadores de eventos para comparar.
     * Un campo null = el usuario no tiene permiso para esa seccion o la consulta fallo (no es cero).
     */
    public record Anterior(Periodo periodo, Long correoRecibidos, Long correoRetenciones, Long correoLiberados, Long correoBloqueados, Long wazuhAlertas, Long wazuhSospechosasOAltas,
            Long incidentesAbiertos, Long incidentesCerrados) {
    }

    /** ambito: PERSONAL (asignado a quien consulta) u ORGANIZACION. cantidad null = la consulta fallo. */
    public record Pendiente(String codigo, String ambito, Long cantidad, String ruta) {
    }

    public record Resumen(Periodo periodo, Seccion<Correo> correo, Seccion<Incidentes> incidentes, Seccion<Riesgos> riesgos, Seccion<Wazuh> wazuh, List<Pendiente> atencion, Instant generadoAt, Anterior anterior) {
    }
}
