package com.incidesec.backend.integraciones.repositorio;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Acceso JDBC a evaluaciones_correo (V10, F8). Toda consulta lleva organizacion_id salvo el reclamo del proceso programado (barrido de todas las
 * organizaciones, igual que el barrido de ordenes). Las consultas que usan el guardia de liberacion y la lista de retenidos toleran que V10 aun no este
 * aplicada: sin la tabla no hay evaluaciones.
 */
@Repository
public class EvaluacionCorreoRepositorio {

    /** Estado minimo de una evaluacion para decidir si un correo es liberable. */
    public record Resumen(UUID id, UUID fuenteId, String smtpQueueId, String sha256, String estado, String veredicto, String categoria, String motivos, String clasificacionIa) {
        /** Sin la clasificacion de IA 1 (no hace falta para decidir si es liberable). */
        public Resumen(UUID id, UUID fuenteId, String smtpQueueId, String sha256, String estado, String veredicto, String categoria, String motivos) {
            this(id, fuenteId, smtpQueueId, sha256, estado, veredicto, categoria, motivos, null);
        }

        /** Forma anterior (sin categoria ni motivos): los usos que solo deciden si es liberable no los necesitan. */
        public Resumen(UUID id, UUID fuenteId, String smtpQueueId, String sha256, String estado, String veredicto) {
            this(id, fuenteId, smtpQueueId, sha256, estado, veredicto, null, null, null);
        }
    }

    /** Evaluacion reclamada por el proceso programado. entrada trae el texto (jsonb como texto). */
    public record Trabajo(UUID id, UUID organizacionId, UUID fuenteId, String smtpQueueId, String sha256, UUID senalId, String entrada, int intentos,
            Instant creadaAt, String versionPolitica) {
    }

    /** Fila para el gateway (veredicto DECIDIDA). */
    public record VeredictoFila(UUID id, String smtpQueueId, String sha256, String veredicto, String categoria, String motivos, String versionMotor,
            String gatewayEstado, String gatewayCodigo, UUID tomadaPorCredencial) {
    }

    /** Detalle para la persona (sin el texto del correo). */
    public record Detalle(UUID id, String estado, String categoria, String veredicto, String motivos, String versionMotor, Boolean modeloValidado,
            String gatewayEstado, UUID incidenteId, String incidenteMotivo, Instant decididaAt, String resultadoClasificador, String resultadoLlm) {
    }

    private final JdbcTemplate jdbc;
    private final AtomicBoolean tablaConfirmada = new AtomicBoolean();

