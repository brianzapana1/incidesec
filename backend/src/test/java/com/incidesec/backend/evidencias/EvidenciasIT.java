package com.incidesec.backend.evidencias;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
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

/** Evidencias de incidentes: asociacion, permisos, aislamiento, tipos, integridad, historial y auditoria. Solo Incidesec_test. */
class EvidenciasIT extends IntegracionBase {

    private static final Path DIR = crearDirectorio();

    private static Path crearDirectorio() {
        try {
            return Files.createTempDirectory("incidesec-evidencias-it-");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void evidencias(DynamicPropertyRegistry registry) {
        registry.add("incidesec.evidencias.directorio", () -> DIR.toString());
    }

    private static final String[] GESTOR = { Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR, Permisos.INCIDENTES_CAMBIAR_ESTADO,
            Permisos.INCIDENTES_SEGUIMIENTO, Permisos.EVIDENCIAS_LEER, Permisos.EVIDENCIAS_GESTIONAR };

    private record Actor(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Actor actor(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "EVID", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Actor(org, u, token(u));
    }

    private static final byte[] PDF = "%PDF-1.7\nevidencia de prueba\n%%EOF".getBytes(StandardCharsets.ISO_8859_1);

    private String incidente(Actor a) throws Exception {
        String r = mvc.perform(post("/api/incidentes").header("Authorization", "Bearer " + a.token()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("titulo", "Phishing " + aleatorio(), "descripcion", "Correo sospechoso"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    private ResultActions subir(Actor a, String incidente, String nombre, byte[] datos) throws Exception {
        return mvc.perform(multipart("/api/incidentes/" + incidente + "/evidencias").file(new MockMultipartFile("archivo", nombre, "application/pdf", datos))
                .header("Authorization", "Bearer " + a.token()));
    }

    private ResultActions leer(Actor a, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", "Bearer " + a.token()));
    }

    private String registrar(Actor a, String incidente) throws Exception {
        String r = subir(a, incidente, "captura.pdf", PDF).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    private ResultActions estado(Actor a, String inc, String ev, Map<String, Object> cuerpo) throws Exception {
        return mvc.perform(patch("/api/incidentes/" + inc + "/evidencias/" + ev + "/estado").header("Authorization", "Bearer " + a.token())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo)));
    }

    private static String sha(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    private long archivos(UUID org) throws IOException {
        Path d = DIR.resolve(org.toString());
        if (!Files.exists(d)) return 0;
        try (Stream<Path> s = Files.walk(d)) {
            return s.filter(Files::isRegularFile).count();
        }
    }

    private int contar(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void sinTokenDa401() throws Exception {
        String url = "/api/incidentes/" + UUID.randomUUID() + "/evidencias";
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(post(url)).andExpect(status().isUnauthorized());
    }

    @Test
    void registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        String r = subir(a, inc, "captura.pdf", PDF).andExpect(status().isCreated())
                .andExpect(jsonPath("$.incidenteId").value(inc)).andExpect(jsonPath("$.nombreOriginal").value("captura.pdf"))
                .andExpect(jsonPath("$.mime").value("application/pdf")).andExpect(jsonPath("$.tamanoBytes").value(PDF.length))
                .andExpect(jsonPath("$.sha256").value(sha(PDF))).andExpect(jsonPath("$.estado").value("VIGENTE"))
                .andExpect(jsonPath("$.subidaPor").value(a.usuario().id().toString())).andExpect(jsonPath("$.subidaPorNombre").value("Usuario IT"))
                .andExpect(jsonPath("$.rutaPrivada").doesNotExist()).andExpect(jsonPath("$.organizacionId").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertFalse(r.contains(DIR.toString()) || r.contains(".dat") || r.contains(a.org().id().toString()));
        UUID id = UUID.fromString(JSON.readTree(r).get("id").asString());
        assertEquals(sha(PDF), jdbc.queryForObject("SELECT sha256 FROM evidencias WHERE id = ?", String.class, id).trim());
        assertEquals(1, archivos(a.org().id()));
        assertEquals(1, contar("SELECT count(*) FROM acciones_seguimiento WHERE incidente_id = ? AND accion = 'EVIDENCIA_REGISTRADA'", UUID.fromString(inc)));
        assertEquals(1, contar("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'EVIDENCIA_REGISTRADA' AND entidad_id = ?",
                a.org().id(), id));
        leer(a, "/api/incidentes/" + inc + "/evidencias").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id.toString()));
        leer(a, "/api/incidentes/" + inc + "/evidencias/" + id).andExpect(status().isOk()).andExpect(jsonPath("$.sha256").value(sha(PDF)));
    }

    @Test
    void descargaElArchivoIntactoComoAdjuntoSinInterpretarlo() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        String id = registrar(a, inc);
        byte[] bajado = leer(a, "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo").andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/octet-stream"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
                .andExpect(header().stringValues("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; sandbox"))
                .andExpect(header().string("X-Evidencia-Sha256", sha(PDF))).andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(PDF, bajado); // cadena de custodia: sin re-codificar
    }

    @Test
    void lectoresNoGestionanYQuienNoTienePermisoNoVeNada() throws Exception {
        OrgPrueba org = crearOrg();
        Actor gestor = actor(org, GESTOR);
        Actor lector = actor(org, Permisos.INCIDENTES_LEER, Permisos.EVIDENCIAS_LEER);
        Actor ninguno = actor(org, Permisos.INCIDENTES_LEER);
        String inc = incidente(gestor);
        String id = registrar(gestor, inc);
        leer(lector, "/api/incidentes/" + inc + "/evidencias").andExpect(status().isOk());
        leer(lector, "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo").andExpect(status().isOk());
        subir(lector, inc, "x.pdf", PDF).andExpect(status().isForbidden());
        estado(lector, inc, id, Map.of("estado", "ARCHIVADA")).andExpect(status().isForbidden());
        leer(ninguno, "/api/incidentes/" + inc + "/evidencias").andExpect(status().isForbidden());
        leer(ninguno, "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo").andExpect(status().isForbidden());
        assertEquals(1, archivos(org.id()));
    }

    @Test
    void unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra() throws Exception {
        Actor a = actor(crearOrg(), GESTOR), b = actor(crearOrg(), GESTOR);
        String incA = incidente(a);
        String idA = registrar(a, incA);
        String base = "/api/incidentes/" + incA + "/evidencias";
        leer(b, base).andExpect(status().isNotFound());
        leer(b, base + "/" + idA).andExpect(status().isNotFound());
        leer(b, base + "/" + idA + "/archivo").andExpect(status().isNotFound());
        subir(b, incA, "x.pdf", PDF).andExpect(status().isNotFound());
        estado(b, incA, idA, Map.of("estado", "ARCHIVADA")).andExpect(status().isNotFound());
        // Incidente propio de B + id de evidencia de A: tampoco aparece
        String incB = incidente(b);
        leer(b, "/api/incidentes/" + incB + "/evidencias/" + idA).andExpect(status().isNotFound());
        leer(b, "/api/incidentes/" + incB + "/evidencias").andExpect(jsonPath("$.length()").value(0));
        assertEquals(0, archivos(b.org().id()));
        // Y una evidencia de otro incidente de la MISMA organizacion no se alcanza por la URL de este
        String incA2 = incidente(a);
        leer(a, "/api/incidentes/" + incA2 + "/evidencias/" + idA).andExpect(status().isNotFound());
    }

    @Test
    void rechazaTiposNoPermitidosVaciosYDemasiadoGrandesSinDejarArchivos() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        subir(a, inc, "malware.pdf", new byte[] { 'M', 'Z', (byte) 0x90, 0 }).andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.codigo").value("TIPO_NO_PERMITIDO"));
        subir(a, inc, "logo.png", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>1</script></svg>".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isUnsupportedMediaType());
        subir(a, inc, "binario.txt", new byte[] { 'a', 0, 'b' }).andExpect(status().isUnsupportedMediaType());
        subir(a, inc, "vacio.pdf", new byte[0]).andExpect(status().isBadRequest());
        subir(a, inc, "enorme.pdf", new byte[11 * 1024 * 1024 - 1]).andExpect(status().isContentTooLarge());
        assertEquals(0, archivos(a.org().id()));
        assertEquals(0, contar("SELECT count(*) FROM evidencias WHERE organizacion_id = ?", a.org().id()));
        subir(a, inc, "auth.log", "Nov  9 10:00:00 sshd: Failed password\n".getBytes(StandardCharsets.UTF_8)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.mime").value("text/plain"));
    }

    @Test
    void elNombreDelClienteNuncaDefineLaRutaDeAlmacenamiento() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        subir(a, inc, "../../../../etc/passwd.pdf", PDF).andExpect(status().isCreated()).andExpect(jsonPath("$.nombreOriginal").value("passwd.pdf"));
        String ruta = jdbc.queryForObject("SELECT ruta_privada FROM evidencias WHERE organizacion_id = ?", String.class, a.org().id());
        assertTrue(ruta.matches(a.org().id() + "/" + inc + "/[0-9a-f-]{36}\\.dat"), ruta);
        assertEquals(1, archivos(a.org().id()));
    }

    @Test
    void noSeAgreganEvidenciasAUnIncidenteCerradoPeroSePuedenConsultar() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        String id = registrar(a, inc);
        mvc.perform(patch("/api/incidentes/" + inc + "/estado").header("Authorization", "Bearer " + a.token()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("estado", "FALSO_POSITIVO", "detalle", "Sin impacto")))).andExpect(status().isOk());
        subir(a, inc, "otra.pdf", PDF).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("INCIDENTE_CERRADO"));
        leer(a, "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo").andExpect(status().isOk());
        estado(a, inc, id, Map.of("estado", "ARCHIVADA")).andExpect(status().isOk()); // conservar tras el cierre si es legitimo
    }

    @Test
    void cambiaElEstadoDeConservacionConValidacionesHistorialYAuditoria() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        String id = registrar(a, inc);
        Instant futuro = Instant.now().plus(30, ChronoUnit.DAYS);
        estado(a, inc, id, Map.of("estado", "RETENIDA", "retencionHasta", futuro.toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("RETENIDA")).andExpect(jsonPath("$.retencionHasta").isNotEmpty());
        estado(a, inc, id, Map.of("estado", "ARCHIVADA", "retencionHasta", futuro.toString())).andExpect(status().isBadRequest()); // solo con RETENIDA
        estado(a, inc, id, Map.of("estado", "RETENIDA", "retencionHasta", Instant.now().minus(1, ChronoUnit.DAYS).toString())).andExpect(status().isBadRequest());
        estado(a, inc, id, Map.of("estado", "BORRADA")).andExpect(status().isBadRequest());
        estado(a, inc, id, Map.of("estado", "ARCHIVADA")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("ARCHIVADA"))
                .andExpect(jsonPath("$.retencionHasta").doesNotExist());
        assertEquals(2, contar("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'EVIDENCIA_ESTADO_CAMBIADO'", a.org().id()));
        assertEquals(2, contar("SELECT count(*) FROM acciones_seguimiento WHERE incidente_id = ? AND accion = 'EVIDENCIA_ESTADO'", UUID.fromString(inc)));
    }

    @Test
    void unUsuarioNoPuedeFalsificarEntradasDelHistorialDeEvidencias() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        for (String tipo : new String[] { "EVIDENCIA_REGISTRADA", "EVIDENCIA_ESTADO" }) {
            mvc.perform(post("/api/incidentes/" + inc + "/acciones").header("Authorization", "Bearer " + a.token()).contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(Map.of("tipo", tipo, "detalle", "falso")))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.codigo").value("TIPO_RESERVADO"));
        }
    }

    @Test
    void detectaArchivoAlteradoRutaManipuladaYArchivoFaltante() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        String id = registrar(a, inc);
        String ruta = jdbc.queryForObject("SELECT ruta_privada FROM evidencias WHERE id = ?", String.class, UUID.fromString(id));
        String url = "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo";
        Files.write(DIR.resolve(ruta), "%PDF-1.7\nalterado\n".getBytes(StandardCharsets.ISO_8859_1));
        leer(a, url).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.codigo").value("EVIDENCIA_NO_DISPONIBLE"));
        jdbc.update("UPDATE evidencias SET ruta_privada = ? WHERE id = ?", "../../secreto.dat", UUID.fromString(id));
        String cuerpo = leer(a, url).andExpect(status().isInternalServerError()).andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains("secreto") || cuerpo.contains(DIR.toString()));
        jdbc.update("UPDATE evidencias SET ruta_privada = ? WHERE id = ?", ruta, UUID.fromString(id));
        Files.delete(DIR.resolve(ruta));
        leer(a, url).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.codigo").value("EVIDENCIA_NO_DISPONIBLE")); // ausente = perdida de datos, no 404
    }

    @Test
    void cadaDescargaQuedaAuditadaYElHistorialNoRevelaElNombreDelArchivo() throws Exception {
        OrgPrueba org = crearOrg();
        Actor gestor = actor(org, GESTOR);
        Actor soloIncidentes = actor(org, Permisos.INCIDENTES_LEER);
        String inc = incidente(gestor);
        subir(gestor, inc, "nomina-confidencial.pdf", PDF).andExpect(status().isCreated());
        String id = JSON.readTree(leer(gestor, "/api/incidentes/" + inc + "/evidencias").andReturn().getResponse().getContentAsString()).get(0).get("id").asString();
        leer(gestor, "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo").andExpect(status().isOk());
        leer(gestor, "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo").andExpect(status().isOk());
        assertEquals(2, contar("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'EVIDENCIA_DESCARGADA' AND entidad_id = ? AND actor_id = ?",
                org.id(), UUID.fromString(id), gestor.usuario().id()));
        // Quien solo puede leer incidentes ve la accion en el historial, pero no el nombre ni la huella del archivo
        String historial = leer(soloIncidentes, "/api/incidentes/" + inc + "/acciones").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(historial.contains("EVIDENCIA_REGISTRADA"));
        assertFalse(historial.contains("nomina") || historial.contains(sha(PDF).substring(0, 12)));
        leer(soloIncidentes, "/api/incidentes/" + inc + "/evidencias").andExpect(status().isForbidden());
    }

    @Test
    void aceptaExactamente10MBYRechazaUnByteMasYLosExcesosDelContenedor() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        byte[] limite = new byte[10 * 1024 * 1024];
        System.arraycopy(PDF, 0, limite, 0, PDF.length); // firma PDF al inicio; el resto, relleno
        subir(a, inc, "limite.pdf", limite).andExpect(status().isCreated()).andExpect(jsonPath("$.tamanoBytes").value(limite.length));
        subir(a, inc, "exceso.pdf", new byte[limite.length + 1]).andExpect(status().isContentTooLarge());
        subir(a, inc, "enorme.pdf", new byte[12 * 1024 * 1024]).andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.codigo").value("ARCHIVO_DEMASIADO_GRANDE"));
        assertEquals(1, archivos(a.org().id()));
    }

    @Test
    void elNombreConCaracteresEspecialesSeEntregaCodificadoEnContentDisposition() throws Exception {
        Actor a = actor(crearOrg(), GESTOR);
        String inc = incidente(a);
        String nombre = "informe \"final\" 😀.pdf";
        String id = JSON.readTree(subir(a, inc, nombre, PDF).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asString();
        String cd = leer(a, "/api/incidentes/" + inc + "/evidencias/" + id + "/archivo").andExpect(status().isOk()).andReturn().getResponse().getHeader("Content-Disposition");
        assertTrue(cd.startsWith("attachment"), cd);
        assertFalse(cd.contains("\r") || cd.contains("\n"));
        assertTrue(cd.contains("filename*="), cd);
    }
}
