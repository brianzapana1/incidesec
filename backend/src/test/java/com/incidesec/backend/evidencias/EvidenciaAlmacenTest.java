package com.incidesec.backend.evidencias;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.incidesec.backend.evidencias.servicio.EvidenciaAlmacen;
import com.incidesec.backend.seguridad.web.ApiException;

class EvidenciaAlmacenTest {

    @Test
    void rechazaDirectoriosRelativosDentroDelRepositorioOPublicos() {
        assertThrows(IllegalStateException.class, () -> new EvidenciaAlmacen("evidencias"));
        assertThrows(IllegalStateException.class, () -> new EvidenciaAlmacen(Path.of("").toAbsolutePath().resolve("ev").toString()));
        assertThrows(IllegalStateException.class, () -> new EvidenciaAlmacen(Path.of(System.getProperty("java.io.tmpdir"), "www", "ev").toString()));
        assertFalse(new EvidenciaAlmacen("").configurado());
    }

    @Test
    void guardaLeeBorraYNoPermiteLeerFueraDeSuOrganizacionEIncidente(@TempDir Path dir) {
        EvidenciaAlmacen a = new EvidenciaAlmacen(dir.toString());
        UUID org = UUID.randomUUID(), inc = UUID.randomUUID();
        byte[] datos = { 1, 2, 3 };
        String ruta = a.guardar(org, inc, datos);
        assertTrue(ruta.matches(org + "/" + inc + "/[0-9a-f-]{36}\\.dat"));
        assertArrayEquals(datos, a.leer(org, inc, ruta, 100));
        // Otra organizacion u otro incidente con la misma ruta: rechazado
        assertThrows(ApiException.class, () -> a.leer(UUID.randomUUID(), inc, ruta, 100));
        assertThrows(ApiException.class, () -> a.leer(org, UUID.randomUUID(), ruta, 100));
        // Traversal y formatos fuera del patron
        assertThrows(ApiException.class, () -> a.leer(org, inc, org + "/" + inc + "/../../x.dat", 100));
        assertThrows(ApiException.class, () -> a.leer(org, inc, "../../etc/passwd", 100));
        assertThrows(ApiException.class, () -> a.leer(org, inc, null, 100));
        // Tope de memoria: un archivo mayor que el maximo no se carga
        assertEquals("ALMACENAMIENTO_FALLIDO", assertThrows(ApiException.class, () -> a.leer(org, inc, ruta, 2)).getCodigo());
        a.borrar(org, inc, ruta);
        assertNull(a.leer(org, inc, ruta, 100));
        a.borrar(org, inc, ruta); // idempotente
    }

    @Test
    void sinDirectorioResponde503() {
        EvidenciaAlmacen a = new EvidenciaAlmacen("");
        ApiException e = assertThrows(ApiException.class, () -> a.guardar(UUID.randomUUID(), UUID.randomUUID(), new byte[] { 1 }));
        assertEquals("ALMACENAMIENTO_NO_CONFIGURADO", e.getCodigo());
    }

    @Test
    void noDejaTemporalesTrasGuardar(@TempDir Path dir) throws Exception {
        EvidenciaAlmacen a = new EvidenciaAlmacen(dir.toString());
        UUID org = UUID.randomUUID(), inc = UUID.randomUUID();
        a.guardar(org, inc, new byte[] { 9 });
        try (var s = Files.list(dir.resolve(org.toString()).resolve(inc.toString()))) {
            assertTrue(s.noneMatch(p -> p.getFileName().toString().endsWith(".part")));
        }
    }
}
