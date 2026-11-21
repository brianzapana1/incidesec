package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.CorreoRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.IngestaResponse;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Registro de senales de correo emitidas por el colector de Postfix/Rspamd. IncideSec DOCUMENTA lo que el gateway hizo; no decide ni
 * aplica el tratamiento SMTP. Solo acepta fuentes de tipo CORREO. Reutiliza el nucleo de ingesta (transaccion por lote, ingesta parcial,
 * deduplicacion e idempotencia) y escribe senal + extension de correo + adjuntos (solo metadatos) en la misma transaccion.
 */
@Service
public class CorreoIngestaService {

    private final IngestaService ingesta;
    private final IngestaRepositorio senales;
    private final CorreoRepositorio correo;
    private final Clock reloj;

    @org.springframework.beans.factory.annotation.Autowired
    public CorreoIngestaService(IngestaService ingesta, IngestaRepositorio senales, CorreoRepositorio correo) {
        this(ingesta, senales, correo, Clock.systemUTC());
    }

    CorreoIngestaService(IngestaService ingesta, IngestaRepositorio senales, CorreoRepositorio correo, Clock reloj) {
        this.ingesta = ingesta;
        this.senales = senales;
        this.correo = correo;
        this.reloj = reloj;
    }

    @Transactional
    public IngestaResponse ingerir(ContextoFuente ctx, LoteCorreoRequest lote) {
        if (lote == null) throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "LOTE_INVALIDO", "Lote vacio.");
        UUID org = ctx.organizacionId();
        return ingesta.procesarLote(ctx, "CORREO", lote.idempotenciaClave(), lote.eventos(), (e, fuente) -> {
            CorreoNormalizador.Normalizado n = CorreoNormalizador.normalizar(e, reloj);
            verificarCorrelacion(org, fuente.clave(), n);
            Optional<UUID> id = senales.insertarSiNueva(org, "CORREO", fuente.clave(), n.identificadorExterno(), n.titulo(), n.descripcion(),
                    n.fechaEvento(), n.severidadTecnica(), n.hashOrigen(), n.payloadJson());
            if (id.isEmpty()) {
                // duplicado: solo lo es si el contenido coincide. Con la misma identidad y otro contenido es un CONFLICTO y se informa
                // (nunca se sobrescribe la senal original ni se oculta que llego un evento distinto).
                String guardada = senales.hashExistente(org, "CORREO", fuente.clave(), n.identificadorExterno()).orElse(null);
                if (guardada != null && !guardada.equals(n.hashOrigen())) throw new Rechazo("CONFLICTO_IDENTIDAD");
                return false;
            }
            UUID senalId = id.get();
            correo.insertarExtension(org, senalId, fuente.id(), n.smtpQueueId(), n.smtpSesionId(), n.messageId(), n.remitente(), n.destinatario(),
                    n.asunto(), n.resultadoSpf(), n.resultadoDkim(), n.resultadoDmarc(), n.puntuacionRspamd(), n.simbolosJson(), n.accionRspamd(),
                    n.accionSmtp(), n.codigoRespuestaSmtp(), n.estadoRelay(), n.motivoTecnico(), n.referenciaLog(), n.fechaEvento());
            n.adjuntos().forEach(a -> correo.insertarAdjunto(org, senalId, a.nombreOriginal(), a.mime(), a.tamanoBytes(), a.sha256(), a.nombreNormalizado()));
            return true;
        });
    }

    /**
     * Un evento de ENTREGA solo es creible si el gateway ya registro el FILTRADO de esa cola y destinatario: sin el no hay base para
     * afirmar que el mensaje fue aceptado (SIN_FILTRADO_PREVIO) y un mensaje RECHAZADO o DESCARTADO no se entrega nunca
     * (CONTRADICE_FILTRADO). RETENER si puede terminar entregandose (liberacion de la cuarentena).
     */
    private void verificarCorrelacion(UUID org, String fuenteClave, CorreoNormalizador.Normalizado n) {
        String id = n.identificadorExterno();
        int i = id.indexOf("|ENTREGA|");
        if (i < 0) return;
        java.util.List<String> previas = correo.accionesFiltrado(org, fuenteClave, id.substring(0, i) + "|FILTRADO|", n.fechaEvento());
        if (previas.isEmpty()) throw new Rechazo("SIN_FILTRADO_PREVIO");
        if (previas.stream().anyMatch(a -> a.equals("RECHAZAR") || a.equals("DESCARTAR"))) throw new Rechazo("CONTRADICE_FILTRADO");
    }
}
