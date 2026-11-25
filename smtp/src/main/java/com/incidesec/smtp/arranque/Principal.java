package com.incidesec.smtp.arranque;

import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.politicas.ClasificadorPoliticas;
import com.incidesec.smtp.politicas.Politica;
import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.red.ServidorSmtp;

import java.io.IOException;
import java.util.logging.Logger;

/**
 * Punto de entrada: {@code java -jar incidesec-smtp-<version>.jar [--clave=valor ...]}.
 * Códigos de salida propios: 2 configuración inválida, 1 puerto ocupado, 3 cola inutilizable.
 * La durabilidad de la cola NO depende de este *shutdown hook*: sin él (kill -9, corte), la recuperación al arrancar
 * deja la cola coherente.
 */
public final class Principal {

    private Principal() {
    }

    public static void main(String[] args) {
        // Formato de una línea; debe fijarse antes del primer uso de java.util.logging.
        if (System.getProperty("java.util.logging.SimpleFormatter.format") == null) {
            System.setProperty("java.util.logging.SimpleFormatter.format",
                    "%1$tF %1$tT.%1$tL %4$s %3$s - %5$s%6$s%n");
        }
        Configuracion config;
        try {
            config = Configuracion.desdeArgumentos(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Configuracion invalida: " + e.getMessage());
            System.exit(2);
            return;
        }
        Logger log = Logger.getLogger(Principal.class.getName());
        ColaDurable cola = null;
        Aceptacion aceptacion = Aceptacion.SIN_PERSISTENCIA_F1;
        if (config.directorioCola() != null) {
            Politica politica;
            try {
                politica = ClasificadorPoliticas.politicaDe(config.politicas());
            } catch (IOException e) {
                System.err.println("Politica invalida: " + e.getMessage());
                System.exit(2);
                return;
            }
            log.info("politica version=" + politica.version() + " sha256=" + politica.huella() + " reglas="
                    + politica.reglas().size() + " predeterminada=" + politica.predeterminada()
                    + (config.politicas() == null ? " (sin archivo: predeterminada de laboratorio)" : ""));
            for (String conflicto : politica.conflictos()) {
                log.warning("politica: " + conflicto + " (el empate se resuelve por codigo; revisar)");
            }
            try {
                cola = ColaDurable.abrir(config.directorioCola(), new ColaDurable.Limites(config.maxMensajesCola(),
                        config.maxOctetosCola(), config.minLibreOctetos(), config.maxOctetosMensaje()), SistemaArchivos.REAL,
                        new ClasificadorPoliticas(politica));
            } catch (IOException | RuntimeException e) { // NUEVO-06: un error inesperado también sale con 3
                System.err.println("No se pudo abrir la cola: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                System.exit(3);
                return;
            }
            aceptacion = cola;
        }
        ServidorSmtp servidor = new ServidorSmtp(config, aceptacion);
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
        ColaDurable colaFinal = cola;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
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
}
