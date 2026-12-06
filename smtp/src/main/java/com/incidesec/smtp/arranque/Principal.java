package com.incidesec.smtp.arranque;

import com.incidesec.smtp.analisis.AnalizadorMensaje;
import com.incidesec.smtp.autenticacion.Autenticador;
import com.incidesec.smtp.autenticacion.ResolutorDns;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.entrega.EntregaMaildir;
import com.incidesec.smtp.integracion.ClienteIncideSec;
import com.incidesec.smtp.integracion.Evaluaciones;
import com.incidesec.smtp.integracion.Integracion;
import com.incidesec.smtp.integracion.Ordenes;
import com.incidesec.smtp.integracion.Outbox;
import com.incidesec.smtp.integracion.PoliticasRemotas;
import com.incidesec.smtp.politicas.ClasificadorPoliticas;
import com.incidesec.smtp.politicas.Politica;
import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.red.ContextoTls;
import com.incidesec.smtp.red.ServidorSmtp;

import java.io.IOException;
import java.security.GeneralSecurityException;
import javax.net.ssl.SSLSocketFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Punto de entrada: {@code java -jar incidesec-smtp-<version>.jar [--clave=valor ...]}.
 * Códigos de salida propios: 2 configuración inválida, 1 puerto ocupado, 3 cola inutilizable.
 * La durabilidad de la cola NO depende de este *shutdown hook*: sin él (kill -9, corte), la recuperación al arrancar
 * deja la cola coherente, y el outbox, las órdenes y las políticas se reconcilian solos.
 */
public final class Principal {

    /** Versión del servidor; viaja en {@code motivoTecnico} de cada evento (procedencia). */
    public static final String VERSION = "0.8.0-F8";

    private Principal() {
    }

