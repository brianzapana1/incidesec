package com.incidesec.backend.integraciones.servicio;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio;
import com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio.Metadatos;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Credenciales SALIENTES de una fuente WAZUH registradas desde la interfaz (V7). Reglas:
 * - La organizacion sale de la sesion; fuente ajena = 404. Registrar y revocar exigen FUENTES_GESTIONAR (controlador) y reautenticacion.
 * - Un proposito por identidad (INDEXER o MANAGER): una sola ACTIVA; registrar otra la ROTA (revoca la anterior en la misma transaccion).
 * - El secreto se cifra con datos asociados ligados a organizacion, fuente, proposito y destino actual: si se cambia el destino de la
 *   fuente, la credencial deja de descifrarse y hay que registrarla otra vez (nunca se envia a otro servidor).
 * - Nunca se devuelve, registra ni audita el secreto; las respuestas solo llevan metadatos.
 * - Los JWT del Manager nunca se guardan: se piden en cada consulta y viven en memoria.
 */
public class CredencialSalienteService implements WazuhPullService.AlmacenCredenciales {

    private static final Logger log = LoggerFactory.getLogger(CredencialSalienteService.class);
    public static final Set<String> PROPOSITOS = Set.of("INDEXER", "MANAGER");
    private static final String ENTIDAD = "fuente_integracion";
    static final int MAX_SECRETO = 1024;

    private final CredencialSalienteRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final CifradoCredenciales cifrado;
    private final AuditoriaService auditoria;
    private final PoliticaAutenticacionService politicas;

    public CredencialSalienteService(CredencialSalienteRepositorio repo, FuenteRepositorio fuentes, CifradoCredenciales cifrado, AuditoriaService auditoria,
            PoliticaAutenticacionService politicas) {
        this.repo = repo;
        this.fuentes = fuentes;
        this.cifrado = cifrado;
        this.auditoria = auditoria;
        this.politicas = politicas;
    }

    /** Disponible solo con la tabla V7 y la clave maestra configurada. */
    public boolean disponible() {
        return cifrado.disponible() && repo.disponible();
    }