    public EvaluacionCorreoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant t(java.sql.ResultSet rs, String c) throws java.sql.SQLException {
        OffsetDateTime v = rs.getObject(c, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    /** Solo se memoriza el SI: una base sin V10 se vuelve a comprobar en cada llamada (barato). */
    public boolean existeTabla() {
        if (tablaConfirmada.get()) return true;
        boolean r = Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.evaluaciones_correo') IS NOT NULL", Boolean.class));
        if (r) tablaConfirmada.set(true);
        return r;
    }

    // ------------------------------------------------------------------------------------------------------------ ingesta

    /** Vacio si ya existia una evaluacion de ese mensaje (uq_evaluaciones_correo_mensaje). */
    public Optional<UUID> insertar(UUID org, UUID fuenteId, String cola, String sha256, String versionPolitica, String entradaJson) {
        return jdbc.query("""
                INSERT INTO evaluaciones_correo (organizacion_id, fuente_id, smtp_queue_id, sha256, version_politica, entrada)
                VALUES (?, ?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (organizacion_id, fuente_id, smtp_queue_id) DO NOTHING RETURNING id
                """, (rs, n) -> rs.getObject(1, UUID.class), org, fuenteId, cola, sha256, versionPolitica, entradaJson).stream().findFirst();
    }

    /** Retencion EFECTIVA: el motor decidio RETENER_* y el gateway ya lo aplico (no es la decision tecnica inicial del gateway). */
    public boolean retencionAplicada(UUID org, UUID fuenteId, String cola) {
        if (!existeTabla()) return false;
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM evaluaciones_correo WHERE organizacion_id = ? AND fuente_id = ? AND smtp_queue_id = ? AND estado = 'DECIDIDA'
                                  AND veredicto IN ('RETENER_LIBERABLE', 'RETENER_NO_LIBERABLE') AND gateway_estado = 'APLICADO')
                """, Boolean.class, org, fuenteId, cola));
    }

    public Optional<Resumen> porCola(UUID org, UUID fuenteId, String cola) {
        if (!existeTabla()) return Optional.empty();
        return jdbc.query("""
                SELECT id, fuente_id, smtp_queue_id, sha256, estado, veredicto, categoria, motivos::text FROM evaluaciones_correo
                 WHERE organizacion_id = ? AND fuente_id = ? AND smtp_queue_id = ?
                """, (rs, n) -> new Resumen(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4).strip(), rs.getString(5), rs.getString(6),
                        rs.getString(7), rs.getString(8)),
                org, fuenteId, cola).stream().findFirst();
    }

    /** Evaluaciones de varias colas de la organizacion (lista de retenidos). */
    public List<Resumen> porColas(UUID org, List<String> colas) {
        if (colas.isEmpty() || !existeTabla()) return List.of();
        return jdbc.query("""
                SELECT id, fuente_id, smtp_queue_id, sha256, estado, veredicto, categoria, motivos::text,
                       CASE WHEN resultado_clasificador IS NULL THEN NULL WHEN jsonb_exists(resultado_clasificador, 'categoria') THEN resultado_clasificador->>'categoria' ELSE 'ABSTIENE' END
                  FROM evaluaciones_correo
                 WHERE organizacion_id = ? AND smtp_queue_id = ANY (?::text[])
                """, (rs, n) -> new Resumen(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4).strip(), rs.getString(5), rs.getString(6),
                        rs.getString(7), rs.getString(8), rs.getString(9)),
                org, colas.toArray(new String[0]));
    }

    // -------------------------------------------------------------------------------------------- proceso programado

    /**
     * Reclama la siguiente evaluacion vencida (PENDIENTE, o EN_PROCESO cuyo arrendamiento vencio: el proceso que la tomo murio). SKIP LOCKED: varias
     * instancias no la toman dos veces. La deja EN_PROCESO con proximo_intento_at = ahora + arrendamiento. Debe ejecutarse en una transaccion.
     */
    public Optional<Trabajo> reclamar(int arrendamientoSegundos) {
        Optional<Trabajo> t = jdbc.query("""
                SELECT id, organizacion_id, fuente_id, smtp_queue_id, sha256, senal_id, entrada::text, intentos, creada_at, version_politica
                  FROM evaluaciones_correo
                 WHERE estado IN ('PENDIENTE', 'EN_PROCESO') AND proximo_intento_at <= now()
                 ORDER BY proximo_intento_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (rs, n) -> new Trabajo(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getString(5).strip(), rs.getObject(6, UUID.class), rs.getString(7), rs.getInt(8), t(rs, "creada_at"), rs.getString(10))).stream().findFirst();
        t.ifPresent(x -> jdbc.update("UPDATE evaluaciones_correo SET estado = 'EN_PROCESO', proximo_intento_at = now() + ? * interval '1 second' WHERE id = ?",
                arrendamientoSegundos, x.id()));
        return t;
    }

    /** La senal FILTRADO mas antigua de ese mensaje (cola) en la fuente. Una evaluacion no se decide sin senal: todo correo decidido queda trazado. */
    public Optional<UUID> senalDe(UUID org, UUID fuenteId, String cola) {
        return jdbc.query("""
                SELECT c.senal_id FROM senales_correo c JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id AND s.deleted_at IS NULL
                 WHERE c.organizacion_id = ? AND c.fuente_id = ? AND c.smtp_queue_id = ? AND s.payload_original->>'fase' = 'FILTRADO'
                 ORDER BY s.fecha_evento, s.id LIMIT 1
                """, (rs, n) -> rs.getObject(1, UUID.class), org, fuenteId, cola).stream().findFirst();
    }

    public void enlazarSenal(UUID org, UUID id, UUID senalId) {
        jdbc.update("UPDATE evaluaciones_correo SET senal_id = ? WHERE organizacion_id = ? AND id = ? AND senal_id IS NULL", senalId, org, id);
    }

