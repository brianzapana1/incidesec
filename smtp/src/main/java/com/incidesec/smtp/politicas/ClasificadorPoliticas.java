package com.incidesec.smtp.politicas;

import com.incidesec.smtp.analisis.Analisis;
import com.incidesec.smtp.analisis.AnalizadorMensaje;
import com.incidesec.smtp.analisis.Indicador;
import com.incidesec.smtp.autenticacion.Autenticador;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Une el análisis local y la política (F4) con la cola: lee el contenido recibido, lo analiza, evalúa la política y
 * traduce la acción a un estado de la cola o a un rechazo SMTP. Se ejecuta antes del {@code 250}.
 * <ul>
 *   <li>ENTREGAR y ADVERTIR: se acepta con estado {@code PENDIENTE_ENTREGA} (la entrega real es F6).</li>
 *   <li>RETENER: se acepta con estado {@code RETENIDO}.</li>
 *   <li>RECHAZAR: {@code 550 5.7.1}; DIFERIR: {@code 451 4.7.1}. Nada se guarda.</li>
 *   <li>Fallo inesperado del análisis: FALLO CERRADO, se acepta RETENIDO con {@code ERROR_ANALISIS}, para no perderlo
 *       ni entregarlo sin revisar, y para que un mensaje que siempre rompe el análisis no provoque reintentos sin fin.</li>
 *   <li>Fallo al leer el disco: {@code IOException}; la sesión responde 451.</li>
 * </ul>
 */
public final class ClasificadorPoliticas implements ColaDurable.Clasificador {

    private static final Logger LOG = Logger.getLogger(ClasificadorPoliticas.class.getName());
    public static final String RECHAZO = "550 5.7.1 Message rejected by policy";
    public static final String DIFERIDO = "451 4.7.1 Message deferred by policy, try again later";
    /** Regla registrada cuando el suelo de análisis incompleto convierte ENTREGAR o ADVERTIR en RETENER. */
    public static final String SUELO = "SUELO_ANALISIS_INCOMPLETO";
    static final Set<Indicador> INCOMPLETO = Set.of(Indicador.ISC_CABECERA_MALFORMADA, Indicador.ISC_MIME_MALFORMADO,
            Indicador.ISC_LIMITE_ANALISIS, Indicador.ISC_ERROR_ANALISIS);

    private final Supplier<Politica> fuente;
    private final String origen;
    private final BiFunction<byte[], String, Analisis> analizador;

    public ClasificadorPoliticas(Politica politica) {
        this(politica, AnalizadorMensaje::analizar);
    }

    /** Con otro analizador; existe para probar el fallo cerrado ante un error inesperado del análisis. */
    public ClasificadorPoliticas(Politica politica, BiFunction<byte[], String, Analisis> analizador) {
        this(() -> politica, "LOCAL", analizador);
    }

    /**
     * F5: la política vigente se pide a {@code fuente} en cada mensaje (la sincronización con IncideSec la sustituye
     * de forma atómica). {@code origen} queda en {@code decision.politica.origen}: LOCAL (archivo de laboratorio) o
     * INCIDESEC (descargada y confirmada).
     */
    public ClasificadorPoliticas(Supplier<Politica> fuente, String origen, BiFunction<byte[], String, Analisis> analizador) {
        this(fuente, origen, analizador, null);
    }

    /** F7: con autenticación SPF/DKIM/DMARC propia antes de decidir; {@code null} = sin autenticación. */
    public ClasificadorPoliticas(Supplier<Politica> fuente, String origen, BiFunction<byte[], String, Analisis> analizador,
                                 Autenticador autenticador) {
        this.fuente = fuente;
        this.origen = origen;
        this.analizador = analizador;
        this.autenticador = autenticador;
    }

    private final Autenticador autenticador;
    private java.util.function.BooleanSupplier lista = () -> true;
    /** Regla anotada cuando la cache de politicas aun no se sincronizo con IncideSec: el mensaje se difiere (451), nunca se entrega con la predeterminada. */
    public static final String SIN_SINCRONIZAR = "POLITICAS_NO_SINCRONIZADAS";

    /** {@code lista} false = la cache de politicas de IncideSec aun no esta sincronizada: se difiere en vez de decidir con una politica incompleta. */
    public ClasificadorPoliticas conSincronizacion(java.util.function.BooleanSupplier lista) {
        this.lista = lista;
        return this;
    }

