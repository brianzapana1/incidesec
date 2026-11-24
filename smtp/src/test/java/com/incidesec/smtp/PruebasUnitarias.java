package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.arranque.Configuracion;
import com.incidesec.smtp.destinatarios.PoliticaDestinatarios;
import com.incidesec.smtp.destinatarios.PoliticaDestinatarios.Decision;
import com.incidesec.smtp.protocolo.Comando;
import com.incidesec.smtp.protocolo.LectorLineas;
import com.incidesec.smtp.protocolo.RutaSmtp;
import com.incidesec.smtp.recepcion.LectorDatos;
import com.incidesec.smtp.recepcion.LectorDatos.Defecto;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Pruebas unitarias: sin sockets, con flujos en memoria. */
final class PruebasUnitarias {

    private PruebasUnitarias() {
    }

    static LectorLineas lector(String octetos) {
        return new LectorLineas(new ByteArrayInputStream(octetos.getBytes(StandardCharsets.ISO_8859_1)),
                System.nanoTime() + 60_000_000_000L);
    }

    static String texto(byte[] b) {
        return new String(b, StandardCharsets.ISO_8859_1);
    }

    static void registrar() {
        // ---- LectorLineas ----
        prueba("U-LIN-01 lineas terminadas en CRLF y fin limpio", () -> {
            LectorLineas l = lector("EHLO a.test\r\nQUIT\r\n");
            igual("EHLO a.test", texto(l.leer(512).contenido()));
            igual("QUIT", texto(l.leer(512).contenido()));
            igual(null, l.leer(512));
        });
        prueba("U-LIN-02 LF suelto no termina la linea y se marca", () -> {
            LectorLineas.Linea linea = lector("NOOP\nNOOP\r\n").leer(512);
            verdadero(linea.finInvalido(), "debia marcar finInvalido");
            igual("NOOP\nNOOP", texto(linea.contenido()));
        });
        prueba("U-LIN-03 CR suelto no termina la linea y se marca", () -> {
            LectorLineas.Linea linea = lector("NO\rOP\r\n").leer(512);
            verdadero(linea.finInvalido(), "debia marcar finInvalido");
            igual("NO\rOP", texto(linea.contenido()));
        });
        prueba("U-LIN-04 CR CR LF: el primer CR es suelto", () -> {
            LectorLineas.Linea linea = lector("A\r\r\n").leer(512);
            verdadero(linea.finInvalido(), "debia marcar finInvalido");
            igual("A\r", texto(linea.contenido()));
        });
        prueba("U-LIN-05 linea de 512 octetos se acepta y la de 513 se marca excedida", () -> {
            LectorLineas l = lector("x".repeat(510) + "\r\n" + "y".repeat(511) + "\r\nNOOP\r\n");
            LectorLineas.Linea justa = l.leer(512);
            verdadero(!justa.excedida(), "512 octetos no debia exceder");
            igual(510, justa.contenido().length);
            LectorLineas.Linea larga = l.leer(512);
            verdadero(larga.excedida(), "513 octetos debia exceder");
            igual(510, larga.contenido().length);
            igual("NOOP", texto(l.leer(512).contenido()));
        });
        prueba("U-LIN-06 cierre a mitad de linea lanza EOFException", () -> {
            LectorLineas l = lector("MAIL FROM");
            lanza(EOFException.class, () -> l.leer(512));
            LectorLineas l2 = lector("MAIL\r");
            lanza(EOFException.class, () -> l2.leer(512));
        });
        prueba("U-LIN-07 duracion maxima vencida lanza SocketTimeoutException", () -> {
            LectorLineas l = new LectorLineas(new ByteArrayInputStream("NOOP\r\n".getBytes(StandardCharsets.US_ASCII)),
                    System.nanoTime() - 1);
            lanza(SocketTimeoutException.class, () -> l.leer(512));
        });

        prueba("U-LIN-08 la espera de cada lectura se acota al tiempo restante de la sesion (H-F1-05)", () -> {
            List<Integer> esperas = new ArrayList<>();
            LectorLineas l = new LectorLineas(new ByteArrayInputStream("NOOP\r\n".getBytes(StandardCharsets.US_ASCII)),
                    System.nanoTime() + 300_000_000L, esperas::add);
            igual("NOOP", texto(l.leer(512).contenido()));
            verdadero(!esperas.isEmpty(), "debia fijar la espera antes de leer");
            for (int ms : esperas) {
                verdadero(ms >= 1 && ms <= 300, "espera fuera de (0, 300] ms: " + ms);
            }
        });

        // ---- LectorDatos ----
        prueba("U-DAT-09 octeto >= 0x80 sin 8BITMIME es defecto; 7 bits con TAB se acepta (H-F1-07)", () -> {
            LectorDatos.Mensaje ocho = LectorDatos.leer(lector("Subject: café\r\n.\r\n"), 1000);
            igual(Defecto.OCTETO_8_BITS, ocho.defecto());
            igual(null, ocho.contenido());
            LectorDatos.Mensaje siete = LectorDatos.leer(lector("Subject: a\tb\r\n.\r\n"), 1000);
            igual(Defecto.NINGUNO, siete.defecto());
            igual("Subject: a\tb\r\n", texto(siete.contenido()));
        });
        prueba("U-DAT-01 dot-stuffing, terminacion y SHA-256", () -> {
            LectorLineas l = lector("Subject: x\r\n\r\n..linea con punto\r\n.\r\nQUIT\r\n");
            LectorDatos.Mensaje m = LectorDatos.leer(l, 1000);
            igual(Defecto.NINGUNO, m.defecto());
            String esperado = "Subject: x\r\n\r\n.linea con punto\r\n";
            igual(esperado, texto(m.contenido()));
            igual((long) esperado.length(), m.octetos());
            igual(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(esperado.getBytes(StandardCharsets.ISO_8859_1))), m.sha256());
            igual("QUIT", texto(l.leer(512).contenido()));
        });
        prueba("U-DAT-02 mensaje vacio: el punto inmediato termina DATA", () -> {
            LectorDatos.Mensaje m = LectorDatos.leer(lector(".\r\n"), 1000);
            igual(Defecto.NINGUNO, m.defecto());
            igual(0, m.contenido().length);
        });
        prueba("U-DAT-03 punto dentro de una linea no termina DATA", () -> {
            LectorDatos.Mensaje m = LectorDatos.leer(lector("a.\r\n .\r\n.\r\n"), 1000);
            igual("a.\r\n .\r\n", texto(m.contenido()));
        });
        for (String falso : List.of("\n.\n", "\r.\r", "\r\n.\n", "\n.\r\n")) {
            String nombre = falso.replace("\r", "\\r").replace("\n", "\\n");
            prueba("U-DAT-04 P-SMUG-01 '" + nombre + "' no termina DATA y el mensaje se rechaza", () -> {
                LectorLineas l = lector("Hola" + falso + "MAIL FROM:<x@evil.test>\r\n.\r\nNOOP\r\n");
                LectorDatos.Mensaje m = LectorDatos.leer(l, 1000);
                igual(Defecto.FIN_DE_LINEA_INVALIDO, m.defecto());
                igual(null, m.contenido());
                igual("NOOP", texto(l.leer(512).contenido()));
            });
        }
        prueba("U-DAT-05 tamano justo en el limite se acepta; un octeto mas se rechaza", () -> {
            igual(Defecto.NINGUNO, LectorDatos.leer(lector("12345678\r\n.\r\n"), 10).defecto());
            LectorLineas l = lector("123456789\r\notra\r\n.\r\nNOOP\r\n");
            igual(Defecto.TAMANO_EXCEDIDO, LectorDatos.leer(l, 10).defecto());
            igual("NOOP", texto(l.leer(512).contenido()));
        });
        prueba("U-DAT-06 linea de 1000 octetos se acepta; la de 1001 se rechaza", () -> {
            igual(Defecto.NINGUNO, LectorDatos.leer(lector("a".repeat(998) + "\r\n.\r\n"), 5000).defecto());
            igual(Defecto.LINEA_DEMASIADO_LARGA,
                    LectorDatos.leer(lector("a".repeat(999) + "\r\n.\r\n"), 5000).defecto());
        });
        prueba("U-DAT-07 el punto que llega con dot-stuffing en una linea larga no termina", () -> {
            // ".." + 997 'a' = 999 octetos de contenido; tras quitar el punto quedan 998: debe exceder igual
            igual(Defecto.LINEA_DEMASIADO_LARGA,
                    LectorDatos.leer(lector(".." + "a".repeat(997) + "\r\n.\r\n"), 5000).defecto());
        });
        prueba("U-DAT-08 cierre durante DATA lanza EOFException", () ->
                lanza(EOFException.class, () -> LectorDatos.leer(lector("Hola\r\n"), 1000)));

