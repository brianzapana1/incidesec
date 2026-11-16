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

    /** El JAR de este build: target/ o el directorio aislado (-Dincidesec.build.dir), que failsafe pasa en incidesec.jar. */
    private static Path jar() {
        String p = System.getProperty("incidesec.jar");
        return p == null || p.isBlank() ? Path.of(System.getProperty("user.dir"), "target", "backend-0.0.1-SNAPSHOT.jar") : Path.of(p);
    }

    @Test
    void elJarDeTargetEsUnJarEjecutableDeSpringBoot() throws IOException {
        Path jar = jar();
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
        Path jar = jar();
        Path original = Path.of(jar + ".original");
        // spring-boot:repackage deja el JAR ordinario con sufijo .original y reescribe el "normal" como ejecutable (mucho mayor).
        // Sin .original no hubo repackage en este target/: el JAR podria ser un residuo de otra corrida.
        assertTrue(Files.exists(original), "falta " + original + ": spring-boot:repackage no se ejecuto en este target/");
        assertTrue(Files.size(jar) > Files.size(original), "el JAR ejecutable debe incluir las dependencias (mayor que el .original)");
    }

    @Test
    void elJarNoEsAnteriorALosFuentesActuales() throws IOException {
        Path base = Path.of(System.getProperty("user.dir"));
        Path jar = jar();
        long ultimaFuente = Files.getLastModifiedTime(base.resolve("pom.xml")).toMillis();
        try (var fuentes = Files.walk(base.resolve("src").resolve("main"))) {
            ultimaFuente = Math.max(ultimaFuente, fuentes.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.getLastModifiedTime(p).toMillis();
                } catch (IOException e) {
                    return 0L;
                }
            }).max().orElse(0L));
        }
        // Tolerancia de 2 s por la resolucion de marcas de tiempo del sistema de archivos
        assertTrue(Files.getLastModifiedTime(jar).toMillis() + 2000 >= ultimaFuente,
                "el JAR es anterior a pom.xml/src/main: reconstruyalo (`mvn -DskipTests package`) antes de darlo por valido");
    }
}