    /** Vuelve a PENDIENTE para dentro de {@code segundos} y fija los intentos consumidos. */
    public void reprogramar(UUID org, UUID id, int intentos, int segundos) {
        jdbc.update("UPDATE evaluaciones_correo SET estado = 'PENDIENTE', intentos = ?, proximo_intento_at = now() + ? * interval '1 second' "
                + "WHERE organizacion_id = ? AND id = ? AND estado = 'EN_PROCESO'", intentos, segundos, org, id);
    }

    /**
     * Cierra la evaluacion (DECIDIDA o INCIERTA) solo desde EN_PROCESO y elimina texto y urls de la entrada (privacidad: quedan hash y metadatos).
     * 0 = otra instancia ya la cerro.
     */
    public int cerrar(UUID org, UUID id, String estado, UUID senalId, int intentos, String clasificadorJson, String llmJson, String categoria, String veredicto,
            String motivosJson, String versionMotor, Boolean modeloValidado) {
        return cerrar(org, id, estado, senalId, intentos, clasificadorJson, llmJson, categoria, veredicto, motivosJson, versionMotor, modeloValidado, false);
    }

    /**
     * conservarTexto = true SOLO en motor-correo-v2: el texto y las URLs se conservan hasta que Nexo genere la explicacion (o venza el plazo) y entonces se eliminan
     * ({@link #guardarExplicacion}); el veredicto ya esta cerrado y no depende de ese texto.
     */
    public int cerrar(UUID org, UUID id, String estado, UUID senalId, int intentos, String clasificadorJson, String llmJson, String categoria, String veredicto,
            String motivosJson, String versionMotor, Boolean modeloValidado, boolean conservarTexto) {
        return jdbc.update("""
                UPDATE evaluaciones_correo
                   SET estado = ?, senal_id = COALESCE(?::uuid, senal_id), intentos = ?,
                       entrada = CASE WHEN ? THEN entrada ELSE entrada - 'texto' - 'urls' END,
                       resultado_clasificador = ?::jsonb, resultado_llm = ?::jsonb, categoria = ?, veredicto = ?, motivos = ?::jsonb,
                       version_motor = ?, modelo_validado = ?, gateway_estado = CASE WHEN ?::text IS NULL THEN 'NO_APLICA' ELSE 'PENDIENTE' END,
                       decidida_at = now(), proximo_intento_at = now()
                 WHERE organizacion_id = ? AND id = ? AND estado = 'EN_PROCESO'
                """, estado, senalId, intentos, conservarTexto, clasificadorJson, llmJson, categoria, veredicto, motivosJson, versionMotor, modeloValidado, veredicto, org, id);
    }

    /** Estado de la evaluacion de una cola (sin texto, categoria ni motivos): lo justo para saber si ya es terminal. */
    public record EstadoCola(String smtpQueueId, String estado, String veredicto) {
    }

    public List<EstadoCola> estadosPorCola(UUID org, UUID fuenteId, List<String> colas) {
        if (colas.isEmpty()) return List.of();
        String marcas = String.join(",", java.util.Collections.nCopies(colas.size(), "?"));
        java.util.List<Object> p = new java.util.ArrayList<>(List.of(org, fuenteId));
        p.addAll(colas);
        return jdbc.query("SELECT smtp_queue_id, estado, veredicto FROM evaluaciones_correo WHERE organizacion_id = ? AND fuente_id = ? AND smtp_queue_id IN (" + marcas
                + ") ORDER BY smtp_queue_id", (rs, n) -> new EstadoCola(rs.getString(1).strip(), rs.getString(2), rs.getString(3)), p.toArray());
    }

    // ---------------------------------------------------------------------------------------------- explicacion de Nexo (motor-correo-v2)

    /** Una decision ya cerrada cuya explicacion esta pendiente. El texto sigue en {@code entrada} hasta que se genere o venza el plazo. */
    public record Explicable(UUID id, UUID organizacionId, String smtpQueueId, String entrada, String estado, String categoria, String veredicto, String motivos,
            String resultadoClasificador, Instant decididaAt) {
    }

