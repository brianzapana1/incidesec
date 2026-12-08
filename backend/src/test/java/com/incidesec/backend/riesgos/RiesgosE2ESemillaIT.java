package com.incidesec.backend.riesgos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

/**
 * SEMILLA (no es una prueba funcional) del recorrido de navegador del registro de riesgos sobre Incidesec_test. Solo se ejecuta si existe INCIDESEC_E2E_SEMILLA_SALIDA
 * (ruta de un JSON FUERA del repositorio donde se escriben las cuentas efimeras). Crea 2 organizaciones con modelo FIXTURE y perfil FIXTURE, 3 personas con nombres distintos en la A,
 * una en la B, un incidente con una evidencia (solo la fila de referencia: no hay archivo) y un incidente de la B. Nunca toca incidesec_recon_43r5oi3t ni incidesec_dev.
 */
class RiesgosE2ESemillaIT extends IntegracionBase {

    private void modelo(OrgPrueba org) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO modelos_riesgo (id, organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente)"
                + " VALUES (?, ?, 'FIXTURE_E2E', 1, 'fixture de prueba (no es una decision aprobada)', '{\"1\":\"casi imposible\",\"3\":\"puede ocurrir en un ano\",\"5\":\"varias veces al mes\"}'::jsonb,"
                + " '{\"1\":\"sin efecto\",\"3\":\"un dia sin trabajar\",\"5\":\"cierre del negocio\"}'::jsonb, true)", id, org.id());
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                int v = p * i;
                jdbc.update("INSERT INTO matriz_riesgo_celdas VALUES (?, ?, ?, ?, ?, ?)", id, p, i, v, v <= 4 ? "BAJO" : v <= 9 ? "MEDIO" : v <= 16 ? "ALTO" : "CRITICO", 1);
            }
        }
    }

    private void perfil(OrgPrueba org, UsuarioPrueba u) {
        jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, respuestas_cifradas,"
                + " clave_version, creado_por, actualizado_por, finalizado_at, finalizado_por) VALUES (?, 1, 'fixture', 'FINALIZADO', 'fixture', now(), ?, ?, 'fixture', ?, ?, now(), ?)",
                org.id(), u.id(), new byte[40], u.id(), u.id(), u.id());
    }

    private UUID incidente(OrgPrueba org, UsuarioPrueba autor, String titulo, String descripcion) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO incidentes (id, organizacion_id, codigo, titulo, descripcion, creado_por) VALUES (?, ?, ?, ?, ?, ?)", id, org.id(), "INC-E2E-" + aleatorio().substring(0, 6).toUpperCase(), titulo, descripcion,
                autor.id());
        return id;
    }

    private Map<String, Object> cuenta(UsuarioPrueba u, String nombre) {
        jdbc.update("UPDATE usuarios SET nombre = ? WHERE id = ?", nombre, u.id());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("dominio", u.dominio());
        m.put("correo", u.correo());
        m.put("clave", u.password());
        m.put("nombre", nombre);
        m.put("id", u.id().toString());
        return m;
    }

    @Test
    void sembrarCuentasEfimerasDelRecorridoDeNavegador() throws Exception {
        String salida = System.getenv("INCIDESEC_E2E_SEMILLA_SALIDA");
        Assumptions.assumeTrue(salida != null && !salida.isBlank(), "no es una corrida de semilla (falta INCIDESEC_E2E_SEMILLA_SALIDA)");
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.riesgos_registro') IS NOT NULL", Boolean.class)), "V13 no esta aplicada en esta base");
        String[] completo = { Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR, Permisos.IA_USAR, Permisos.EVIDENCIAS_LEER };
        OrgPrueba a = crearOrg(), b = crearOrg();
        modelo(a);
        modelo(b);
        UsuarioPrueba ana = crearUsuario(a, crearRol(a, "E2E_A", completo)), beto = crearUsuario(a, crearRol(a, "E2E_B", completo)), carla = crearUsuario(a, crearRol(a, "E2E_C", Permisos.RIESGOS_LEER));
        UsuarioPrueba ext = crearUsuario(b, crearRol(b, "E2E_X", completo));
        perfil(a, ana);
        perfil(b, ext);
        Map<String, Object> cuentas = new LinkedHashMap<>();
        cuentas.put("ana", cuenta(ana, "Ana Autora"));
        cuentas.put("beto", cuenta(beto, "Beto Aprobador"));
        cuentas.put("carla", cuenta(carla, "Carla Responsable"));
        cuentas.put("externo", cuenta(ext, "Elena Externa"));
        UUID inc = incidente(a, ana, "Servidor de archivos cifrado por ransomware",
                "Desde las 08:00 los archivos de contabilidad aparecen con extension .locked y hay una nota de rescate en el escritorio. No hay copias de seguridad fuera de la oficina.");
        UUID evidencia = UUID.randomUUID();
        jdbc.update("INSERT INTO evidencias (id, organizacion_id, incidente_id, subida_por, nombre_original, ruta_privada, tamano_bytes, sha256) VALUES (?,?,?,?,?,?,?,?)", evidencia, a.id(), inc, ana.id(),
                "captura-copias-restauradas.png", "privado/e2e-" + aleatorio(), 1024, "a".repeat(64));
        UUID incB = incidente(b, ext, "Incidente de otra organizacion", "No debe verse desde la organizacion A.");
        cuentas.put("incidente", Map.of("id", inc.toString(), "evidenciaNombre", "captura-copias-restauradas.png"));
        cuentas.put("incidenteExterno", Map.of("id", incB.toString()));
        Files.writeString(Path.of(salida), JSON.writeValueAsString(cuentas));
    }
}