        // ---- Comando ----
        prueba("U-CMD-01 verbo en mayusculas y argumento tras el primer espacio", () -> {
            Comando c = Comando.analizar("mail FROM:<a@b.test> SIZE=1".getBytes(StandardCharsets.US_ASCII));
            igual("MAIL", c.verbo());
            igual("FROM:<a@b.test> SIZE=1", c.argumento());
            igual(new Comando("QUIT", ""), Comando.analizar("QUIT".getBytes(StandardCharsets.US_ASCII)));
            igual(new Comando("", ""), Comando.analizar(new byte[0]));
        });
        prueba("U-CMD-02 octetos de control o de 8 bits se rechazan", () -> {
            igual(null, Comando.analizar("NO\tOP".getBytes(StandardCharsets.US_ASCII)));
            igual(null, Comando.analizar("HELO \u00f1".getBytes(StandardCharsets.ISO_8859_1)));
            igual(null, Comando.analizar(new byte[] {'N', 0, 'P'}));
        });

        // ---- RutaSmtp ----
        prueba("U-RUT-01 rutas validas", () -> {
            igual(new RutaSmtp("a@b.test", ""), RutaSmtp.analizar("FROM:<a@b.test>", "FROM:"));
            igual(new RutaSmtp("a@b.test", ""), RutaSmtp.analizar("from: <a@b.test>", "FROM:"));
            igual(new RutaSmtp("", ""), RutaSmtp.analizar("FROM:<>", "FROM:"));
            igual(new RutaSmtp("x.y+z@lab.invalid", "SIZE=10"),
                    RutaSmtp.analizar("TO:<x.y+z@lab.invalid> SIZE=10", "TO:"));
        });
        prueba("U-RUT-02 rutas invalidas", () -> {
            for (String malo : List.of("FROM:a@b.test", "FRM:<a@b.test>", "FROM:<a@b.test", "FROM:<a@b.test>X",
                    "FROM:<@r.test:a@b.test>", "FROM:<\"a b\"@b.test>", "FROM:<a@[127.0.0.1]>", "FROM:<a@b>",
                    "FROM:<a..b@b.test>", "FROM:<.a@b.test>", "FROM:<a@-b.test>", "FROM:<a@b..test>", "FROM:")) {
                igual(null, RutaSmtp.analizar(malo, "FROM:"));
            }
        });
        prueba("U-RUT-03 limites de longitud (local 64, ruta 256)", () -> {
            verdadero(RutaSmtp.buzonValido("a".repeat(64) + "@b.test"), "64 en la parte local es valido");
            verdadero(!RutaSmtp.buzonValido("a".repeat(65) + "@b.test"), "65 en la parte local es invalido");
            String dominio = "d".repeat(63) + "." + "e".repeat(63) + "." + "f".repeat(63) + ".test"; // 196
            String justa = "a".repeat(254 - 1 - dominio.length()) + "@" + dominio;                   // 254 + <> = 256
            igual(justa, RutaSmtp.analizar("TO:<" + justa + ">", "TO:").direccion());
            igual(null, RutaSmtp.analizar("TO:<a" + justa + ">", "TO:"));
        });

