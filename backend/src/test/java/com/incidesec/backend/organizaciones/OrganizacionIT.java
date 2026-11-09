package com.incidesec.backend.organizaciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

/** Configuracion de organizacion y logotipo privado: permisos, aislamiento, validacion, auditoria. Solo Incidesec_test. */
class OrganizacionIT extends IntegracionBase {

    /** Directorio privado temporal de la ejecucion (fuera del repositorio). */
    private static final Path LOGOS = crearDirectorio();

    private static Path crearDirectorio() {
        try {
            return Files.createTempDirectory("incidesec-logos-it-");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void logos(DynamicPropertyRegistry registry) {
        registry.add("incidesec.organizacion.logo-directorio", () -> LOGOS.toString());
    }

    private record Actor(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Actor actor(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "ROL_ORG", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Actor(org, u, token(u));
    }

    private Actor admin() throws Exception {
        return actor(crearOrg(), Permisos.ORGANIZACION_CONFIGURAR);
    }

    private static Map<String, Object> cuerpo(String nombre, String primario, String secundario, String modo, String idioma, String zona) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nombreVisible", nombre);
        m.put("colorPrimario", primario);
        m.put("colorSecundario", secundario);
        m.put("modoInterfaz", modo);
        m.put("idioma", idioma);
        m.put("zonaHoraria", zona);
        return m;
    }

    private static Map<String, Object> valido() {
        return cuerpo("Mi Empresa", "#0a7f5c", "#f2a900", "OSCURO", "en-US", "America/La_Paz");
    }

    private ResultActions guardar(Actor a, Object cuerpo) throws Exception {
        return mvc.perform(put("/api/organizacion/configuracion").header("Authorization", "Bearer " + a.token())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo)));
    }

    private ResultActions leer(Actor a) throws Exception {
        return mvc.perform(get("/api/organizacion/configuracion").header("Authorization", "Bearer " + a.token()));
    }

    private ResultActions subir(Actor a, String nombre, String tipo, byte[] datos) throws Exception {
        return mvc.perform(multipart("/api/organizacion/logo").file(new MockMultipartFile("archivo", nombre, tipo, datos))
                .header("Authorization", "Bearer " + a.token()));
    }

    private ResultActions descargar(Actor a) throws Exception {
        return mvc.perform(get("/api/organizacion/logo").header("Authorization", "Bearer " + a.token()));
    }

    private int auditoria(UUID org, String accion) {
        return jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = ?", Integer.class, org, accion);
    }

    private long archivos(UUID org) throws IOException {
        Path d = LOGOS.resolve(org.toString());
        if (!Files.exists(d)) return 0;
        try (Stream<Path> s = Files.list(d)) {
            return s.count();
        }
    }

    // ---------- configuracion ----------

