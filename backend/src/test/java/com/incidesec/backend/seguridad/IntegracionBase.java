package com.incidesec.backend.seguridad;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.GuardiaBdPruebas;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Permiso;
import com.incidesec.backend.seguridad.entidad.Rol;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.PermisoRepository;
import com.incidesec.backend.seguridad.repositorio.RolRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base de las pruebas de integracion. GuardiaBdPruebas aborta ANTES de crear el contexto si la base efectiva
 * no es exactamente Incidesec_test. Los datos de prueba usan sufijos aleatorios y nunca se borran
 * (auditoria append-only, FK RESTRICT).
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ContextConfiguration(initializers = GuardiaBdPruebas.class)
public abstract class IntegracionBase {

    protected static final JsonMapper JSON = JsonMapper.builder().build();

    /** Clave JWT aleatoria por ejecucion: nada de secretos en el repositorio. */
    @DynamicPropertySource
    static void claveJwt(DynamicPropertyRegistry registry) {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        registry.add("incidesec.jwt.secret", () -> Base64.getEncoder().encodeToString(k));
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected PasswordEncoder encoder;
    @Autowired protected OrganizacionRepository organizaciones;
    @Autowired protected UsuarioRepository usuarios;
    @Autowired protected RolRepository roles;
    @Autowired protected PermisoRepository permisos;
    @Autowired private PlatformTransactionManager tm;

    protected record OrgPrueba(UUID id, String dominio) {
    }

    protected record UsuarioPrueba(UUID id, UUID orgId, String dominio, String correo, String password) {
    }

    protected static String aleatorio() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    protected <T> T tx(java.util.function.Supplier<T> accion) {
        return new TransactionTemplate(tm).execute(s -> accion.get());
    }

    protected OrgPrueba crearOrg() {
        String sufijo = aleatorio();
        String dominio = "it-" + sufijo + ".example";
        Organizacion o = organizaciones.save(new Organizacion("Org IT " + sufijo, dominio));
        return new OrgPrueba(o.getId(), dominio);
    }

    /** Asegura el catalogo global y crea un rol de la organizacion con los permisos indicados. */
    protected Rol crearRol(OrgPrueba org, String codigo, String... codigosPermiso) {
        return tx(() -> {
            Set<String> existentes = new java.util.HashSet<>();
            permisos.findAll().forEach(p -> existentes.add(p.getCodigo()));
            Permisos.CATALOGO.forEach((c, d) -> {
                if (!existentes.contains(c)) permisos.save(new Permiso(c, d));
            });
            permisos.flush();
            // El rol ADMIN conserva su codigo exacto (la politica de privilegios lo identifica por codigo); el resto lleva sufijo.
            String codigoRol = codigo.equals("ADMIN") ? codigo : codigo + "_" + aleatorio();
            Rol rol = roles.saveAndFlush(new Rol(org.id(), codigoRol, codigo));
            Set<String> pedidos = Set.of(codigosPermiso);
            permisos.findAll().stream().filter(p -> pedidos.contains(p.getCodigo()))
                    .forEach(p -> roles.asignarPermiso(org.id(), rol.getId(), p.getId()));
            return rol;
        });
    }

    protected UsuarioPrueba crearUsuario(OrgPrueba org, Rol... rolesAsignados) {
        String correo = "u" + aleatorio() + "@" + org.dominio();
        String password = "Pw-" + UUID.randomUUID();
        return tx(() -> {
            Usuario u = usuarios.saveAndFlush(new Usuario(org.id(), correo, "Usuario IT", encoder.encode(password)));
            for (Rol r : rolesAsignados) usuarios.asignarRol(org.id(), u.getId(), r.getId());
            return new UsuarioPrueba(u.getId(), org.id(), org.dominio(), correo, password);
        });
    }

    /** IP simulada distinta por prueba para que el limite por IP de una no afecte a otra. */
    protected static String ipAleatoria() {
        SecureRandom r = new SecureRandom();
        return "10." + r.nextInt(256) + "." + r.nextInt(256) + "." + (1 + r.nextInt(254));
    }

    protected org.springframework.test.web.servlet.ResultActions login(String dominio, String correo, String password, String ip)
            throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .with(r -> { r.setRemoteAddr(ip); return r; })
                .content(JSON.writeValueAsString(Map.of("dominio", dominio, "correo", correo, "password", password))));
    }

    protected String token(UsuarioPrueba u) throws Exception {
        String cuerpo = login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        JsonNode n = JSON.readTree(cuerpo);
        return n.get("accessToken").asString();
    }

    protected static List<String> lista(JsonNode arreglo) {
        return arreglo.valueStream().map(JsonNode::asString).toList();
    }
}