        // ---- PoliticaDestinatarios ----
        prueba("U-POL-01 permitido, buzon desconocido y relay", () -> {
            PoliticaDestinatarios p = new PoliticaDestinatarios(Set.of("buzon@lab.invalid"));
            igual(Decision.PERMITIDO, p.evaluar("buzon@lab.invalid"));
            igual(Decision.PERMITIDO, p.evaluar("BUZON@Lab.Invalid"));
            igual(Decision.BUZON_DESCONOCIDO, p.evaluar("otro@lab.invalid"));
            igual(Decision.BUZON_DESCONOCIDO, p.evaluar("a%b@lab.invalid"));
            igual(Decision.RELAY_DENEGADO, p.evaluar("buzon@sub.lab.invalid"));
            igual(Decision.RELAY_DENEGADO, p.evaluar("alguien@gmail.com"));
        });

        prueba("U-POL-02 identidad canonica: la escritura configurada; equivalentes repetidos se rechazan", () -> {
            PoliticaDestinatarios p = new PoliticaDestinatarios(Set.of("Buzon@Lab.invalid", "otro@lab.invalid"));
            igual("Buzon@Lab.invalid", p.buzonCanonico("BUZON@lab.INVALID"));
            igual("Buzon@Lab.invalid", p.buzonCanonico("Buzon@Lab.invalid"));
            igual("otro@lab.invalid", p.buzonCanonico("Otro@lab.invalid"));
            igual(null, p.buzonCanonico("nadie@lab.invalid"));
            igual(null, p.buzonCanonico("buzon@gmail.com"));
            lanza(IllegalStateException.class,
                    () -> new PoliticaDestinatarios(Set.of("a@lab.invalid", "A@lab.invalid")));
        });

