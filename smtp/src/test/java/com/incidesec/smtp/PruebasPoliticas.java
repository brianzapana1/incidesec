package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasCola.enTemporal;
import static com.incidesec.smtp.PruebasCola.idDe;
import static com.incidesec.smtp.PruebasCola.nombres;
import static com.incidesec.smtp.PruebasCola.sinRastro;
import static com.incidesec.smtp.PruebasIntegracion.base;
import static com.incidesec.smtp.PruebasIntegracion.con;
import static com.incidesec.smtp.PruebasIntegracion.config;
import static com.incidesec.smtp.PruebasIntegracion.hastaDestinatario;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.analisis.Analisis;
import com.incidesec.smtp.analisis.AnalizadorMensaje;
import com.incidesec.smtp.analisis.Indicador;
import com.incidesec.smtp.arranque.Configuracion;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.politicas.Accion;
import com.incidesec.smtp.politicas.ClasificadorPoliticas;
import com.incidesec.smtp.politicas.Politica;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Random;
import java.util.Set;

/**
 * Pruebas de F4 con correos SINTÉTICOS: cabeceras, MIME, adjuntos, enlaces, límites, formatos inválidos, esquema y
 * semántica de la política, y la integración con la cola (aceptar, retener, rechazar, diferir, fallo cerrado).
 */
final class PruebasPoliticas {

    private PruebasPoliticas() {
    }

    private static final Sobre SOBRE = new Sobre("cliente.test", "remitente@origen.test", List.of("buzon@lab.invalid"));
    static final String CABECERAS_OK = "From: Ana <ana@origen.test>\r\nTo: buzon@lab.invalid\r\n"
            + "Date: Wed, 25 Nov 2026 10:00:00 -0400\r\nMessage-ID: <1@origen.test>\r\nSubject: prueba\r\n";
    private static final ColaDurable.Limites LIMITES = new ColaDurable.Limites(100, 10L * 1024 * 1024, 0, 64 * 1024);

    static byte[] correo(String texto) {
        return texto.getBytes(StandardCharsets.US_ASCII);
    }

    static Analisis analizar(String texto) {
        return AnalizadorMensaje.analizar(correo(texto), SOBRE.remitente());
    }

    static Set<Indicador> ind(String texto) {
        return analizar(texto).indicadores();
    }

