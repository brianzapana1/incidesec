package com.incidesec.backend.integraciones.servicio;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.incidesec.backend.integraciones.repositorio.CredencialFuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Autenticacion maquina a maquina del colector. Es la UNICA productora de {@link ContextoFuente}: la organizacion y la fuente salen de
 * la fila de la credencial validada, nunca del cuerpo ni de cabeceras del cliente. Esta capa no conoce sesiones, cookies ni CSRF
 * (cadena de seguridad separada).
 *
 * Reglas: formato estricto; busqueda por identificador publico con filtros de vigencia (ACTIVA, no vencida, fuente activa y no
 * borrada) en la consulta; comparacion de huellas en tiempo constante, tambien (contra una huella ficticia) cuando el identificador no
 * existe; un mismo 401 {@code CLAVE_API_INVALIDA} para formato malo, identificador desconocido, secreto erroneo, revocada o vencida;
 * limite de intentos fallidos por IP y de peticiones por credencial (429). Los fallos con una credencial conocida se auditan como
 * maximo una vez por minuto, sin secreto.
 */
@Service
public class AutenticadorColector {

    /** Principal de una peticion ya autenticada. */
    /** ambito (H-14): INGESTA, POLITICAS u ORDENES; la cadena de seguridad lo convierte en la unica autoridad de la peticion. */
    public record ContextoColector(ContextoFuente contexto, UUID credencialId, String ambito) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(AutenticadorColector.class);
    /** Huella ficticia para igualar el tiempo cuando el identificador no existe. */
    private static final String HUELLA_FICTICIA = ClaveApi.huella("ficticia-sin-credencial");

    private final CredencialFuenteRepositorio credenciales;
    private final LimitadorColector limitador;
    private final AuditoriaService auditoria;

    public AutenticadorColector(CredencialFuenteRepositorio credenciales, LimitadorColector limitador, AuditoriaService auditoria) {
        this.credenciales = credenciales;
        this.limitador = limitador;
        this.auditoria = auditoria;
    }

    /** Lanza ApiException 401 (credencial) o 429 (limite); nunca revela el motivo exacto del rechazo. */
    public ContextoColector autenticar(String cabecera, String ip) {
        var presentada = ClaveApi.analizar(cabecera).orElse(null);
        if (presentada == null) {
            ClaveApi.coincide(HUELLA_FICTICIA, "x");
            throw fallo(ip);
        }
        var vigente = credenciales.buscarVigente(presentada.identificadorPublico()).orElse(null);
        boolean ok = ClaveApi.coincide(vigente == null ? HUELLA_FICTICIA : vigente.secretoHash(), presentada.secreto()) && vigente != null;
        if (!ok) {
            auditarFallo(presentada.identificadorPublico());
            throw fallo(ip);
        }
        long espera = limitador.reservarCredencial(vigente.id().toString());
        if (espera > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADAS_PETICIONES", "Demasiadas peticiones. Intente de nuevo mas tarde.", espera);
        }
        try {
            credenciales.marcarUso(vigente.id());
        } catch (RuntimeException e) {
            LOG.warn("No se pudo registrar el ultimo uso de una credencial de colector");
        }
        return new ContextoColector(new ContextoFuente(vigente.organizacionId(), vigente.fuenteId()), vigente.id(), vigente.ambito());
    }

    private ApiException fallo(String ip) {
        long espera = limitador.registrarFalloIp(ip);
        return espera > 0 ? excesoDeFallos(espera) : new ApiException(HttpStatus.UNAUTHORIZED, "CLAVE_API_INVALIDA", "Clave de API invalida.");
    }

    private static ApiException excesoDeFallos(long espera) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", espera);
    }

    /** Solo si el identificador corresponde a una credencial real (conocemos su organizacion) y como maximo una vez por minuto. */
    private void auditarFallo(String identificadorPublico) {
        try {
            credenciales.organizacionYId(identificadorPublico).ifPresent(oc -> {
                if (limitador.permiteAuditarFallo(oc[1].toString())) {
                    auditoria.registrar(oc[0], null, "COLECTOR_AUTENTICACION_FALLIDA", "credencial_fuente", oc[1], "RECHAZADA");
                }
            });
        } catch (RuntimeException e) {
            LOG.warn("No se pudo auditar un intento fallido de colector");
        }
    }
}