    @Test
    void sinTokenDa401() throws Exception {
        mvc.perform(get("/api/organizacion/configuracion")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/organizacion/configuracion")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/organizacion/logo")).andExpect(status().isUnauthorized());
    }

    @Test
    void sinFilaDevuelveValoresDeLaPlataformaYElNombreDeLaOrganizacionAunSinPermisos() throws Exception {
        Actor lector = actor(crearOrg()); // ningun permiso: leer la propia configuracion no lo exige
        String nombre = jdbc.queryForObject("SELECT nombre FROM organizaciones WHERE id = ?", String.class, lector.org().id());
        leer(lector).andExpect(status().isOk()).andExpect(jsonPath("$.personalizada").value(false))
                .andExpect(jsonPath("$.nombreVisible").value(nombre)).andExpect(jsonPath("$.colorPrimario").value("#1769E0"))
                .andExpect(jsonPath("$.colorSecundario").value("#0FB5CE")).andExpect(jsonPath("$.modoInterfaz").value("CLARO"))
                .andExpect(jsonPath("$.idioma").value("es-BO")).andExpect(jsonPath("$.tieneLogo").value(false));
    }

    @Test
    void actualizarExigePermisoYNoLoOtorgaALosLectores() throws Exception {
        Actor lector = actor(crearOrg(), Permisos.INCIDENTES_LEER);
        guardar(lector, valido()).andExpect(status().isForbidden());
        subir(lector, "l.png", "image/png", ImagenesPrueba.png(10, 10)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/organizacion/logo").header("Authorization", "Bearer " + lector.token())).andExpect(status().isForbidden());
        leer(lector).andExpect(status().isOk()).andExpect(jsonPath("$.personalizada").value(false));
    }

    @Test
    void adminAutorizadoActualizaYQuedaAuditadoConElUsuario() throws Exception {
        Actor a = admin();
        guardar(a, valido()).andExpect(status().isOk()).andExpect(jsonPath("$.personalizada").value(true))
                .andExpect(jsonPath("$.nombreVisible").value("Mi Empresa")).andExpect(jsonPath("$.colorPrimario").value("#0A7F5C"))
                .andExpect(jsonPath("$.modoInterfaz").value("OSCURO")).andExpect(jsonPath("$.idioma").value("en-US"));
        assertEquals(a.usuario().id(), jdbc.queryForObject("SELECT actualizada_por FROM configuracion_organizacion WHERE organizacion_id = ?",
                UUID.class, a.org().id()));
        assertEquals(1, auditoria(a.org().id(), "CONFIGURACION_ORGANIZACION_ACTUALIZADA"));
        leer(a).andExpect(jsonPath("$.colorSecundario").value("#F2A900"));
        // Sin cambios reales no se duplica la auditoria
        guardar(a, valido()).andExpect(status().isOk());
        assertEquals(1, auditoria(a.org().id(), "CONFIGURACION_ORGANIZACION_ACTUALIZADA"));
        // Un cambio real si
        Map<String, Object> otro = valido();
        otro.put("nombreVisible", "  Otra Empresa  ");
        guardar(a, otro).andExpect(status().isOk()).andExpect(jsonPath("$.nombreVisible").value("Otra Empresa"));
        assertEquals(2, auditoria(a.org().id(), "CONFIGURACION_ORGANIZACION_ACTUALIZADA"));
    }

    @Test
    void nombreVisibleVacioVuelveAlNombreDeLaOrganizacion() throws Exception {
        Actor a = admin();
        Map<String, Object> m = valido();
        m.put("nombreVisible", "   ");
        String nombre = jdbc.queryForObject("SELECT nombre FROM organizaciones WHERE id = ?", String.class, a.org().id());
        guardar(a, m).andExpect(status().isOk()).andExpect(jsonPath("$.nombreVisible").value(nombre));
    }

    @Test
    void conservaPreferenciasExistentesComoElMfa() throws Exception {
        Actor a = admin();
        jdbc.update("INSERT INTO configuracion_organizacion (organizacion_id, preferencias) VALUES (?, '{\"mfa_correo\": true}'::jsonb)", a.org().id());
        guardar(a, valido()).andExpect(status().isOk());
        assertEquals("true", jdbc.queryForObject("SELECT preferencias->>'mfa_correo' FROM configuracion_organizacion WHERE organizacion_id = ?",
                String.class, a.org().id()));
    }

    @Test
    void rechazaValoresInvalidosSinTocarLaConfiguracion() throws Exception {
        Actor a = admin();
        String[][] malos = { { "colorPrimario", "red" }, { "colorPrimario", "#12345" }, { "colorPrimario", "#GGGGGG" },
                { "colorSecundario", "#fff;}body{display:none" }, { "colorSecundario", "url(javascript:alert(1))" },
                { "modoInterfaz", "AUTO" }, { "idioma", "español!" }, { "idioma", "" }, { "zonaHoraria", "Marte/Base" },
                { "nombreVisible", "x".repeat(161) }, { "nombreVisible", "Hola\u0007" }, { "nombreVisible", "Acme‮evil" },
                { "nombreVisible", "Ac​me" } };
        for (String[] par : malos) {
            Map<String, Object> m = valido();
            m.put(par[0], par[1]);
            guardar(a, m).andExpect(status().isBadRequest());
        }
        Map<String, Object> sinColor = valido();
        sinColor.remove("colorPrimario");
        guardar(a, sinColor).andExpect(status().isBadRequest());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM configuracion_organizacion WHERE organizacion_id = ?", Integer.class, a.org().id()));
        assertEquals(0, auditoria(a.org().id(), "CONFIGURACION_ORGANIZACION_ACTUALIZADA"));
    }

    @Test
    void elClienteNoPuedeElegirOrganizacionYUnaNoAfectaALaOtra() throws Exception {
        Actor a = admin(), b = admin();
        Map<String, Object> m = valido();
        m.put("organizacionId", b.org().id().toString()); // campo ajeno: se ignora, jamas decide la organizacion
        guardar(a, m).andExpect(status().isOk());
        leer(b).andExpect(jsonPath("$.personalizada").value(false)).andExpect(jsonPath("$.colorPrimario").value("#1769E0"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM configuracion_organizacion WHERE organizacion_id = ?", Integer.class, b.org().id()));
        guardar(b, cuerpo("Empresa B", "#112233", "#445566", "CLARO", "es-BO", "America/La_Paz")).andExpect(status().isOk());
        leer(a).andExpect(jsonPath("$.nombreVisible").value("Mi Empresa")).andExpect(jsonPath("$.colorPrimario").value("#0A7F5C"));
        leer(b).andExpect(jsonPath("$.nombreVisible").value("Empresa B")).andExpect(jsonPath("$.colorPrimario").value("#112233"));
    }

    @Test
    void corsPermiteDeleteParaQuitarElLogoDesdeElOrigenConfigurado() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/api/organizacion/logo")
                .header("Origin", "http://localhost:5173").header("Access-Control-Request-Method", "DELETE")
                .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Methods", org.hamcrest.Matchers.containsString("DELETE")));
    }

    @Test
    void filaConRutaSinHashNoRompeLaLecturaYNoSeSirve() throws Exception {
        Actor a = admin();
        jdbc.update("INSERT INTO configuracion_organizacion (organizacion_id, logo_ruta_privada) VALUES (?, ?)", a.org().id(),
                a.org().id() + "/" + UUID.randomUUID() + ".png");
        leer(a).andExpect(status().isOk()).andExpect(jsonPath("$.tieneLogo").value(false));
        descargar(a).andExpect(status().isNotFound());
    }

    // ---------- logotipo ----------

    @Test
    void subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas() throws Exception {
        Actor a = admin();
        byte[] png = ImagenesPrueba.png(200, 100);
        String respuesta = subir(a, "../../etc/passwd.png", "image/png", png).andExpect(status().isOk())
                .andExpect(jsonPath("$.tieneLogo").value(true)).andExpect(jsonPath("$.logoVersion").isString())
                .andExpect(jsonPath("$.logoRutaPrivada").doesNotExist()).andReturn().getResponse().getContentAsString();
        assertFalse(respuesta.contains(LOGOS.toString()) || respuesta.contains("passwd") || respuesta.contains(a.org().id().toString()));
        String ruta = jdbc.queryForObject("SELECT logo_ruta_privada FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, a.org().id());
        assertTrue(ruta.matches(a.org().id() + "/[0-9a-f-]{36}\\.png"), "nombre generado por el servidor");
        assertEquals("image/png", jdbc.queryForObject("SELECT logo_mime FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, a.org().id()));
        assertEquals(1, archivos(a.org().id()));

        byte[] bajado = descargar(a).andExpect(status().isOk()).andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().stringValues("X-Content-Type-Options", "nosniff")) // un solo valor, sin duplicar
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; sandbox"))
                .andExpect(header().string("Content-Disposition", "inline; filename=\"logo\"")).andExpect(header().exists("ETag"))
                .andReturn().getResponse().getContentAsByteArray();
        // Se sirve el archivo SANEADO (re-codificado): no es byte a byte el original, pero su hash es el almacenado y coincide con logoVersion.
        var decodificada = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bajado));
        assertEquals(200, decodificada.getWidth());
        assertEquals(100, decodificada.getHeight());
        String hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bajado));
        assertEquals(hash, jdbc.queryForObject("SELECT logo_sha256 FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, a.org().id()).trim());

        // Reemplazo por JPEG: queda un solo archivo y cambia el tipo
        subir(a, "nuevo.jpg", "image/jpeg", ImagenesPrueba.jpeg(300, 300)).andExpect(status().isOk());
        assertEquals(1, archivos(a.org().id()));
        descargar(a).andExpect(header().string("Content-Type", "image/jpeg"));
        assertEquals(2, auditoria(a.org().id(), "LOGO_ORGANIZACION_ACTUALIZADO"));

        mvc.perform(delete("/api/organizacion/logo").header("Authorization", "Bearer " + a.token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.tieneLogo").value(false));
        assertEquals(0, archivos(a.org().id()));
        descargar(a).andExpect(status().isNotFound());
        assertEquals(1, auditoria(a.org().id(), "LOGO_ORGANIZACION_RETIRADO"));
    }

    @Test
    void elLogoGuardadoNoConservaExifNiDatosAnexos() throws Exception {
        Actor a = admin();
        subir(a, "foto.jpg", "image/jpeg", ImagenesPrueba.jpegConExif(100, 60, "GPS-SECRETO-16.5S")).andExpect(status().isOk());
        String ruta = jdbc.queryForObject("SELECT logo_ruta_privada FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, a.org().id());
        assertFalse(new String(Files.readAllBytes(LOGOS.resolve(ruta)), StandardCharsets.ISO_8859_1).contains("GPS-SECRETO"));
        subir(a, "poli.png", "image/png", ImagenesPrueba.pngConDatosAnexos(50, 50, "<script>x</script>")).andExpect(status().isOk());
        String ruta2 = jdbc.queryForObject("SELECT logo_ruta_privada FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, a.org().id());
        assertFalse(new String(Files.readAllBytes(LOGOS.resolve(ruta2)), StandardCharsets.ISO_8859_1).contains("<script>"));
        subir(a, "roto.png", "image/png", LogoValidadorTest.png(30, 30)).andExpect(status().isBadRequest()); // solo cabecera, no decodifica
        assertEquals(1, archivos(a.org().id()));
    }

    @Test
    void rechazaSvgHtmlDisfrazadosVaciosYDemasiadoGrandes() throws Exception {
        Actor a = admin();
        subir(a, "logo.png", "image/png", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.codigo").value("TIPO_NO_PERMITIDO"));
        subir(a, "logo.png", "image/png", "<html><script>1</script></html>".getBytes(StandardCharsets.UTF_8)).andExpect(status().isUnsupportedMediaType());
        subir(a, "logo.svg", "image/svg+xml", ImagenesPrueba.png(10, 10)).andExpect(status().isOk()); // el contenido manda, no el nombre
        subir(a, "vacio.png", "image/png", new byte[0]).andExpect(status().isBadRequest());
        byte[] grande = new byte[600 * 1024];
        System.arraycopy(ImagenesPrueba.png(10, 10), 0, grande, 0, 33);
        subir(a, "grande.png", "image/png", grande).andExpect(status().isContentTooLarge());
        subir(a, "ancho.png", "image/png", ImagenesPrueba.png(5000, 10)).andExpect(status().isUnprocessableContent());
        assertEquals(1, archivos(a.org().id())); // solo el valido; los rechazados no dejan archivos
    }

    @Test
    void unaOrganizacionNoVeNiHeredaElLogoDeOtra() throws Exception {
        Actor a = admin(), b = admin();
        subir(a, "a.png", "image/png", ImagenesPrueba.png(64, 64)).andExpect(status().isOk());
        descargar(b).andExpect(status().isNotFound());
        leer(b).andExpect(jsonPath("$.tieneLogo").value(false));
        // Aunque la fila de B apuntara al archivo de A, la ruta no pasa la comprobacion de pertenencia
        String rutaA = jdbc.queryForObject("SELECT logo_ruta_privada FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, a.org().id());
        jdbc.update("INSERT INTO configuracion_organizacion (organizacion_id, logo_ruta_privada, logo_mime, logo_sha256) VALUES (?, ?, 'image/png', ?)",
                b.org().id(), rutaA, "0".repeat(64));
        String cuerpo = descargar(b).andExpect(status().isInternalServerError()).andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains(rutaA) || cuerpo.contains(LOGOS.toString()));
        descargar(a).andExpect(status().isOk());
    }

    @Test
    void rutaManipuladaOArchivoAlteradoNoSeSirven() throws Exception {
        Actor a = admin();
        subir(a, "a.png", "image/png", ImagenesPrueba.png(64, 64)).andExpect(status().isOk());
        String ruta = jdbc.queryForObject("SELECT logo_ruta_privada FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, a.org().id());
        // Integridad: el contenido en disco ya no coincide con el SHA-256
        Files.write(LOGOS.resolve(ruta), ImagenesPrueba.png(65, 65));
        descargar(a).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.codigo").value("LOGO_NO_DISPONIBLE"));
        // Path traversal en la columna
        jdbc.update("UPDATE configuracion_organizacion SET logo_ruta_privada = ? WHERE organizacion_id = ?", "../../secreto.png", a.org().id());
        String cuerpo = descargar(a).andExpect(status().isInternalServerError()).andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains("secreto"));
        // Archivo borrado: 404 sin detalles
        jdbc.update("UPDATE configuracion_organizacion SET logo_ruta_privada = ? WHERE organizacion_id = ?", ruta, a.org().id());
        Files.delete(LOGOS.resolve(ruta));
        descargar(a).andExpect(status().isNotFound());
        assertNotNull(ruta);
    }
}
