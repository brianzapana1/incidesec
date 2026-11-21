package com.incidesec.smtp.arranque;

import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.red.ServidorSmtp;

import java.io.IOException;
import java.util.logging.Logger;

/** Punto de entrada: {@code java -jar incidesec-smtp-0.1.0-F1.jar [--clave=valor ...]}. */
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
        ServidorSmtp servidor = new ServidorSmtp(config, Aceptacion.SIN_PERSISTENCIA_F1);
        try {
            servidor.iniciar();
        } catch (IOException e) {
            System.err.println("No se pudo escuchar en 127.0.0.1:" + config.puerto() + ": " + e.getMessage());
            System.exit(1);
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(servidor::close, "smtp-parada"));
        Logger.getLogger(Principal.class.getName()).info(
                "F1 de laboratorio: sin cola durable; todo DATA valido recibe 451 (no se acepta correo)");
    }
}
