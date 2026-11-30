package com.incidesec.backend.riesgos.servicio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.incidesec.backend.riesgos.perfil.BancoPerfil;
import com.incidesec.backend.riesgos.perfil.RecorridoPerfil;
import com.incidesec.backend.riesgos.perfil.ResumenPerfil;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.DimensionResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.ItemResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.RecorridoResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.ResumenResponse;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Asistente TEMPORAL del perfil de riesgo: sin repositorio, sin escritura en BD, sin registro de las respuestas (decision D-DB-58: el esquema congelado
 * no tiene donde guardarlas). Cada llamada es pura: mismas respuestas, mismo resultado. La organizacion no interviene: no lee datos de ninguna.
 */
@Service
public class PerfilRiesgoService {

    public RecorridoResponse recorrido(PerfilRequest req) {
        return recorrido(convertir(req));
    }

    public ResumenResponse resumen(PerfilRequest req) {
        Map<String, RecorridoPerfil.Respuesta> guardadas = convertir(req);
        RecorridoPerfil.Resultado r = RecorridoPerfil.reconciliar(guardadas);
        if (!r.completo()) {
            throw new ApiException(HttpStatus.CONFLICT, "PERFIL_INCOMPLETO", "El recorrido no esta completo o tiene respuestas por rehacer.");
        }
        Map<String, Set<String>> cerradas = new HashMap<>();
        for (var p : BancoPerfil.POSICIONES) {
            if (p.cerrada()) {
                cerradas.put(p.id(), guardadas.get(p.id()).codigos());
            }
        }
        ResumenPerfil.Resultado x = ResumenPerfil.resumir(cerradas);
        return new ResumenResponse(x.versionBanco(), x.dimensiones().stream().map(d -> new DimensionResponse(d.dimension(), d.evaluable(), d.declarado())).toList(),
                x.aConfirmar(), x.orientaciones());
    }

    private RecorridoResponse recorrido(Map<String, RecorridoPerfil.Respuesta> guardadas) {
        RecorridoPerfil.Resultado r = RecorridoPerfil.reconciliar(guardadas);
        List<ItemResponse> items = new ArrayList<>();
        for (var i : r.items()) {
            var p = BancoPerfil.posicion(i.posicion());
            items.add(new ItemResponse(i.posicion(), p.tipo().name(), i.variante() == null ? null : i.variante().id(), p.opciones().stream().map(BancoPerfil.Opcion::codigo).toList(),
                    p.excluyentes().stream().sorted().toList(), i.estado().name()));
        }
        return new RecorridoResponse(BancoPerfil.VERSION, BancoPerfil.POSICIONES.size(), List.copyOf(items), r.invalidadas(), r.siguiente(), r.completo());
    }

    /** Mapa validado de respuestas: solo posiciones existentes; el contenido de cada respuesta lo valida el motor al reconciliar (sin eco). */
    private static Map<String, RecorridoPerfil.Respuesta> convertir(PerfilRequest req) {
        Map<String, RecorridoPerfil.Respuesta> m = new HashMap<>();
        for (var e : req.respuestas().entrySet()) {
            if (BancoPerfil.POSICIONES.stream().noneMatch(p -> p.id().equals(e.getKey()))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Posicion desconocida.");
            }
            var v = e.getValue();
            if (v == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Respuesta vacia.");
            }
            m.put(e.getKey(), new RecorridoPerfil.Respuesta(v.varianteId(), new LinkedHashSet<>(v.codigos()), v.texto() == null ? "" : v.texto()));
        }
        return m;
    }
}
