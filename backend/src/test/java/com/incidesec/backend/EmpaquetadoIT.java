package com.incidesec.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarFile;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Control de EMPAQUETADO: el JAR que usan los scripts de arranque debe ser un JAR ejecutable de Spring Boot, no un JAR ordinario.
 * Corre en la fase integration-test de failsafe (DESPUES de package + spring-boot:repackage), sin base de datos ni contexto de Spring.
 * Detecta la regresion "no main manifest attribute in backend-0.0.1-SNAPSHOT.jar" (p. ej. un repackage interrumpido que deja el JAR
 * ordinario de maven-jar-plugin en target/). No sustituye a scripts/probar-arranque.ps1, que ademas ARRANCA el JAR.
 */
@Tag("integration")
class EmpaquetadoIT {

    private static final String LANZADOR = "org.springframework.boot.loader.launch.JarLauncher";
    private static final String CLASE_INICIAL = "com.incidesec.backend.BackendApplication";

    @Test
    void elJarDeTargetEsUnJarEjecutableDeSpringBoot() throws IOException {
        Path jar = Path.of(System.getProperty("user.dir"), "target", "backend-0.0.1-SNAPSHOT.jar");
        assertTrue(Files.isRegularFile(jar), "falta " + jar + ": ejecute `mvn package` (o `mvn verify`) antes");
        try (JarFile f = new JarFile(jar.toFile())) {
            Attributes a = f.getManifest().getMainAttributes();
            assertEquals(LANZADOR, a.getValue("Main-Class"),
                    "Main-Class ausente o incorrecta: es un JAR ordinario (falta spring-boot:repackage)");
            assertEquals(CLASE_INICIAL, a.getValue("Start-Class"));
            assertNotNull(f.getEntry("BOOT-INF/classes/" + CLASE_INICIAL.replace('.', '/') + ".class"), "falta BOOT-INF/classes con la clase principal");
            assertTrue(f.stream().anyMatch(e -> e.getName().startsWith("BOOT-INF/lib/") && e.getName().endsWith(".jar")), "falta BOOT-INF/lib (dependencias)");
            assertTrue(f.stream().anyMatch(e -> e.getName().startsWith("BOOT-INF/lib/spring-boot-") && e.getName().endsWith(".jar")), "falta spring-boot en BOOT-INF/lib");
            assertNotNull(f.getEntry("org/springframework/boot/loader/launch/JarLauncher.class"), "falta el cargador de Spring Boot");
            assertTrue(f.getEntry("BOOT-INF/classes/application.properties") != null, "falta application.properties dentro del JAR");
        }
    }

    @Test
    void elJarOrdinarioOriginalNoEsElArtefactoDeArranque() throws IOException {
        Path jar = Path.of(System.getProperty("user.dir"), "target", "backend-0.0.1-SNAPSHOT.jar");
        Path original = Path.of(jar + ".original");
        // spring-boot:repackage conserva el JAR ordinario con sufijo .original; el que lleva el nombre "normal" es el ejecutable (mucho mayor).
        if (Files.exists(original)) {
            assertTrue(Files.size(jar) > Files.size(original), "el JAR ejecutable debe incluir las dependencias (mayor que el .original)");
        }
    }
}
