package com.incidesec.smtp.entrega;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Visor de laboratorio de un buzón Maildir (F6): demuestra la LECTURA en el destino sin IMAP ni webmail.
 * Uso: {@code java -cp incidesec-smtp-<v>.jar com.incidesec.smtp.entrega.VisorBuzon <raiz-buzones> <direccion>}.
 * Por cada mensaje imprime el archivo, su SHA-256, el identificador de cola y la huella del original
 * ({@code X-IncideSec-Cola}) y el asunto sin caracteres de control. Solo lee; no mueve archivos a {@code cur/},
 * no abre enlaces ni adjuntos. Salida 0 si el buzón existe, 2 si no.
 */
public final class VisorBuzon {

    private static final Pattern COLA = Pattern.compile("(?m)^X-IncideSec-Cola: ([0-9A-Z]{20}); sha256-original=([0-9a-f]{64})$"); // $ multilinea ya corta antes de CR LF
    private static final Pattern ASUNTO = Pattern.compile("(?im)^Subject:([^\\r\\n]{0,200})");

    private VisorBuzon() {
    }

    public static void main(String[] args) throws IOException {
        System.exit(listar(args, System.out));
    }

    static int listar(String[] args, PrintStream out) throws IOException {
        if (args.length != 2 || !EntregaMaildir.BUZON.matcher(args[1]).matches()) {
            out.println("uso: VisorBuzon <raiz-buzones> <direccion>");
            return 2;
        }
        Path buzon = Path.of(args[0]).resolve(args[1]);
        if (!Files.isDirectory(buzon.resolve("new"), LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(buzon)) {
            out.println("buzon inexistente");
            return 2;
        }
        int n = 0;
        for (String sub : List.of("new", "cur")) {
            for (Path f : archivos(buzon.resolve(sub))) {
                byte[] b = Files.readAllBytes(f);
                String cab = new String(b, 0, Math.min(b.length, 16 * 1024), StandardCharsets.ISO_8859_1);
                Matcher c = COLA.matcher(cab);
                Matcher s = ASUNTO.matcher(cab);
                out.println(sub + "/" + f.getFileName() + " sha256=" + EntregaMaildir.sha256(b)
                        + (c.find() ? " cola=" + c.group(1) + " sha256-original=" + c.group(2) : " (sin traza IncideSec)")
                        + " asunto=" + (s.find() ? s.group(1).strip().replaceAll("\\p{Cntrl}", "?") : ""));
                n++;
            }
        }
        out.println(n + " mensaje(s)");
        return 0;
    }

    private static List<Path> archivos(Path d) throws IOException {
        List<Path> r = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            for (Path p : ds) {
                if (Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
                    r.add(p);
                }
            }
        }
        r.sort(null);
        return r;
    }
}