    public static void main(String[] args) {
        // Formato de una línea; debe fijarse antes del primer uso de java.util.logging.
        if (System.getProperty("java.util.logging.SimpleFormatter.format") == null) {
            System.setProperty("java.util.logging.SimpleFormatter.format",
                    "%1$tF %1$tT.%1$tL %4$s %3$s - %5$s%6$s%n");
        }
        Configuracion config;
        Opciones opciones;
        ClienteIncideSec cliente = null;
        try {
            List<List<String>> partes = Opciones.separar(args);
            config = Configuracion.desdeArgumentos(partes.get(0).toArray(String[]::new));
            opciones = Opciones.desdeArgumentos(partes.get(1));
            exigirPerfilPublico(config, opciones);
            if (opciones.incidesecUrl() != null) {
                if (config.directorioCola() == null) {
                    throw new IllegalArgumentException("--incidesec-url requiere --directorio-cola");
                }
                if (config.politicas() != null) {
                    // Una sola fuente de verdad: con IncideSec, la política la administra IncideSec.
                    throw new IllegalArgumentException("--politicas (laboratorio) y --incidesec-url son excluyentes");
                }
                Map<String, String> entorno = System.getenv();
                cliente = new ClienteIncideSec(opciones.incidesecUrl(), ClienteIncideSec.clavesDelEntorno(entorno),
                        ClienteIncideSec.accesoDelEntorno(entorno), Duration.ofMillis(opciones.timeoutMs()));
                if (opciones.evaluacionObligatoria()
                        && !(cliente.tiene(ClienteIncideSec.Ambito.INGESTA) && cliente.tiene(ClienteIncideSec.Ambito.ORDENES))) {
                    // Sin INGESTA no sale la entrada; sin ORDENES no llega el veredicto: nada se entregaría nunca.
                    throw new IllegalArgumentException("--evaluacion-obligatoria requiere las claves INGESTA y ORDENES");
                }
            }
        } catch (IllegalArgumentException e) {
            System.err.println("Configuracion invalida: " + e.getMessage());
            System.exit(2);
            return;
        }
        SSLSocketFactory tls = null;
        Autenticador autenticador = null;
        try {
            if (opciones.almacenTls() != null) { // F7: STARTTLS
                String clave = System.getenv("INCIDESEC_SMTP_TLS_CLAVE");
                if (clave == null || clave.isEmpty()) {
                    throw new IllegalArgumentException("--tls-almacen requiere la variable INCIDESEC_SMTP_TLS_CLAVE");
                }
                tls = ContextoTls.cargar(opciones.almacenTls(), clave.toCharArray());
            }
            if (opciones.autenticacion()) { // F7: SPF, DKIM y DMARC con DNS de laboratorio o del sistema
                ResolutorDns dns = opciones.zonaDns() != null ? ResolutorDns.Zona.cargar(opciones.zonaDns()) : new ResolutorDns.Jndi(3000);
                autenticador = new Autenticador(dns, config.nombreServidor(), Instant::now);
            }
        } catch (IllegalArgumentException | IOException | GeneralSecurityException e) {
            System.err.println("Configuracion invalida (TLS o DNS): " + e.getClass().getSimpleName() + ": " + e.getMessage());
            System.exit(2);
            return;
        }
        Logger log = Logger.getLogger(Principal.class.getName());
        ColaDurable cola = null;
        Integracion integracion = null;
        Aceptacion aceptacion = Aceptacion.SIN_PERSISTENCIA_F1;
        if (config.directorioCola() != null) {
            try {
                cola = abrirCola(config, cliente, autenticador, opciones.evaluacionObligatoria(), log);
            } catch (PoliticaInvalida e) {
                System.err.println("Politica invalida: " + e.getMessage());
                System.exit(2);
                return;
            } catch (IOException | RuntimeException e) { // NUEVO-06: un error inesperado también sale con 3
                System.err.println("No se pudo abrir la cola: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                System.exit(3);
                return;
            }
            aceptacion = cola;
            if (cliente != null || opciones.buzones() != null) {
                try {
                    Outbox outbox = null;
                    if (cliente != null) {
                        outbox = new Outbox(cola, VERSION);
                        cola.observarRechazos(outbox); // los RECHAZAR y DIFERIR también son eventos para IncideSec
                    }
                    Integracion.Paso entrega = null;
                    if (opciones.buzones() != null) { // F6: entrega local de laboratorio
                        EntregaMaildir maildir = new EntregaMaildir(cola, opciones.buzones(), config.nombreServidor(),
                                config.destinatarios(), md -> Autenticador.cabecera(md, config.nombreServidor()), Instant::now);
                        entrega = maildir::ejecutar;
                    }
                    integracion = new Integracion(cliente, cola, outbox, remotas, cliente == null ? null : new Ordenes(cola), entrega,
                            opciones.evaluacionObligatoria() ? new Evaluaciones(cola) : null, opciones.intervaloMs());
                } catch (IOException | IllegalArgumentException e) {
                    System.err.println("No se pudo preparar la integracion o la entrega: " + e.getMessage());
                    cola.close();
                    System.exit(3);
                    return;
                }
            }
        } else if (opciones.buzones() != null || opciones.incidesecUrl() != null) {
            System.err.println("Configuracion invalida: --buzones e --incidesec-url requieren --directorio-cola");
            System.exit(2);
            return;
        }
        ServidorSmtp servidor = new ServidorSmtp(config, aceptacion, tls, opciones.tlsObligatorio());
        try {
            servidor.iniciar();
        } catch (IOException e) {
            System.err.println("No se pudo escuchar en 127.0.0.1:" + config.puerto() + ": " + e.getMessage());
            if (cola != null) {
                cola.close();
            }
            System.exit(1);
            return;
        }
        if (integracion != null) {
            integracion.iniciar();
            if (cliente != null) {
                log.info("integracion con IncideSec activa: " + opciones.incidesecUrl().getScheme() + "://"
                        + opciones.incidesecUrl().getHost() + " (claves: " + ClienteIncideSec.clavesDelEntorno(System.getenv()).keySet() + ")");
            }
            if (opciones.buzones() != null) {
                log.info("entrega local Maildir activa (laboratorio; no es IMAP ni webmail)");
            }
        }
        ColaDurable colaFinal = cola;
        Integracion integracionFinal = integracion;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (integracionFinal != null) {
                integracionFinal.close();
            }
            servidor.close();
            if (colaFinal != null) {
                colaFinal.close();
            }
        }, "smtp-parada"));
        if (cola == null) {
            log.info("modo F1: sin cola durable; todo DATA valido recibe 451 (no se acepta correo)");
        } else {
            log.info("cola durable activa: un DATA valido recibe 250 solo tras el compromiso en disco");
        }
    }

    private static final class PoliticaInvalida extends RuntimeException {
        private static final long serialVersionUID = 1L;

        PoliticaInvalida(String motivo) {
            super(motivo);
        }
    }

    /**
     * F9 (doc 24): escuchar fuera de loopback es recibir de Internet. Solo se admite con todo lo que lo hace defendible:
     * cola durable, STARTTLS, evaluación obligatoria de las dos IA, DNS real con presupuesto y un dominio piloto
     * explícito. Sin perfil público (escucha de loopback) nada cambia respecto de F0–F8.
     */
    public static void exigirPerfilPublico(Configuracion config, Opciones opciones) {
        if (config.escucha() == null || config.escucha().isLoopbackAddress()) {
            return;
        }
        if (config.directorioCola() == null || opciones.almacenTls() == null || !opciones.evaluacionObligatoria()
                || !opciones.dnsSistema() || config.dominiosPiloto().isEmpty()) {
            throw new IllegalArgumentException("perfil publico (--escucha no loopback) requiere --directorio-cola, --tls-almacen, "
                    + "--evaluacion-obligatoria=true, --dns-sistema=true y --dominios-piloto");
        }
    }

    /** Políticas remotas de la última apertura (las usa el trabajador de integración). */
    private static PoliticasRemotas remotas;

    private static ColaDurable abrirCola(Configuracion config, ClienteIncideSec cliente, Autenticador autenticador,
                                         boolean evaluacionObligatoria, Logger log) throws IOException {
        Supplier<Politica> fuente;
        String origen;
        if (cliente != null) {
            java.nio.file.Files.createDirectories(config.directorioCola()); // ColaDurable.abrir restringe los permisos
            remotas = new PoliticasRemotas(config.directorioCola().toAbsolutePath(), SistemaArchivos.REAL, autenticador != null);
            fuente = remotas::actual;
            origen = "INCIDESEC";
        } else {
            Politica politica;
            try {
                politica = ClasificadorPoliticas.politicaDe(config.politicas(), autenticador != null);
            } catch (IOException e) {
                throw new PoliticaInvalida(e.getMessage()); // H-DOC-F5F7-14: configuración, no cola: código 2 como en F4
            }
            log.info("politica version=" + politica.version() + " sha256=" + politica.huella() + " reglas="
                    + politica.reglas().size() + " predeterminada=" + politica.predeterminada()
                    + (config.politicas() == null ? " (sin archivo: predeterminada de laboratorio)" : ""));
            for (String conflicto : politica.conflictos()) {
                log.warning("politica: " + conflicto + " (el empate se resuelve por codigo; revisar)");
            }
            fuente = () -> politica;
            origen = "LOCAL";
        }
        ClasificadorPoliticas porPoliticas = new ClasificadorPoliticas(fuente, origen, AnalizadorMensaje::analizar, autenticador);
        if (cliente != null && remotas != null) porPoliticas.conSincronizacion(remotas::sincronizada);
        ColaDurable.Clasificador clasificador = porPoliticas;
        if (evaluacionObligatoria) {
            clasificador = Evaluaciones.obligatoria(clasificador); // F8: nada pasa a la entrega sin veredicto de IncideSec
            log.info("evaluacion obligatoria: lo aceptado queda PENDIENTE_EVALUACION hasta el veredicto de IncideSec (IA 1 y politica; Nexo solo explica)");
        }
        ColaDurable cola = ColaDurable.abrir(config.directorioCola(), new ColaDurable.Limites(config.maxMensajesCola(),
                config.maxOctetosCola(), config.minLibreOctetos(), config.maxOctetosMensaje()), SistemaArchivos.REAL,
                clasificador);
        return cola;
    }
}
