package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio.Ejecucion;
import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Normalizada;
import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.EventoEntrada;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.IngestaResponse;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.LoteRequest;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.ResultadoEvento;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Registro de senales tecnicas recibidas de una fuente autorizada. Una senal NO es un incidente: nace PENDIENTE.
 *
 * Frontera de confianza: {@link ContextoFuente} lo produce unicamente la capa que valido la credencial de la fuente; aqui jamas se
 * toma una organizacion del payload. Se vuelve a comprobar en BD que la fuente exista en esa organizacion y siga activa.
 *
 * Transaccion: UNA por lote. Ingesta PARCIAL: cada evento se acepta o se rechaza por separado (los validos se conservan; el rechazo
 * no depende de la BD, asi que no hace falta savepoint). Duplicado = el indice unico ux_senales_externas; el INSERT ... ON CONFLICT
 * DO NOTHING lo resuelve de forma atomica, tambien ante lotes concurrentes. Reintento del lote con la misma idempotenciaClave:
 * se devuelve el resultado guardado sin reprocesar. Un error inesperado revierte TODO el lote (incluida la ejecucion), por lo
 * que el emisor puede reintentar con seguridad.
 */
@Service
public class IngestaService {

    /** Identidad ya autenticada de la fuente emisora. */
    public record ContextoFuente(UUID organizacionId, UUID fuenteId) {
    }

    private final FuenteRepositorio fuentes;
    private final IngestaRepositorio repo;
    private final AuditoriaService auditoria;
    private final Clock reloj;

    @org.springframework.beans.factory.annotation.Autowired
    public IngestaService(FuenteRepositorio fuentes, IngestaRepositorio repo, AuditoriaService auditoria) {
        this(fuentes, repo, auditoria, Clock.systemUTC());
    }

    IngestaService(FuenteRepositorio fuentes, IngestaRepositorio repo, AuditoriaService auditoria, Clock reloj) {
        this.fuentes = fuentes;
        this.repo = repo;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    @Transactional
    public IngestaResponse ingerir(ContextoFuente ctx, LoteRequest lote) {
        UUID org = ctx.organizacionId();
        // Mensaje unico para fuente inexistente, ajena o inactiva: no revela cual de los casos fue.
        Fila fuente = fuentes.compartir(org, ctx.fuenteId()).filter(Fila::activa)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "FUENTE_NO_AUTORIZADA", "Fuente no autorizada."));
        if (lote == null || lote.eventos() == null || lote.eventos().isEmpty() || lote.eventos().size() > IngestaDtos.MAX_EVENTOS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LOTE_INVALIDO", "El lote debe traer entre 1 y " + IngestaDtos.MAX_EVENTOS + " eventos.");
        }
        String clave = lote.idempotenciaClave() == null || lote.idempotenciaClave().isBlank() ? null : lote.idempotenciaClave().trim();
        if (clave != null && !clave.matches("[A-Za-z0-9_.:-]{1,180}")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LOTE_INVALIDO", "La clave de idempotencia solo admite letras, numeros y . _ : -");
        }
        Ejecucion ej = repo.iniciar(org, fuente.id(), clave).orElse(null);
        if (ej == null) { // el lote ya fue procesado: se devuelve su resultado
            Ejecucion previa = repo.porIdempotencia(org, fuente.id(), clave).orElseThrow();
            return new IngestaResponse(previa.id(), previa.correlacionId(), previa.estado(), true, previa.recibidos(), previa.registrados(),
                    previa.duplicados(), previa.fallidos(), List.of());
        }
        List<ResultadoEvento> resultados = new ArrayList<>();
        int registrados = 0;
        int duplicados = 0;
        int fallidos = 0;
        List<EventoEntrada> eventos = lote.eventos();
        for (int i = 0; i < eventos.size(); i++) {
            try {
                Normalizada n = NormalizadorSenal.normalizar(eventos.get(i), reloj);
                boolean nueva = repo.insertarSiNueva(org, fuente.tipo(), fuente.clave(), n.identificadorExterno(), n.titulo(), n.descripcion(),
                        n.fechaEvento(), n.severidadTecnica(), n.hashOrigen(), n.payloadJson());
                resultados.add(new ResultadoEvento(i, nueva ? "REGISTRADA" : "DUPLICADA", null));
                if (nueva) registrados++; else duplicados++;
            } catch (Rechazo r) {
                resultados.add(new ResultadoEvento(i, "RECHAZADA", r.codigo()));
                fallidos++;
            }
        }
        String estado = fallidos == 0 ? "COMPLETADA" : (registrados + duplicados > 0 ? "PARCIAL" : "FALLIDA");
        repo.finalizar(org, ej.id(), estado, eventos.size(), registrados, duplicados, fallidos);
        auditoria.registrarAtomico(org, null, "INGESTA_REGISTRADA", "ejecucion_ingesta", ej.id(),
                "ESTADO:" + estado + ",NUEVAS:" + registrados + ",DUPLICADAS:" + duplicados + ",RECHAZADAS:" + fallidos);
        return new IngestaResponse(ej.id(), ej.correlacionId(), estado, false, eventos.size(), registrados, duplicados, fallidos, resultados);
    }
}