        // ---- Configuracion ----
        prueba("U-CFG-01 valores predeterminados de laboratorio", () -> {
            Configuracion c = Configuracion.desdeArgumentos();
            igual(2525, c.puerto());
            igual("smtp.lab.invalid", c.nombreServidor());
            igual(Set.of("buzon@lab.invalid", "postmaster@lab.invalid"), c.destinatarios());
            igual(8, c.maxConexiones());
            igual(10, c.maxDestinatarios());
            igual(1024 * 1024, c.maxOctetosMensaje());
            igual(30_000, c.timeoutLecturaMs());
            igual(300_000L, c.duracionMaxSesionMs());
            igual(10, c.maxErrores());
        });
        prueba("U-CFG-02 argumentos --clave=valor", () -> {
            Configuracion c = Configuracion.desdeArgumentos("--puerto=2626", "--destinatarios=a@x.test,b@y.example",
                    "--max-errores=3");
            igual(2626, c.puerto());
            igual(Set.of("a@x.test", "b@y.example"), c.destinatarios());
            igual(3, c.maxErrores());
        });
        prueba("U-CFG-03 configuraciones invalidas se rechazan", () -> {
            for (String[] malo : List.of(new String[] {"--puerto=25"}, new String[] {"--puerto=70000"},
                    new String[] {"--puerto=x"}, new String[] {"--clave=1"}, new String[] {"puerto=2525"},
                    new String[] {"--destinatarios=yo@gmail.com"}, new String[] {"--destinatarios=sin-arroba"},
                    new String[] {"--max-octetos-mensaje=20000000"}, new String[] {"--max-conexiones=0"},
                    new String[] {"--nombre-servidor=a b"})) {
                lanza(IllegalArgumentException.class, () -> Configuracion.desdeArgumentos(malo));
            }
        });

        prueba("U-CFG-04 destinatarios que solo difieren en mayusculas se rechazan (H-F1-01)", () -> {
            lanza(IllegalArgumentException.class,
                    () -> Configuracion.desdeArgumentos("--destinatarios=a@lab.invalid,A@LAB.invalid"));
        });
        prueba("U-CFG-05 presupuesto de memoria: conexiones x tamano <= 32 MiB (H-F1-06)", () -> {
            lanza(IllegalArgumentException.class, () -> Configuracion.desdeArgumentos("--max-conexiones=64"));
            lanza(IllegalArgumentException.class,
                    () -> Configuracion.desdeArgumentos("--max-octetos-mensaje=10485760"));
            igual(32, Configuracion.desdeArgumentos("--max-conexiones=32").maxConexiones());
            igual(10 * 1024 * 1024, Configuracion.desdeArgumentos("--max-conexiones=3",
                    "--max-octetos-mensaje=10485760").maxOctetosMensaje());
        });

        // ---- Sobre ----
        prueba("U-SOB-01 el sobre copia la lista de destinatarios", () -> {
            List<String> lista = new ArrayList<>(List.of("a@lab.invalid"));
            Sobre s = new Sobre("c.test", "", lista);
            lista.add("b@lab.invalid");
            igual(List.of("a@lab.invalid"), s.destinatarios());
        });
    }
}