    /**
     * Reclama (con arrendamiento) UNA explicacion pendiente: estado terminal, {@code resultado_llm.explicacion_estado = PENDIENTE} y fecha de reintento vencida.
     * Usa {@code proximo_intento_at}, que tras cerrar ya no sirve a la evaluacion. No toca veredicto, categoria ni gateway.
     */
    public Optional<Explicable> reclamarExplicacion(int arrendamientoSegundos) {
        Optional<Explicable> x = jdbc.query("""
                SELECT id, organizacion_id, smtp_queue_id, entrada::text, estado, categoria, veredicto, motivos::text, resultado_clasificador::text, decidida_at
                  FROM evaluaciones_correo
                 WHERE estado IN ('DECIDIDA', 'INCIERTA') AND resultado_llm->>'explicacion_estado' = 'PENDIENTE' AND proximo_intento_at <= now()
                 ORDER BY decidida_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (rs, n) -> new Explicable(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getString(7), rs.getString(8), rs.getString(9), t(rs, "decidida_at"))).stream().findFirst();
        x.ifPresent(e -> jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() + ? * interval '1 second' WHERE organizacion_id = ? AND id = ?",
                arrendamientoSegundos, e.organizacionId(), e.id()));
        return x;
    }

    /** Guarda la explicacion (o su vencimiento) y elimina texto y URLs. Solo si sigue PENDIENTE: no pisa una explicacion ya generada. */
    public int guardarExplicacion(UUID org, UUID id, String resultadoLlmJson) {
        return jdbc.update("""
                UPDATE evaluaciones_correo SET resultado_llm = ?::jsonb, entrada = entrada - 'texto' - 'urls', proximo_intento_at = now()
                 WHERE organizacion_id = ? AND id = ? AND resultado_llm->>'explicacion_estado' = 'PENDIENTE'
                """, resultadoLlmJson, org, id);
    }

    public void reprogramarExplicacion(UUID org, UUID id, int segundos) {
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() + ? * interval '1 second' WHERE organizacion_id = ? AND id = ? "
                + "AND resultado_llm->>'explicacion_estado' = 'PENDIENTE'", segundos, org, id);
    }

    // ---------------------------------------------------------------------------------------------- incidente automatico

    public boolean usuarioActivo(UUID org, UUID usuarioId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM usuarios WHERE organizacion_id = ? AND id = ? AND activo AND deleted_at IS NULL)", Boolean.class, org, usuarioId));
    }

    public boolean categoriaVigente(UUID org, UUID categoriaId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM categorias_incidente WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)", Boolean.class, org, categoriaId));
    }

    /** Bloquea la evaluacion y dice si aun debe decidirse el incidente (DECIDIDA, BLOQUEAR, sin incidente ni motivo previo). */
    public boolean incidentePendiente(UUID org, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM evaluaciones_correo WHERE organizacion_id = ? AND id = ? AND estado = 'DECIDIDA' AND veredicto = 'BLOQUEAR'
                                  AND incidente_id IS NULL AND incidente_motivo IS NULL AND senal_id IS NOT NULL)
                """, Boolean.class, org, id));
    }

    public void enlazarIncidente(UUID org, UUID id, UUID incidenteId) {
        jdbc.update("UPDATE evaluaciones_correo SET incidente_id = ? WHERE organizacion_id = ? AND id = ? AND incidente_id IS NULL", incidenteId, org, id);
    }

    public void motivoIncidente(UUID org, UUID id, String motivo) {
        jdbc.update("UPDATE evaluaciones_correo SET incidente_motivo = ? WHERE organizacion_id = ? AND id = ? AND incidente_id IS NULL", motivo, org, id);
    }

    /** La senal pasa a ASOCIADA salvo que una persona ya la descartara o la marcara falso positivo. */
    public void senalAsociada(UUID org, UUID senalId) {
        jdbc.update("UPDATE senales SET estado = 'ASOCIADA' WHERE organizacion_id = ? AND id = ? AND estado IN ('PENDIENTE', 'REVISADA')", org, senalId);
    }

    // ------------------------------------------------------------------------------------------------------- gateway

    private static VeredictoFila veredicto(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new VeredictoFila(rs.getObject("id", UUID.class), rs.getString("smtp_queue_id"), rs.getString("sha256").strip(), rs.getString("veredicto"),
                rs.getString("categoria"), rs.getString("motivos"), rs.getString("version_motor"), rs.getString("gateway_estado"), rs.getString("gateway_codigo"),
                rs.getObject("tomada_por_credencial", UUID.class));
    }

    private static final String SELECT_VEREDICTO = """
            SELECT id, smtp_queue_id, sha256, veredicto, categoria, motivos::text AS motivos, version_motor, gateway_estado, gateway_codigo, tomada_por_credencial
              FROM evaluaciones_correo
            """;

    /**
     * Veredictos de ESA fuente que el gateway debe aplicar: los PENDIENTE (pasan a EN_PROCESO a nombre de esa credencial) y los EN_PROCESO que ya tomo esa
     * misma credencial (reintento tras una confirmacion perdida). Los tomados por otra credencial no se entregan. Maximo 50.
     */
    public List<VeredictoFila> tomar(UUID org, UUID fuenteId, UUID credencial) {
        List<VeredictoFila> l = jdbc.query(SELECT_VEREDICTO + """
                 WHERE organizacion_id = ? AND fuente_id = ? AND estado = 'DECIDIDA' AND veredicto IS NOT NULL
                   AND (gateway_estado = 'PENDIENTE' OR (gateway_estado = 'EN_PROCESO' AND tomada_por_credencial = ?))
                 ORDER BY decidida_at, id LIMIT 50 FOR UPDATE
                """, EvaluacionCorreoRepositorio::veredicto, org, fuenteId, credencial);
        l.stream().filter(v -> v.gatewayEstado().equals("PENDIENTE")).forEach(v -> jdbc.update(
                "UPDATE evaluaciones_correo SET gateway_estado = 'EN_PROCESO', tomada_por_credencial = ?, tomada_at = now() "
                        + "WHERE organizacion_id = ? AND id = ? AND gateway_estado = 'PENDIENTE'", credencial, org, v.id()));
        return l;
    }

    public Optional<VeredictoFila> deFuente(UUID org, UUID fuenteId, UUID id) {
        return jdbc.query(SELECT_VEREDICTO + " WHERE organizacion_id = ? AND fuente_id = ? AND id = ? AND veredicto IS NOT NULL FOR UPDATE",
                EvaluacionCorreoRepositorio::veredicto, org, fuenteId, id).stream().findFirst();
    }

    /** Solo desde EN_PROCESO. 0 = ya no lo estaba. */
    public int finalizarGateway(UUID org, UUID id, String estado, String codigo) {
        return jdbc.update("UPDATE evaluaciones_correo SET gateway_estado = ?, gateway_codigo = ?, aplicada_at = now() "
                + "WHERE organizacion_id = ? AND id = ? AND gateway_estado = 'EN_PROCESO'", estado, codigo, org, id);
    }

    // ---------------------------------------------------------------------------------------------------- persona

    /** Evaluacion del mensaje al que pertenece la senal (la misma cola y fuente; un mensaje con varios destinatarios tiene varias senales y UNA evaluacion). */
    public Optional<Detalle> detalle(UUID org, UUID senalId) {
        if (!existeTabla()) return Optional.empty();
        return jdbc.query("""
                SELECT e.id, e.estado, e.categoria, e.veredicto, e.motivos::text, e.version_motor, e.modelo_validado, e.gateway_estado, e.incidente_id,
                       e.incidente_motivo, e.decidida_at, e.resultado_clasificador::text, e.resultado_llm::text
                  FROM senales_correo c
                  JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id AND s.deleted_at IS NULL
                  JOIN evaluaciones_correo e ON e.organizacion_id = c.organizacion_id AND e.fuente_id = c.fuente_id AND e.smtp_queue_id = c.smtp_queue_id
                 WHERE c.organizacion_id = ? AND c.senal_id = ?
                """, (rs, n) -> new Detalle(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                (Boolean) rs.getObject(7), rs.getString(8), rs.getObject(9, UUID.class), rs.getString(10), t(rs, "decidida_at"), rs.getString(12), rs.getString(13)),
                org, senalId).stream().findFirst();
    }
}