    private void exigirDisponible() {
        if (!disponible()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CREDENCIALES_SALIENTES_NO_DISPONIBLE",
                    "El registro de credenciales de servicio no esta habilitado en este servidor.");
        }
    }

    /** Destino (host:puerto) de cada proposito: el Indexer es el endpoint de la fuente; el Manager, configuracion.managerUrl. */
    static String instancia(Fila f, String proposito) {
        String url = proposito.equals("INDEXER") ? f.endpointPublico() : VinculacionWazuh.leer(f.configuracion()).path("managerUrl").asString(null);
        return AsignacionesWazuh.instancia(url);
    }

    private Fila fuenteWazuh(UUID org, UUID fuenteId, boolean bloquear) {
        Fila f = (bloquear ? fuentes.bloquear(org, fuenteId) : fuentes.porId(org, fuenteId)).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!f.tipo().equals("WAZUH")) throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_VERIFICABLE", "Solo las fuentes Wazuh usan credenciales de servicio.");
        return f;
    }

    @Transactional(readOnly = true)
    public List<Metadatos> listar(UsuarioAutenticado actor, UUID fuenteId) {
        exigirDisponible();
        fuenteWazuh(actor.organizacionId(), fuenteId, false);
        return repo.listar(actor.organizacionId(), fuenteId);
    }

    @Transactional
    public List<Metadatos> registrar(UsuarioAutenticado actor, UUID fuenteId, String proposito, String usuario, char[] secreto, String passwordActual) {
        try {
            exigirDisponible();
            politicas.reautenticar(actor, passwordActual, "REGISTRAR_CREDENCIAL_SALIENTE");
            String p = proposito == null ? "" : proposito.strip().toUpperCase(java.util.Locale.ROOT);
            if (!PROPOSITOS.contains(p)) throw invalida("El proposito debe ser INDEXER o MANAGER.");
            String u = usuario == null ? "" : usuario.strip();
            if (!u.matches("[A-Za-z0-9._@-]{1,128}")) throw invalida("El usuario de servicio admite letras, numeros y . _ @ - (1 a 128).");
            if (secreto == null || secreto.length == 0 || secreto.length > MAX_SECRETO) throw invalida("El secreto debe tener entre 1 y " + MAX_SECRETO + " caracteres.");
            for (char c : secreto) if (Character.isISOControl(c)) throw invalida("El secreto no admite caracteres de control.");
            UUID org = actor.organizacionId();
            Fila f = fuenteWazuh(org, fuenteId, true); // serializa rotaciones concurrentes de la misma fuente
            String inst = instancia(f, p);
            if (inst == null) throw new ApiException(HttpStatus.CONFLICT, "FUENTE_SIN_DESTINO", "Configure primero la URL de ese servicio en la fuente.");
            byte[] claro = new String(secreto).getBytes(StandardCharsets.UTF_8);
            if (claro.length > MAX_SECRETO) {
                Arrays.fill(claro, (byte) 0);
                throw invalida("El secreto supera " + MAX_SECRETO + " bytes.");
            }
            CifradoCredenciales.Cifrado c;
            try {
                c = cifrado.cifrar(org, fuenteId, p, inst, claro);
            } finally {
                Arrays.fill(claro, (byte) 0);
            }
            boolean rotada = repo.revocarActiva(org, fuenteId, p, actor.usuarioId()) > 0;
            repo.insertar(org, fuenteId, p, u, c.datos(), c.version(), actor.usuarioId());
            auditoria.registrarAtomico(org, actor.usuarioId(), rotada ? "CREDENCIAL_SALIENTE_ROTADA" : "CREDENCIAL_SALIENTE_REGISTRADA", ENTIDAD, fuenteId,
                    "PROPOSITO:" + p);
            return repo.listar(org, fuenteId);
        } finally {
            if (secreto != null) Arrays.fill(secreto, '\0');
        }
    }

    @Transactional
    public List<Metadatos> revocar(UsuarioAutenticado actor, UUID fuenteId, String proposito, String passwordActual) {
        exigirDisponible();
        politicas.reautenticar(actor, passwordActual, "REVOCAR_CREDENCIAL_SALIENTE");
        String p = proposito == null ? "" : proposito.strip().toUpperCase(java.util.Locale.ROOT);
        if (!PROPOSITOS.contains(p)) throw invalida("El proposito debe ser INDEXER o MANAGER.");
        UUID org = actor.organizacionId();
        fuenteWazuh(org, fuenteId, true);
        if (repo.revocarActiva(org, fuenteId, p, actor.usuarioId()) == 0) throw ApiException.noEncontrado("Credencial");
        auditoria.registrarAtomico(org, actor.usuarioId(), "CREDENCIAL_SALIENTE_REVOCADA", ENTIDAD, fuenteId, "PROPOSITO:" + p);
        return repo.listar(org, fuenteId);
    }

    /**
     * Uso interno del cliente PULL: credencial ACTIVA descifrada para el destino ACTUAL de la fuente. Vacio si V7 no esta disponible,
     * no hay credencial o no se puede descifrar (otra clave, alteracion o destino cambiado): el llamador falla con CREDENCIAL_NO_DISPONIBLE.
     */
    @Override
    public Optional<WazuhPullService.Credencial> buscar(UUID org, Fila f, String proposito) {
        if (!disponible()) return Optional.empty();
        Optional<CredencialSalienteRepositorio.Activa> a = repo.activa(org, f.id(), proposito);
        if (a.isEmpty()) return Optional.empty();
        String inst = instancia(f, proposito);
        try {
            byte[] claro = cifrado.descifrar(org, f.id(), proposito, inst, a.get().cifrado(), a.get().version());
            try {
                repo.marcarUso(a.get().id());
                return Optional.of(new WazuhPullService.Credencial(a.get().usuario(), new String(claro, StandardCharsets.UTF_8)));
            } finally {
                Arrays.fill(claro, (byte) 0);
            }
        } catch (CifradoCredenciales.Ilegible e) {
            log.warn("credencial saliente ilegible org={} fuente={} proposito={} (clave, alteracion o destino cambiado)", org, f.id(), proposito);
            return Optional.empty();
        }
    }

    @Override
    public boolean gestiona(UUID org, Fila f, String proposito) {
        // Solo la tabla, no la clave: con filas V7 y SIN clave maestra no se recae en la referencia del operador (auditoria 2026-11-13, M1).
        return repo.disponible() && repo.existe(org, f.id(), proposito);
    }

    /**
     * Rotacion de la clave maestra (procedimiento del OPERADOR, sin endpoint): con la clave nueva vigente y la anterior en
     * INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES, re-cifra las ACTIVAS y despues se retira la anterior. Rotacion de la clave maestra: re-cifra con la clave actual las ACTIVAS cifradas con una anterior. Devuelve cuantas cambio. */
    @Transactional
    public int recifrarPendientes() {
        if (!disponible()) return 0;
        int n = 0;
        for (CredencialSalienteRepositorio.PorRecifrar r : repo.porRecifrar(cifrado.versionActual(), 500)) {
            Fila f = new Fila(r.fuenteId(), "WAZUH", null, null, null, r.endpoint(), r.configuracion(), null, false, null, null, null);
            String inst = instancia(f, r.proposito());
            try {
                byte[] claro = cifrado.descifrar(r.organizacionId(), r.fuenteId(), r.proposito(), inst, r.cifrado(), r.version());
                try {
                    CifradoCredenciales.Cifrado c = cifrado.cifrar(r.organizacionId(), r.fuenteId(), r.proposito(), inst, claro);
                    repo.recifrar(r.id(), c.datos(), c.version());
                    n++;
                } finally {
                    Arrays.fill(claro, (byte) 0);
                }
            } catch (CifradoCredenciales.Ilegible e) {
                log.warn("credencial saliente {} no se pudo re-cifrar (clave anterior ausente o destino cambiado)", r.id());
            }
        }
        return n;
    }

    private static ApiException invalida(String m) {
        return new ApiException(HttpStatus.BAD_REQUEST, "CREDENCIAL_INVALIDA", m);
    }
}
