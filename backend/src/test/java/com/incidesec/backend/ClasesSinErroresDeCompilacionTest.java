package com.incidesec.backend;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Guardia contra clases con errores de compilacion DIFERIDOS. El compilador de Eclipse (JDT, el que usan VS Code y otros IDE y escribe en target/classes) genera, ante un error de
 * sintaxis o de tipos, una clase que compila "bien" y falla en tiempo de EJECUCION con «Unresolved compilation problem». Maven puede darla por vigente (su fecha es posterior a la del
 * fuente) y empaquetarla: S107.7 llego a producir un artefacto asi. javac nunca genera esas clases; si aparece una aqui, hay que borrar target/classes y compilar con Maven.
 */
class ClasesSinErroresDeCompilacionTest {

    private static final byte[] MARCA = "Unresolved compilation problem".getBytes(StandardCharsets.US_ASCII);

    static boolean contiene(byte[] datos) {
        outer:
        for (int i = 0; i + MARCA.length <= datos.length; i++) {
            for (int j = 0; j < MARCA.length; j++) {
                if (datos[i + j] != MARCA[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    @Test
    void detectaLaMarcaDelCompiladorDeEclipse() {
        assertTrue(contiene(("xx" + "Unresolved compilation problem" + "yy").getBytes(StandardCharsets.US_ASCII)));
        assertTrue(!contiene("clase normal".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void ningunaClaseCompiladaTieneErroresDiferidos() throws Exception {
        Path raiz = Path.of(BackendApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<String> malas;
        try (Stream<Path> s = Files.walk(raiz)) {
            malas = s.filter(p -> p.toString().endsWith(".class")).filter(p -> {
                try {
                    return contiene(Files.readAllBytes(p));
                } catch (Exception e) {
                    return true;
                }
            }).map(p -> raiz.relativize(p).toString()).toList();
        }
        assertTrue(malas.isEmpty(), "Clases con «Unresolved compilation problem» (generadas por un IDE, no por javac): " + malas
                + ". Borre backend/target/classes y recompile con Maven.");
    }
}
