package com.incidesec.backend.integraciones.servicio;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.AdjuntoEvaluacion;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionRequest;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Validacion del cuerpo de POST /api/ingesta/correo/evaluaciones (doc 22 sec. 5.1) y construccion de la "entrada" que se guarda en
 * evaluaciones_correo.entrada. Sin BD: probable en unitarias. Cualquier incumplimiento es 400 ENTRADA_INVALIDA (sin eco del contenido). El caracter NUL
 * se elimina de los textos: PostgreSQL no lo admite en jsonb.
 */
public final class EvaluacionCorreoValidador {

    static final Pattern COLA = Pattern.compile("^[0-9A-Za-z]{6,20}$");
    static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");
    static final Pattern INDICADOR = Pattern.compile("^ISC_[A-Z_]{1,60}$");
    static final Pattern AUTENTICACION = Pattern.compile("^[A-Z]{2,12}$");
    static final Set<String> ACCIONES = Set.of("ENTREGAR", "ADVERTIR", "RETENER");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private EvaluacionCorreoValidador() {
    }

    private static ApiException invalida() {
        return new ApiException(HttpStatus.BAD_REQUEST, "ENTRADA_INVALIDA", "Solicitud de evaluacion invalida.");
    }

    private static void exigir(boolean ok) {
        if (!ok) throw invalida();
    }

    private static String limpio(String s) {
        return s == null ? null : s.replace("\u0000", "");
    }

    private static String texto(String s, int max) {
        String l = limpio(s);
        exigir(l == null || l.length() <= max);
        return l;
    }

    /** Valida y devuelve la entrada normalizada (texto, urls y demas campos; sin organizacion ni fuente). */
    public static ObjectNode entrada(EvaluacionRequest r) {
        exigir(r != null && r.smtpQueueId() != null && COLA.matcher(r.smtpQueueId()).matches() && r.sha256() != null && SHA256.matcher(r.sha256()).matches());
        exigir(r.destinatarios() != null && !r.destinatarios().isEmpty() && r.destinatarios().size() <= 100);
        exigir(r.accionPolitica() != null && ACCIONES.contains(r.accionPolitica()));
        ObjectNode o = JSON.createObjectNode();
        o.put("remitente", texto(r.remitente(), 320));
        var dest = o.putArray("destinatarios");
        for (String d : r.destinatarios()) {
            exigir(d != null && !d.isBlank() && d.length() <= 320);
            dest.add(limpio(d));
        }
        o.put("asunto", texto(r.asunto(), 998));
        o.put("texto", texto(r.texto(), 20_000));
        List<String> urls = r.urls() == null ? List.of() : r.urls();
        exigir(urls.size() <= 50);
        var u = o.putArray("urls");
        for (String x : urls) {
            exigir(x != null && x.length() <= 2048);
            u.add(limpio(x));
        }
        List<AdjuntoEvaluacion> adj = r.adjuntos() == null ? List.of() : r.adjuntos();
        exigir(adj.size() <= 50);
        var a = o.putArray("adjuntos");
        for (AdjuntoEvaluacion x : adj) {
            exigir(x != null && (x.sha256() == null || SHA256.matcher(x.sha256()).matches()) && (x.tamano() == null || x.tamano() >= 0));
            var n = a.addObject();
            n.put("nombre", texto(x.nombre(), 255));
            n.put("tipo", texto(x.tipo(), 255));
            if (x.tamano() != null) n.put("tamano", x.tamano());
            else n.putNull("tamano");
            n.put("sha256", x.sha256());
        }
        var au = o.putObject("autenticacion");
        if (r.autenticacion() != null) {
            for (String v : new String[] { r.autenticacion().spf(), r.autenticacion().dkim(), r.autenticacion().dmarc() }) {
                exigir(v == null || AUTENTICACION.matcher(v).matches());
            }
            au.put("spf", r.autenticacion().spf());
            au.put("dkim", r.autenticacion().dkim());
            au.put("dmarc", r.autenticacion().dmarc());
        }
        List<String> ind = r.indicadores() == null ? List.of() : r.indicadores();
        exigir(ind.size() <= 64);
        var i = o.putArray("indicadores");
        for (String x : ind) {
            exigir(x != null && INDICADOR.matcher(x).matches());
            i.add(x);
        }
        o.put("accionPolitica", r.accionPolitica());
        o.put("truncado", Boolean.TRUE.equals(r.truncado()));
        if (r.fechaAceptacion() != null) o.put("fechaAceptacion", r.fechaAceptacion().toString());
        exigir(r.versionPolitica() == null || r.versionPolitica().length() <= 80);
        return o;
    }
}