    static String sha256(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    static String multipart(String boundary, String... partes) {
        StringBuilder s = new StringBuilder(CABECERAS_OK).append("MIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=\"")
                .append(boundary).append("\"\r\n\r\npreambulo\r\n");
        for (String p : partes) {
            s.append("--").append(boundary).append("\r\n").append(p).append("\r\n");
        }
        return s.append("--").append(boundary).append("--\r\n").toString();
    }

    static String adjunto(String nombre, byte[] datos) {
        return "Content-Type: application/octet-stream; name=\"" + nombre + "\"\r\nContent-Transfer-Encoding: base64\r\n"
                + "Content-Disposition: attachment; filename=\"" + nombre + "\"\r\n\r\n"
                + Base64.getMimeEncoder().encodeToString(datos);
    }

    static Politica politica(String texto) throws IOException {
        Properties p = new Properties();
        p.load(new StringReader(texto));
        return Politica.desde(p);
    }

    static final String POLITICA = """
            formato=incidesec-smtp-politica/1
            version=3
            predeterminada=ENTREGAR
            reglas=4
            regla.1.codigo=retener-ejecutables
            regla.1.prioridad=10
            regla.1.accion=RETENER
            regla.1.indicadores=ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION
            regla.2.codigo=rechazar-spam
            regla.2.prioridad=20
            regla.2.accion=RECHAZAR
            regla.2.remitentes=@spam.test
            regla.3.codigo=diferir-puntuacion
            regla.3.prioridad=30
            regla.3.accion=DIFERIR
            regla.3.puntuacionMinima=8
            regla.4.codigo=advertir-html
            regla.4.prioridad=40
            regla.4.accion=ADVERTIR
            regla.4.indicadores=ISC_HTML
            regla.4.dominiosDestino=lab.invalid
            """;

    /** Servidor con cola y clasificador; envía {@code texto} como contenido y devuelve la respuesta a DATA. */
    static String enviar(ColaDurable cola, String remitente, String texto) throws Exception {
        String[] r = new String[1];
        con(config(4, 3, 64 * 1024, 3000, 60_000, 10), cola, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                c.enviar("EHLO cliente.test");
                igual("250 2.1.0 OK", c.enviar("MAIL FROM:<" + remitente + ">"));
                igual("250 2.1.5 OK", c.enviar("RCPT TO:<buzon@lab.invalid>"));
                igual("354 End data with <CR><LF>.<CR><LF>", c.enviar("DATA"));
                String cuerpo = texto.endsWith("\r\n") ? texto.substring(0, texto.length() - 2) : texto;
                r[0] = c.enviar(cuerpo.replace("\r\n.", "\r\n..") + "\r\n.");
            }
        });
        return r[0];
    }

    static Metadatos estado(Path dir, String id) throws IOException {
        return Metadatos.leer(Files.readAllBytes(dir.resolve("estado").resolve(id + ".properties")), id, 64 * 1024);
    }

    static void registrar() {
        prueba("F4-CAB-01 cabeceras completas sin indicadores; faltan From, Date y Message-ID; From repetido", () -> {
            igual(Set.of(), ind(CABECERAS_OK + "\r\nhola\r\n"));
            igual(EnumSet.of(Indicador.ISC_SIN_FROM, Indicador.ISC_SIN_DATE, Indicador.ISC_SIN_MESSAGE_ID),
                    EnumSet.copyOf(ind("Subject: x\r\n\r\nhola\r\n")));
            verdadero(ind(CABECERAS_OK + "From: otro@origen.test\r\n\r\nx\r\n").contains(Indicador.ISC_FROM_MULTIPLE), "From repetido");
            igual(0, analizar(CABECERAS_OK + "\r\nhola\r\n").puntuacion());
        });
        prueba("F4-CAB-02 plegado, linea malformada, Reply-To y sobre de otro dominio", () -> {
            igual(Set.of(), ind(CABECERAS_OK.replace("Subject: prueba", "Subject: una\r\n  linea plegada") + "\r\nx\r\n"));
            verdadero(ind(CABECERAS_OK + "esto no es cabecera\r\n\r\nx\r\n").contains(Indicador.ISC_CABECERA_MALFORMADA), "malformada");
            verdadero(ind(CABECERAS_OK + "Reply-To: <cobros@otro.test>\r\n\r\nx\r\n").contains(Indicador.ISC_REPLY_TO_DISTINTO), "reply-to");
            Analisis a = AnalizadorMensaje.analizar(correo(CABECERAS_OK + "\r\nx\r\n"), "rebote@distinto.test");
            igual(Set.of(Indicador.ISC_REMITENTE_SOBRE_DISTINTO), a.indicadores());
            igual(1, a.puntuacion());
            igual(Set.of(), AnalizadorMensaje.analizar(correo(CABECERAS_OK + "\r\nx\r\n"), "").indicadores()); // MAIL FROM:<>
        });
        prueba("F4-CAB-03 limite de cabeceras: mas de 200 marca ISC_LIMITE_ANALISIS", () -> {
            StringBuilder s = new StringBuilder(CABECERAS_OK);
            for (int i = 0; i < 210; i++) {
                s.append("X-Relleno-").append(i).append(": v\r\n");
            }
            verdadero(ind(s + "\r\nx\r\n").contains(Indicador.ISC_LIMITE_ANALISIS), "limite de cabeceras");
        });
        prueba("F4-MIM-01 adjunto base64 factura.pdf.exe: ejecutable, doble extension y SHA-256 del contenido decodificado", () -> {
            byte[] binario = {'M', 'Z', 0, 1, 2, (byte) 0xff, 'x'};
            Analisis a = analizar(multipart("b1", "Content-Type: text/plain\r\n\r\nver adjunto", adjunto("factura.pdf.exe", binario)));
            verdadero(a.indicadores().containsAll(Set.of(Indicador.ISC_ADJUNTO, Indicador.ISC_ADJUNTO_EJECUTABLE,
                    Indicador.ISC_DOBLE_EXTENSION)), "indicadores de adjunto: " + a.indicadores());
            igual(1, a.adjuntos().size());
            igual("factura.pdf.exe", a.adjuntos().get(0).nombre());
            igual(sha256(binario), a.adjuntos().get(0).sha256());
            igual(7L, a.adjuntos().get(0).octetos());
            igual(3, a.partes());
            igual(10, a.puntuacion()); // 0 + 6 + 4
        });
        prueba("F4-MIM-02 multipart anidado con text/html y enlaces; texto plano sin adjuntos", () -> {
            String alternativa = "Content-Type: multipart/alternative; boundary=b2\r\n\r\n--b2\r\nContent-Type: text/plain\r\n\r\n"
                    + "visita https://banco.example/login\r\n--b2\r\nContent-Type: text/html\r\n\r\n"
                    + "<a href=\"http://192.0.2.7/x\">aqui</a>\r\n--b2--";
            Analisis a = analizar(multipart("b1", alternativa));
            verdadero(a.indicadores().containsAll(Set.of(Indicador.ISC_HTML, Indicador.ISC_URL, Indicador.ISC_URL_IP)),
                    "indicadores: " + a.indicadores());
            igual(2, a.urls());
            igual(4, a.partes());
            igual(0, a.adjuntos().size());
        });
        prueba("F4-MIM-03 MIME invalido: sin boundary, sin cierre, base64 roto y codificacion desconocida; nunca lanza", () -> {
            verdadero(ind(CABECERAS_OK + "Content-Type: multipart/mixed\r\n\r\nx\r\n").contains(Indicador.ISC_MIME_MALFORMADO), "sin boundary");
            String sinCierre = CABECERAS_OK + "Content-Type: multipart/mixed; boundary=zz\r\n\r\n--zz\r\nContent-Type: text/plain\r\n\r\nx\r\n";
            verdadero(ind(sinCierre).contains(Indicador.ISC_MIME_MALFORMADO), "sin cierre");
            String roto = multipart("b1", "Content-Type: application/pdf; name=a.pdf\r\nContent-Transfer-Encoding: base64\r\n\r\n%%%%");
            verdadero(ind(roto).contains(Indicador.ISC_MIME_MALFORMADO), "base64 roto");
            verdadero(ind(multipart("b1", "Content-Transfer-Encoding: x-raro\r\n\r\nx")).contains(Indicador.ISC_MIME_MALFORMADO), "codificacion");
            verdadero(ind(CABECERAS_OK + "Content-Type: multipart/mixed; boundary=" + "b".repeat(71) + "\r\n\r\nx\r\n")
                    .contains(Indicador.ISC_MIME_MALFORMADO), "boundary de 71");
        });
        prueba("F4-MIM-04 limites: profundidad MIME 6 y 120 partes marcan ISC_LIMITE_ANALISIS", () -> {
            String dentro = "Content-Type: text/plain\r\n\r\nfondo";
            for (int i = 0; i < 6; i++) {
                dentro = "Content-Type: multipart/mixed; boundary=n" + i + "\r\n\r\n--n" + i + "\r\n" + dentro + "\r\n--n" + i + "--";
            }
            verdadero(ind(multipart("raiz", dentro)).contains(Indicador.ISC_LIMITE_ANALISIS), "profundidad");
            String[] muchas = new String[120];
            java.util.Arrays.fill(muchas, "Content-Type: text/plain\r\n\r\nx");
            Analisis a = analizar(multipart("b1", muchas));
            verdadero(a.indicadores().contains(Indicador.ISC_LIMITE_ANALISIS), "partes");
            igual(AnalizadorMensaje.MAX_PARTES, a.partes());
        });
        prueba("F4-MIM-05 macros y nombre RFC 2231 codificado; quoted-printable decodificado para la huella", () -> {
            String macro = "Content-Type: application/octet-stream\r\nContent-Disposition: attachment; filename*=UTF-8''nota%2Edocm"
                    + "\r\n\r\nzz";
            Analisis a = analizar(multipart("b1", macro));
            verdadero(a.indicadores().contains(Indicador.ISC_ADJUNTO_MACROS), "macros: " + a.indicadores());
            igual("nota.docm", a.adjuntos().get(0).nombre());
            String qp = "Content-Type: text/plain; name=t.txt\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\nhola=3Dmundo=\r\n sigue";
            igual(sha256("hola=mundo sigue".getBytes(StandardCharsets.US_ASCII)), analizar(multipart("b1", qp)).adjuntos().get(0).sha256());
        });
        prueba("F4-URL-01 enlaces a IP ocultas (decimal, hexadecimal, IPv6) se marcan; un nombre no", () -> {
            for (String u : List.of("http://2130706433/", "http://0x7f.0.0.1/", "https://[2001:db8::1]/x", "HTTP://10.0.0.1:8080/")) {
                verdadero(ind(CABECERAS_OK + "\r\nver " + u + "\r\n").contains(Indicador.ISC_URL_IP), "debia marcarse: " + u);
            }
            Set<Indicador> s = ind(CABECERAS_OK + "\r\nver https://intranet.lab.invalid/\r\n");
            verdadero(s.contains(Indicador.ISC_URL) && !s.contains(Indicador.ISC_URL_IP), "nombre normal: " + s);
        });
        prueba("F4-FUZ-01 500 mensajes aleatorios de 7 bits: el analizador nunca lanza", () -> {
            Random azar = new Random(20261125L);
            String alfabeto = "ab:-;=\"\\ \t\r\n.<>@/MIME-Version Content-Type multipart boundary base64 --";
            for (int i = 0; i < 500; i++) {
                StringBuilder s = new StringBuilder();
                int n = azar.nextInt(400);
                for (int j = 0; j < n; j++) {
                    s.append(alfabeto.charAt(azar.nextInt(alfabeto.length())));
                }
                analizar(s.toString());
            }
        });
        prueba("F4-POL-01 politica valida: orden de evaluacion, huella canonica y conflictos de prioridad", () -> {
            Politica p = politica(POLITICA);
            igual(3, p.version());
            igual(List.of("retener-ejecutables", "rechazar-spam", "diferir-puntuacion", "advertir-html"),
                    p.reglas().stream().map(Politica.Regla::codigo).toList());
            // Mismas reglas en otro orden y con valores reordenados: misma huella.
            Politica q = politica(POLITICA.replace("ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION", "isc_doble_extension, ISC_ADJUNTO_EJECUTABLE"));
            igual(p.huella(), q.huella());
            verdadero(!p.huella().equals(politica(POLITICA.replace("version=3", "version=4")).huella()), "la version cambia la huella");
            igual(List.of(), p.conflictos());
            igual(List.of("PRIORIDAD_IGUAL advertir-html diferir-puntuacion"),
                    politica(POLITICA.replace("regla.4.prioridad=40", "regla.4.prioridad=30")).conflictos());
        });
        prueba("F4-POL-02 esquema cerrado: condiciones no evaluables, claves desconocidas y valores invalidos se rechazan", () -> {
            for (String malo : List.of(
                    POLITICA.replace("regla.4.dominiosDestino=lab.invalid", "regla.4.spf=FAIL"),
                    POLITICA.replace("regla.4.dominiosDestino=lab.invalid", "regla.4.simbolos=BAYES_SPAM"),
                    POLITICA.replace("regla.4.dominiosDestino=lab.invalid", "regla.4.asunto=gratis"),
                    POLITICA + "otra=1\n",
                    POLITICA + "regla.5.codigo=fuera\n",
                    POLITICA.replace("regla.4.accion=ADVERTIR", "regla.4.accion=BORRAR"),
                    POLITICA.replace("regla.4.codigo=advertir-html", "regla.4.codigo=rechazar-spam"),
                    POLITICA.replace("regla.4.indicadores=ISC_HTML", "regla.4.indicadores=BAYES_SPAM"),
                    POLITICA.replace("regla.2.remitentes=@spam.test", "regla.2.remitentes=sin-arroba"),
                    POLITICA.replace("predeterminada=ENTREGAR", "predeterminada=RECHAZAR"),
                    POLITICA.replace("formato=incidesec-smtp-politica/1", "formato=otro"),
                    POLITICA.replace("version=3", "version=cero"),
                    POLITICA.replace("regla.3.puntuacionMinima=8", "regla.3.puntuacionMinima=5000"),
                    "formato=incidesec-smtp-politica/1\nversion=1\nreglas=1\nregla.1.codigo=vacia\nregla.1.prioridad=1\nregla.1.accion=RETENER\n")) {
                lanza(IllegalArgumentException.class, () -> politica(malo));
            }
            StringBuilder larga = new StringBuilder();
            for (int i = 0; i < 51; i++) {
                larga.append(i == 0 ? "" : ",").append("d").append(i).append(".test");
            }
            lanza(IllegalArgumentException.class, () -> politica(POLITICA.replace("regla.4.dominiosDestino=lab.invalid",
                    "regla.4.dominiosDestino=" + larga)));
        });
        prueba("F4-POL-03 semantica: Y entre claves, O en listas, primera por prioridad, predeterminada y remitente vacio", () -> {
            Politica p = politica(POLITICA);
            Analisis limpio = new Analisis(Set.of(), 0, 1, List.of(), 0);
            Analisis html = new Analisis(Set.of(Indicador.ISC_HTML), 0, 1, List.of(), 0);
            Analisis ejecutableYHtml = new Analisis(Set.of(Indicador.ISC_ADJUNTO_EJECUTABLE, Indicador.ISC_HTML), 9, 2, List.of(), 0);
            igual(Accion.ENTREGAR, p.evaluar(limpio, SOBRE).accion());
            igual("PREDETERMINADA", p.evaluar(limpio, SOBRE).regla());
            igual(Accion.ADVERTIR, p.evaluar(html, SOBRE).accion());
            Sobre otroDestino = new Sobre("c.test", "a@origen.test", List.of("x@otro.invalid"));
            igual(Accion.ENTREGAR, p.evaluar(html, otroDestino).accion()); // Y: falla dominiosDestino
            Politica.Decision d = p.evaluar(ejecutableYHtml, SOBRE);
            igual(Accion.RETENER, d.accion());
            igual(List.of("retener-ejecutables", "diferir-puntuacion", "advertir-html"), d.coincidentes());
            igual(Accion.RECHAZAR, p.evaluar(limpio, new Sobre("c.test", "x@SPAM.test", SOBRE.destinatarios())).accion());
            igual(Accion.ENTREGAR, p.evaluar(limpio, new Sobre("c.test", "", SOBRE.destinatarios())).accion()); // <> no coincide
            igual(Accion.DIFERIR, p.evaluar(new Analisis(Set.of(Indicador.ISC_URL_IP), 8, 1, List.of(), 1), SOBRE).accion());
            Politica porHuella = politica("formato=incidesec-smtp-politica/1\nversion=1\nreglas=1\nregla.1.codigo=h\n"
                    + "regla.1.prioridad=1\nregla.1.accion=RETENER\nregla.1.adjuntosSha256=" + "A".repeat(64) + "\n");
            Analisis conAdjunto = new Analisis(Set.of(Indicador.ISC_ADJUNTO), 0, 2,
                    List.of(new Analisis.Adjunto("x.bin", "application/octet-stream", 1, "a".repeat(64))), 0);
            igual(Accion.RETENER, porHuella.evaluar(conAdjunto, SOBRE).accion());
            igual(0, Politica.PREDETERMINADA.version());
            igual(Accion.ENTREGAR, Politica.PREDETERMINADA.evaluar(ejecutableYHtml, SOBRE).accion());
        });
        prueba("F4-INT-01 RETENER: 250 con id, estado RETENIDO con la decision trazable y contenido intacto", () -> enTemporal(dir -> {
            Politica p = politica(POLITICA);
            String texto = multipart("b1", "Content-Type: text/plain\r\n\r\nhola", adjunto("factura.pdf.exe", new byte[] {1, 2, 3}));
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(p))) {
                String id = idDe(enviar(cola, "remitente@origen.test", texto));
                Metadatos md = estado(dir, id);
                igual(EstadoMensaje.RETENIDO, md.estado());
                igual("RETENER", md.atributos().get("decision.accion"));
                igual("retener-ejecutables", md.atributos().get("decision.regla"));
                igual("3", md.atributos().get("decision.politica.version"));
                igual(p.huella(), md.atributos().get("decision.politica.sha256"));
                igual("ISC_ADJUNTO,ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION", md.atributos().get("analisis.indicadores"));
                igual(texto, Files.readString(dir.resolve("mensajes").resolve(id + ".eml"), StandardCharsets.US_ASCII));
            }
        }));
        prueba("F4-INT-02 RECHAZAR 550 5.7.1 y DIFERIR 451 4.7.1: nada se acepta ni queda a medias", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(politica(POLITICA)))) {
                igual(ClasificadorPoliticas.RECHAZO, enviar(cola, "malo@spam.test", CABECERAS_OK + "\r\nhola\r\n"));
                String puntuado = "Subject: sin cabeceras\r\nReply-To: <x@otro.test>\r\n\r\nver http://10.1.1.1/\r\n"; // 3+1+1+3=8
                igual(ClasificadorPoliticas.DIFERIDO, enviar(cola, "remitente@origen.test", puntuado));
                igual(0, cola.aceptados());
                sinRastro(dir);
            }
        }));
        prueba("F4-INT-02b cache de politicas de IncideSec sin sincronizar: se difiere (451), nada se acepta; sincronizada, se decide con la politica", () -> enTemporal(dir -> {
            java.util.concurrent.atomic.AtomicBoolean lista = new java.util.concurrent.atomic.AtomicBoolean(false);
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(politica(POLITICA)).conSincronizacion(lista::get))) {
                igual(ClasificadorPoliticas.DIFERIDO, enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nhola\r\n"));
                igual(0, cola.aceptados());
                lista.set(true);
                verdadero(idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nhola\r\n")) != null, "se acepta ya sincronizada");
                igual(1, cola.aceptados());
            }
        }));
        prueba("F4-INT-03 ENTREGAR y ADVERTIR quedan PENDIENTE_ENTREGA; la decision no se confunde con una entrega", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(politica(POLITICA)))) {
                String a = idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nhola\r\n"));
                String b = idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "Content-Type: text/html\r\n\r\n<p>hola</p>\r\n"));
                igual(EstadoMensaje.PENDIENTE_ENTREGA, estado(dir, a).estado());
                igual("PREDETERMINADA", estado(dir, a).atributos().get("decision.regla"));
                igual(EstadoMensaje.PENDIENTE_ENTREGA, estado(dir, b).estado());
                igual("ADVERTIR", estado(dir, b).atributos().get("decision.accion"));
                verdadero(Files.readString(dir.resolve("estado").resolve(b + ".properties"))
                        .contains("destinatario.1.entrega=PENDIENTE"), "la entrega por destinatario sigue pendiente (F6)");
                igual(2, cola.aceptados());
            }
        }));
        prueba("F4-INT-04 error inesperado del analisis: fallo cerrado, se acepta RETENIDO con ERROR_ANALISIS", () -> enTemporal(dir -> {
            ClasificadorPoliticas roto = new ClasificadorPoliticas(Politica.PREDETERMINADA, (datos, remitente) -> {
                throw new IllegalStateException("fallo simulado del analizador");
            });
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, roto)) {
                String id = idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nhola\r\n"));
                Metadatos md = estado(dir, id);
                igual(EstadoMensaje.RETENIDO, md.estado());
                igual("ERROR_ANALISIS", md.atributos().get("decision.regla"));
                igual("ISC_ERROR_ANALISIS", md.atributos().get("analisis.indicadores"));
            }
        }));
        prueba("F4-INT-05 reinicio: RETENIDO y PENDIENTE_ENTREGA se conservan con sus atributos; un estado F2 sigue valido", () -> enTemporal(dir -> {
            String retenido;
            String f2;
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) { // F2: sin clasificador
                f2 = idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nf2\r\n"));
            }
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(politica(POLITICA)))) {
                retenido = idDe(enviar(cola, "remitente@origen.test",
                        multipart("b1", adjunto("a.pdf.exe", new byte[] {9}))));
            }
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                igual(2, cola.recuperacion().validos());
                igual(0, cola.recuperacion().corruptos());
            }
            igual(EstadoMensaje.ACEPTADO, estado(dir, f2).estado());
            igual(EstadoMensaje.RETENIDO, estado(dir, retenido).estado());
            igual("retener-ejecutables", estado(dir, retenido).atributos().get("decision.regla"));
        }));
        prueba("F4-INT-06 atributos manipulados en el estado: valor de control o demasiados se rechazan; ajenos se ignoran", () -> {
            Metadatos base = PruebasCola.ejemplo("ABCDEFGHIJ0123456789");
            String texto = new String(base.serializar(), StandardCharsets.ISO_8859_1);
            igual(base, Metadatos.leer((texto + "\nextra.clave=ignorada\n").getBytes(StandardCharsets.ISO_8859_1), base.id(), 2048));
            lanza(IOException.class, () -> Metadatos.leer((texto + "\ndecision.accion=a\\u0007b\n")
                    .getBytes(StandardCharsets.ISO_8859_1), base.id(), 2048));
            StringBuilder muchos = new StringBuilder(texto);
            for (int i = 0; i < 520; i++) {
                muchos.append("\nanalisis.x").append(i).append("=1");
            }
            lanza(IOException.class, () -> Metadatos.leer(muchos.toString().getBytes(StandardCharsets.ISO_8859_1), base.id(), 2048));
            lanza(IllegalArgumentException.class, () -> new ColaDurable.Clasificacion(null, "250 OK", java.util.Map.of()));
            lanza(IllegalArgumentException.class, () -> new ColaDurable.Clasificacion(EstadoMensaje.RETENIDO, "550 x", java.util.Map.of()));
        });
        prueba("F4-CFG-01 configuracion de politica: archivo valido, invalido impide arrancar, sin cola se rechaza", () -> enTemporal(dir -> {
            Path archivo = dir.resolve("politica.properties");
            Files.writeString(archivo, POLITICA, StandardCharsets.US_ASCII);
            Configuracion c = Configuracion.desdeArgumentos("--directorio-cola=" + dir.resolve("cola"), "--politicas=" + archivo);
            igual(archivo, c.politicas());
            igual(3, ClasificadorPoliticas.politicaDe(c.politicas()).version());
            igual(Politica.PREDETERMINADA, ClasificadorPoliticas.politicaDe(null));
            Files.writeString(archivo, POLITICA.replace("regla.4.dominiosDestino=lab.invalid", "regla.4.dkim=PASS"));
            lanza(IOException.class, () -> ClasificadorPoliticas.politicaDe(archivo));
            lanza(IllegalArgumentException.class, () -> Configuracion.desdeArgumentos("--politicas=" + archivo));
            igual(List.of("politica.properties"), nombres(dir));
        }));
        prueba("F4-REG-01 regresion: sin clasificador la cola F2 sigue aceptando con estado ACEPTADO", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        hastaDestinatario(c);
                        c.enviar("DATA");
                        idDe(c.enviar("Subject: x\r\n\r\nhola\r\n."));
                    }
                });
                igual(1, cola.aceptados());
            }
        }));
        registrarRevision();
    }

    /** Parte con un nombre de adjunto escrito a mano (para probar codificaciones del nombre). */
    static String parteNombrada(String disposicion) {
        return "Content-Type: application/octet-stream\r\nContent-Transfer-Encoding: base64\r\n"
                + "Content-Disposition: attachment; " + disposicion + "\r\n\r\nTVo=";
    }

    /** Regresiones de la revisión focalizada del 2026-11-25 (doc 17). */
    static void registrarRevision() {
        prueba("REV-MIM-01 NUEVO-01 linea de cabecera sin ':' no oculta el Content-Type posterior ni el adjunto", () -> {
            String texto = CABECERAS_OK + "linea sin dos puntos\r\n" + multipart("b1", adjunto("factura.exe", new byte[] {1}))
                    .substring(CABECERAS_OK.length());
            Set<Indicador> i = ind(texto);
            verdadero(i.containsAll(Set.of(Indicador.ISC_CABECERA_MALFORMADA, Indicador.ISC_ADJUNTO_EJECUTABLE)), "indicadores: " + i);
        });
        prueba("REV-MIM-02 NUEVO-02 el adjunto 51 ejecutable se detecta aunque supere el tope de la lista", () -> {
            String[] partes = new String[51];
            for (int k = 0; k < 50; k++) {
                partes[k] = adjunto("doc" + k + ".pdf", new byte[] {(byte) k});
            }
            partes[50] = adjunto("factura.exe", new byte[] {7});
            Analisis a = analizar(multipart("b1", partes));
            verdadero(a.indicadores().containsAll(Set.of(Indicador.ISC_LIMITE_ANALISIS, Indicador.ISC_ADJUNTO_EJECUTABLE)),
                    "indicadores: " + a.indicadores());
            igual(AnalizadorMensaje.MAX_ADJUNTOS, a.adjuntos().size());
        });
        prueba("REV-MIM-03 NUEVO-03 suelo: boundary de 71 caracteres con politica ENTREGAR queda RETENIDO", () -> enTemporal(dir -> {
            String b71 = "x".repeat(71);
            String texto = multipart(b71, adjunto("factura.exe", new byte[] {1}));
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(Politica.PREDETERMINADA))) {
                String id = idDe(enviar(cola, "remitente@origen.test", texto));
                Metadatos md = estado(dir, id);
                igual(EstadoMensaje.RETENIDO, md.estado());
                igual(ClasificadorPoliticas.SUELO, md.atributos().get("decision.regla"));
                verdadero(md.atributos().get("analisis.indicadores").contains("ISC_MIME_MALFORMADO"), "indicador MIME");
            }
        }));
        prueba("REV-EXT-01 H-F4-01/02/04 nombres RFC 2047, continuaciones RFC 2231, punto final y flujo NTFS", () -> {
            for (String disp : List.of("filename=\"=?UTF-8?B?ZmFjdHVyYS5leGU=?=\"", "filename=\"=?ISO-8859-1?Q?factura=2Eexe?=\"",
                    "filename*0=\"fact\"; filename*1=\"ura.exe\"", "filename*0*=UTF-8''fact; filename*1*=ura%2Eexe",
                    "filename=\"factura.exe.\"", "filename=\"factura.exe :\"", "filename=\"factura.exe:flujo\"")) {
                verdadero(ind(multipart("b1", parteNombrada(disp))).contains(Indicador.ISC_ADJUNTO_EJECUTABLE), "no detectado: " + disp);
            }
            verdadero(ind(multipart("b1", parteNombrada("filename=\"=?charset-inexistente?B?eA==?=\"")))
                    .contains(Indicador.ISC_MIME_MALFORMADO), "charset desconocido");
        });
        prueba("REV-MIM-04 H-F4-03 message/rfc822 se analiza por dentro; con base64 se marca malformado", () -> {
            String interno = "Content-Type: message/rfc822\r\n\r\n" + multipart("b9", adjunto("dentro.scr", new byte[] {2}));
            verdadero(ind(multipart("b1", interno)).contains(Indicador.ISC_ADJUNTO_EJECUTABLE), "adjunto del mensaje adjunto");
            String codificado = "Content-Type: message/rfc822\r\nContent-Transfer-Encoding: base64\r\n\r\nQQ==";
            verdadero(ind(multipart("b1", codificado)).contains(Indicador.ISC_MIME_MALFORMADO), "message/rfc822 en base64");
        });
        prueba("REV-MIM-05 NUEVO-04 parametro filename repetido o Content-Type repetido marcan MIME malformado", () -> {
            verdadero(ind(multipart("b1", parteNombrada("filename=\"a.txt\"; filename=\"factura.exe\"")))
                    .contains(Indicador.ISC_MIME_MALFORMADO), "parametro repetido");
            verdadero(ind(CABECERAS_OK + "Content-Type: text/plain\r\nContent-Type: text/html\r\n\r\nx\r\n")
                    .contains(Indicador.ISC_MIME_MALFORMADO), "cabecera repetida");
        });
        prueba("REV-POL-01 H-F4-07 decision.coincidentes guarda 20 codigos y el total; el estado se puede releer", () -> {
            StringBuilder p = new StringBuilder("formato=incidesec-smtp-politica/1\nversion=1\nreglas=25\n");
            for (int k = 1; k <= 25; k++) {
                p.append("regla.").append(k).append(".codigo=r").append("x".repeat(70)).append(k).append('\n')
                        .append("regla.").append(k).append(".prioridad=").append(k).append('\n')
                        .append("regla.").append(k).append(".accion=ADVERTIR\n")
                        .append("regla.").append(k).append(".dominiosDestino=lab.invalid\n");
            }
            Politica.Decision d = politica(p.toString()).evaluar(analizar(CABECERAS_OK + "\r\nx\r\n"), SOBRE);
            igual(25, d.coincidentes().size());
            igual(20, d.comoAtributos().get("decision.coincidentes").split(",").length);
            igual("25", d.comoAtributos().get("decision.coincidentes.total"));
        });
    }
}