    @Override
    public ColaDurable.Clasificacion clasificar(Path contenido, Sobre sobre) throws IOException {
        return clasificar(contenido, sobre, null);
    }

    @Override
    public ColaDurable.Clasificacion clasificar(Path contenido, Sobre sobre, String ipCliente) throws IOException {
        if (!lista.getAsBoolean()) {
            LOG.warning("politica: la cache de politicas de IncideSec aun no esta sincronizada; se difiere el mensaje (451)");
            return new ColaDurable.Clasificacion(null, DIFERIDO, Map.of("decision.regla", SIN_SINCRONIZAR, "decision.politica.origen", origen));
        }
        Politica politica = fuente.get(); // una sola lectura: todo el mensaje se decide con la misma versión
        byte[] datos = Files.readAllBytes(contenido); // como mucho maxOctetosMensaje (≤ 10 MiB)
        Map<String, String> auth = Map.of();
        if (autenticador != null && ipCliente != null) {
            try {
                auth = autenticador.evaluar(datos, ipCliente, sobre.remitente(), sobre.helo());
            } catch (RuntimeException e) { // un fallo propio no se convierte en PASS: queda sin resultado
                LOG.warning("autenticacion: fallo inesperado (" + e.getClass().getSimpleName() + ")");
                auth = Map.of("autenticacion.motivo", "ERROR_INTERNO");
            }
        }
        Map<String, String> resultados = new LinkedHashMap<>();
        for (String k : List.of("spf", "dkim", "dmarc")) {
            if (auth.containsKey("autenticacion." + k)) {
                resultados.put(k, auth.get("autenticacion." + k));
            }
        }
        Analisis analisis;
        Politica.Decision decision;
        try {
            analisis = analizador.apply(datos, sobre.remitente());
            decision = politica.evaluar(analisis, sobre, resultados);
        } catch (RuntimeException e) {
            LOG.warning("politica: fallo inesperado del analisis (" + e.getClass().getSimpleName() + "); se retiene");
            analisis = new Analisis(Set.of(Indicador.ISC_ERROR_ANALISIS), 0, 0, List.of(), 0);
            decision = new Politica.Decision(Accion.RETENER, "ERROR_ANALISIS", politica.version(), politica.huella(), List.of());
        }
        // Suelo no configurable (revisión 2026-11-25, NUEVO-01/02/03): un mensaje que no se pudo analizar entero nunca
        // queda pendiente de entrega; RECHAZAR y DIFERIR, más estrictos, se respetan.
        if ((decision.accion() == Accion.ENTREGAR || decision.accion() == Accion.ADVERTIR)
                && analisis.indicadores().stream().anyMatch(INCOMPLETO::contains)) {
            decision = new Politica.Decision(Accion.RETENER, SUELO, decision.version(), decision.huella(), decision.coincidentes());
        }
        Map<String, String> atributos = new LinkedHashMap<>(analisis.comoAtributos());
        atributos.putAll(decision.comoAtributos());
        atributos.put("decision.politica.origen", origen);
        atributos.putAll(auth);
        LOG.info("politica: accion=" + decision.accion() + " regla=" + decision.regla() + " puntuacion="
                + analisis.puntuacion() + " indicadores=" + atributos.get("analisis.indicadores"));
        return switch (decision.accion()) {
            case ENTREGAR, ADVERTIR -> new ColaDurable.Clasificacion(EstadoMensaje.PENDIENTE_ENTREGA, null, atributos);
            case RETENER -> new ColaDurable.Clasificacion(EstadoMensaje.RETENIDO, null, atributos);
            case RECHAZAR -> new ColaDurable.Clasificacion(null, RECHAZO, atributos);
            case DIFERIR -> new ColaDurable.Clasificacion(null, DIFERIDO, atributos);
        };
    }

    /** Lee una política de laboratorio o devuelve la predeterminada si {@code archivo} es {@code null}. */
    public static Politica politicaDe(Path archivo) throws IOException {
        return politicaDe(archivo, false);
    }

    public static Politica politicaDe(Path archivo, boolean autenticacion) throws IOException {
        if (archivo == null) {
            return Politica.PREDETERMINADA;
        }
        if (Files.isSymbolicLink(archivo) || !Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("archivo de politica ausente o enlazado");
        }
        return Politica.cargar(archivo, autenticacion);
    }
}
