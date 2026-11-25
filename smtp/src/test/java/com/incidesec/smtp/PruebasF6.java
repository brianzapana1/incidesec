package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasCola.enTemporal;
import static com.incidesec.smtp.PruebasPoliticas.CABECERAS_OK;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.entrega.EntregaMaildir;
import com.incidesec.smtp.integracion.Ordenes;
import com.incidesec.smtp.integracion.Outbox;
import com.incidesec.smtp.politicas.ClasificadorPoliticas;
import com.incidesec.smtp.politicas.Politica;
import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Pruebas de F6: entrega Maildir de laboratorio, por destinatario, durable, idempotente y con traza. */
final class PruebasF6 {

    private PruebasF6() {
    }

    private static final ColaDurable.Limites LIMITES = new ColaDurable.Limites(100, 10L * 1024 * 1024, 0, 64 * 1024);
    static final Set<String> BUZONES = Set.of("buzon@lab.invalid", "postmaster@lab.invalid");

    /** Acepta un mensaje por la API de la cola (sin SMTP) y devuelve su identificador. */
    static String aceptar(ColaDurable cola, List<String> destinatarios, String texto) throws Exception {
        byte[] b = texto.getBytes(StandardCharsets.US_ASCII);
        try (Aceptacion.Borrador br = cola.abrir(new Sobre("cliente.test", "a@origen.test", destinatarios), "c1", "127.0.0.1")) {
            br.salida().write(b);
            Aceptacion.Respuesta r = br.confirmar(b.length, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)));
            verdadero(r.linea().startsWith("250"), "aceptado: " + r.linea());
            return r.idCola();
        }
    }

    static ColaDurable cola(Path dir, Politica p) throws IOException {
        return ColaDurable.abrir(dir.resolve("cola"), LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(p));
    }

    static EntregaMaildir maildir(ColaDurable c, Path dir, Set<String> buzones, AtomicReference<Instant> reloj) throws IOException {
        return new EntregaMaildir(c, dir.resolve("buzones"), "smtp.lab.invalid", buzones, md -> List.of(), reloj::get);
    }

    static List<String> en(Path dir, String buzon, String sub) throws IOException {
        return PruebasCola.nombres(dir.resolve("buzones").resolve(buzon).resolve(sub));
    }

    static Politica politica(String texto) throws IOException {
        return PruebasPoliticas.politica(texto);
    }

    static final String RETENER_TODO = "formato=incidesec-smtp-politica/1\nversion=1\nreglas=1\nregla.1.codigo=r\nregla.1.prioridad=1\n"
            + "regla.1.accion=RETENER\nregla.1.dominiosDestino=lab.invalid\n";

    static void registrar() {
        prueba("F6-ENT-01 PENDIENTE_ENTREGA: copia en new/ con Return-Path y Received; original intacto; ENTREGADO; visor", () -> enTemporal(dir -> {
            AtomicReference<Instant> reloj = new AtomicReference<>(Instant.parse("2026-11-25T12:00:00Z"));
            try (ColaDurable c = cola(dir, Politica.PREDETERMINADA)) {
                String texto = CABECERAS_OK + "\r\nhola\r\n";
                String id = aceptar(c, List.of("buzon@lab.invalid"), texto);
                String shaOriginal = c.leer(id).orElseThrow().sha256();
                maildir(c, dir, BUZONES, reloj).ejecutar();
                igual(List.of(id + ".1.incidesec"), en(dir, "buzon@lab.invalid", "new"));
                igual(List.of(), en(dir, "buzon@lab.invalid", "tmp"));
                String copia = Files.readString(dir.resolve("buzones/buzon@lab.invalid/new/" + id + ".1.incidesec"), StandardCharsets.ISO_8859_1);
                verdadero(copia.startsWith("Return-Path: <a@origen.test>\r\nReceived: from cliente.test ([127.0.0.1])\r\n\tby smtp.lab.invalid "
                        + "(IncideSec-SMTP) with ESMTP id " + id + "\r\n\tfor <buzon@lab.invalid>; "), copia);
                verdadero(copia.contains("X-IncideSec-Cola: " + id + "; sha256-original=" + shaOriginal + "\r\n"), "traza de cola");
                verdadero(copia.endsWith(texto), "el original va completo y sin cambios al final");
                Metadatos md = c.leer(id).orElseThrow();
                igual(EstadoMensaje.ENTREGADO, md.estado());
                igual("ENTREGADO", md.entrega(1));
                igual(shaOriginal, md.sha256()); // la evidencia original no cambia
                igual(PruebasF5.sha256(copia).length(), md.atributos().get("entrega.1.sha256").length());
                verdadero(Files.readString(c.contenido(id), StandardCharsets.ISO_8859_1).equals(texto), "mensajes/ intacto");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                igual(0, visor(new String[] {dir.resolve("buzones").toString(), "buzon@lab.invalid"}, new PrintStream(out)));
                verdadero(out.toString().contains("cola=" + id + " sha256-original=" + shaOriginal) && out.toString().contains("asunto=prueba"),
                        out.toString());
            }
        }));
        prueba("F6-ENT-02 RETENIDO nunca se entrega; tras LIBERAR (orden) se entrega; liberado no es entregado", () -> enTemporal(dir -> {
            AtomicReference<Instant> reloj = new AtomicReference<>(Instant.now());
            try (ColaDurable c = cola(dir, politica(RETENER_TODO))) {
                String id = aceptar(c, List.of("buzon@lab.invalid"), CABECERAS_OK + "\r\nx\r\n");
                EntregaMaildir m = maildir(c, dir, BUZONES, reloj);
                m.ejecutar();
                igual(List.of(), en(dir, "buzon@lab.invalid", "new"));
                igual(EstadoMensaje.RETENIDO, c.leer(id).orElseThrow().estado());
                new Ordenes(c).tratar(Map.of("id", "00000000-0000-0000-0000-0000000000f6", "tipo", "LIBERAR", "smtpQueueId", id));
                igual(EstadoMensaje.LIBERADO, c.leer(id).orElseThrow().estado());
                igual(List.of(), en(dir, "buzon@lab.invalid", "new")); // liberar todavía no entrega
                m.ejecutar();
                igual(1, en(dir, "buzon@lab.invalid", "new").size());
                igual(EstadoMensaje.ENTREGADO, c.leer(id).orElseThrow().estado());
            }
        }));
        prueba("F6-ENT-03 varios destinatarios: uno sin buzon local falla y el otro se entrega; estado por destinatario", () -> enTemporal(dir -> {
            AtomicReference<Instant> reloj = new AtomicReference<>(Instant.now());
            try (ColaDurable c = cola(dir, Politica.PREDETERMINADA)) {
                String id = aceptar(c, List.of("buzon@lab.invalid", "postmaster@lab.invalid"), CABECERAS_OK + "\r\nx\r\n");
                maildir(c, dir, Set.of("buzon@lab.invalid"), reloj).ejecutar(); // postmaster sin buzón creado
                Metadatos md = c.leer(id).orElseThrow();
                igual("ENTREGADO", md.entrega(1));
                igual("FALLIDO", md.entrega(2));
                igual("BUZON_INEXISTENTE", md.atributos().get("entrega.2.motivo"));
                igual(EstadoMensaje.ENTREGA_FALLIDA, md.estado());
                verdadero(Files.readString(c.directorio().resolve("estado").resolve(id + ".properties"))
                        .contains("destinatario.1.entrega=ENTREGADO"), "estado legible por destinatario");
            }
        }));
        prueba("F6-ENT-04 caida entre publicar y anotar: la copia ya en new/ o cur/ no se duplica", () -> enTemporal(dir -> {
            AtomicReference<Instant> reloj = new AtomicReference<>(Instant.now());
            try (ColaDurable c = cola(dir, Politica.PREDETERMINADA)) {
                String a = aceptar(c, List.of("buzon@lab.invalid"), CABECERAS_OK + "\r\nuno\r\n");
                String b = aceptar(c, List.of("buzon@lab.invalid"), CABECERAS_OK + "\r\ndos\r\n");
                EntregaMaildir m = maildir(c, dir, BUZONES, reloj);
                Path buzon = dir.resolve("buzones/buzon@lab.invalid");
                Files.writeString(buzon.resolve("new").resolve(a + ".1.incidesec"), "copia previa");
                // Maildir marca lo leido con ":2,S"; Windows no admite ":" en nombres, alli se usa ";2,S" (solo cambia el sufijo).
                String banderas = System.getProperty("os.name").startsWith("Windows") ? ";2,S" : ":2,S";
                Files.writeString(buzon.resolve("cur").resolve(b + ".1.incidesec" + banderas), "leida por un cliente");
                m.ejecutar();
                igual(1, en(dir, "buzon@lab.invalid", "new").size());
                igual(1, en(dir, "buzon@lab.invalid", "cur").size());
                igual(EstadoMensaje.ENTREGADO, c.leer(a).orElseThrow().estado());
                igual(EstadoMensaje.ENTREGADO, c.leer(b).orElseThrow().estado());
            }
        }));
        prueba("F6-ENT-05 fallo temporal de escritura: reintento con espera, sin entregar antes de tiempo; luego entrega", () -> enTemporal(dir -> {
            AtomicReference<Instant> reloj = new AtomicReference<>(Instant.parse("2026-11-25T12:00:00Z"));
            AtomicBoolean romper = new AtomicBoolean(true);
            SistemaArchivos fs = new SistemaArchivos() {
                @Override
                public FileChannel crear(Path a) throws IOException {
                    if (romper.get() && a.toString().contains("buzones")) {
                        throw new IOException("disco lleno simulado");
                    }
                    return SistemaArchivos.REAL.crear(a);
                }

                @Override
                public void forzar(FileChannel canal) throws IOException {
                    SistemaArchivos.REAL.forzar(canal);
                }

                @Override
                public void mover(Path o, Path d) throws IOException {
                    SistemaArchivos.REAL.mover(o, d);
                }

                @Override
                public void sincronizarDirectorio(Path d) throws IOException {
                    SistemaArchivos.REAL.sincronizarDirectorio(d);
                }

                @Override
                public long espacioUtil(Path d) throws IOException {
                    return SistemaArchivos.REAL.espacioUtil(d);
                }

                @Override
                public boolean sincronizaDirectorios() {
                    return SistemaArchivos.REAL.sincronizaDirectorios();
                }
            };
            try (ColaDurable c = ColaDurable.abrir(dir.resolve("cola"), LIMITES, fs, new ClasificadorPoliticas(Politica.PREDETERMINADA))) {
                String id = aceptar(c, List.of("buzon@lab.invalid"), CABECERAS_OK + "\r\nx\r\n");
                EntregaMaildir m = maildir(c, dir, BUZONES, reloj);
                m.ejecutar();
                Metadatos md = c.leer(id).orElseThrow();
                igual(EstadoMensaje.PENDIENTE_ENTREGA, md.estado());
                igual("1", md.atributos().get("entrega.intentos"));
                igual("PENDIENTE", md.entrega(1));
                romper.set(false);
                m.ejecutar(); // la espera no ha pasado
                igual(List.of(), en(dir, "buzon@lab.invalid", "new"));
                reloj.set(reloj.get().plusSeconds(3600));
                m.ejecutar();
                igual(EstadoMensaje.ENTREGADO, c.leer(id).orElseThrow().estado());
                igual(1, en(dir, "buzon@lab.invalid", "new").size());
            }
        }));
        prueba("F6-ENT-06 integridad: contenido alterado no se entrega (FALLIDO INTEGRIDAD_FALLIDA) y se conserva", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, Politica.PREDETERMINADA)) {
                String id = aceptar(c, List.of("buzon@lab.invalid"), CABECERAS_OK + "\r\nx\r\n");
                byte[] b = Files.readAllBytes(c.contenido(id));
                b[b.length - 3] ^= 1;
                Files.write(c.contenido(id), b);
                maildir(c, dir, BUZONES, new AtomicReference<>(Instant.now())).ejecutar();
                igual(List.of(), en(dir, "buzon@lab.invalid", "new"));
                igual("INTEGRIDAD_FALLIDA", c.leer(id).orElseThrow().atributos().get("entrega.1.motivo"));
                verdadero(Files.exists(c.contenido(id)), "la evidencia no se borra");
            }
        }));
        prueba("F6-ENT-07 cabeceras: HELO saneado, ADVERTIR marcado, cabecera extra con salto rechazada; buzon invalido", () -> enTemporal(dir -> {
            String advertir = "formato=incidesec-smtp-politica/1\nversion=1\nreglas=1\nregla.1.codigo=adv\nregla.1.prioridad=1\n"
                    + "regla.1.accion=ADVERTIR\nregla.1.dominiosDestino=lab.invalid\n";
            try (ColaDurable c = cola(dir, politica(advertir))) {
                byte[] t = (CABECERAS_OK + "\r\nx\r\n").getBytes(StandardCharsets.US_ASCII);
                String id;
                try (Aceptacion.Borrador br = c.abrir(new Sobre("raro;(x)", "", List.of("buzon@lab.invalid")), "c2", "127.0.0.1")) {
                    br.salida().write(t);
                    id = br.confirmar(t.length, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(t))).idCola();
                }
                EntregaMaildir m = maildir(c, dir, BUZONES, new AtomicReference<>(Instant.now()));
                m.ejecutar();
                String s = Files.readString(dir.resolve("buzones/buzon@lab.invalid/new/" + id + ".1.incidesec"), StandardCharsets.ISO_8859_1);
                verdadero(s.startsWith("Return-Path: <>\r\nReceived: from raro__x_ ("), s);
                verdadero(s.contains("X-IncideSec-Advertencia: politica=adv\r\n"), "advertencia");
                EntregaMaildir conSalto = new EntregaMaildir(c, dir.resolve("b2"), "smtp.lab.invalid", BUZONES,
                        md -> List.of("X-A: b\r\nX-Inyectada: 1"), Instant::now);
                String otro = aceptar(c, List.of("buzon@lab.invalid"), CABECERAS_OK + "\r\ny\r\n");
                conSalto.ejecutar(); // H-DOC-F5F7-01: el error de un mensaje se registra y no corta la vuelta
                igual(EstadoMensaje.PENDIENTE_ENTREGA, c.leer(otro).orElseThrow().estado());
                lanza(IllegalArgumentException.class, () -> new EntregaMaildir(c, dir.resolve("b3"), "s", Set.of(".oculto@lab.invalid"),
                        md -> List.of(), Instant::now));
            }
        }));
        prueba("F6-OUT-01 eventos ENTREGA solo tras FILTRADO; ENTREGADO y FALLIDO por destinatario", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, Politica.PREDETERMINADA)) {
                Outbox o = new Outbox(c, "t");
                String id = aceptar(c, List.of("buzon@lab.invalid", "postmaster@lab.invalid"), CABECERAS_OK + "\r\nx\r\n");
                maildir(c, dir, Set.of("buzon@lab.invalid"), new AtomicReference<>(Instant.now())).ejecutar();
                List<Outbox.Pendiente> p = o.pendientes(100);
                igual(id + ".F", p.get(0).marcador()); // primero FILTRADO
                igual(1, p.size());
                o.confirmar(p.get(0));
                p = o.pendientes(100);
                igual(id + ".E", p.get(0).marcador());
                igual("ENTREGA", p.get(0).eventos().get(0).get("fase"));
                igual("ENTREGADO", p.get(0).eventos().get(0).get("estadoRelay"));
                igual("FALLIDO", p.get(0).eventos().get(1).get("estadoRelay"));
                o.confirmar(p.get(0));
                igual(0, o.pendientes(100).size());
            }
        }));
        prueba("F6-REC-01 reinicio: ENTREGADO persiste y no se vuelve a entregar", () -> enTemporal(dir -> {
            String id;
            try (ColaDurable c = cola(dir, Politica.PREDETERMINADA)) {
                id = aceptar(c, List.of("buzon@lab.invalid"), CABECERAS_OK + "\r\nx\r\n");
                maildir(c, dir, BUZONES, new AtomicReference<>(Instant.now())).ejecutar();
            }
            try (ColaDurable c = ColaDurable.abrir(dir.resolve("cola"), LIMITES, SistemaArchivos.REAL)) {
                igual(1, c.recuperacion().validos());
                igual(EstadoMensaje.ENTREGADO, c.leer(id).orElseThrow().estado());
                Files.delete(dir.resolve("buzones/buzon@lab.invalid/new/" + id + ".1.incidesec")); // el usuario lo borra
                maildir(c, dir, BUZONES, new AtomicReference<>(Instant.now())).ejecutar();
                igual(List.of(), en(dir, "buzon@lab.invalid", "new")); // ya entregado: no se reentrega
            }
        }));
    }

    static int visor(String[] args, PrintStream out) throws Exception {
        java.lang.reflect.Method m = Class.forName("com.incidesec.smtp.entrega.VisorBuzon").getDeclaredMethod("listar", String[].class, PrintStream.class);
        m.setAccessible(true);
        return (int) m.invoke(null, args, out);
    }
}
