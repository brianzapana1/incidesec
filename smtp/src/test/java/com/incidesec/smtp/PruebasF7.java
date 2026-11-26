package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasCola.enTemporal;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.analisis.AnalizadorMensaje;
import com.incidesec.smtp.arranque.Configuracion;
import com.incidesec.smtp.autenticacion.Autenticador;
import com.incidesec.smtp.autenticacion.Dkim;
import com.incidesec.smtp.autenticacion.Dmarc;
import com.incidesec.smtp.autenticacion.ResolutorDns;
import com.incidesec.smtp.autenticacion.Spf;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.entrega.EntregaMaildir;
import com.incidesec.smtp.integracion.PoliticasRemotas;
import com.incidesec.smtp.politicas.ClasificadorPoliticas;
import com.incidesec.smtp.politicas.Politica;
import com.incidesec.smtp.red.ContextoTls;
import com.incidesec.smtp.red.ServidorSmtp;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Pruebas de F7: STARTTLS (JSSE), SPF, DKIM y DMARC con DNS de LABORATORIO ({@link ResolutorDns.Zona}); nada consulta
 * DNS reales ni terceros. Las claves y certificados se generan en directorios temporales y se borran al terminar.
 */
final class PruebasF7 {

    private PruebasF7() {
    }

    static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();
    private static final ColaDurable.Limites LIMITES = new ColaDurable.Limites(100, 10L * 1024 * 1024, 0, 64 * 1024);

    static InetAddress ip(String s) throws Exception {
        return InetAddress.getByName(s);
    }

    static Spf.Resultado spf(String zona, String ip, String mailFrom) throws Exception {
        return Spf.evaluar(ResolutorDns.Zona.desde(zona), ip(ip), mailFrom, "cliente.test", "smtp.lab.invalid").resultado();
    }

    // ------------------------------------------------------------------ firma DKIM de prueba (solo en pruebas)

    /** Firma con relaxed/relaxed las cabeceras h= y devuelve el mensaje con DKIM-Signature delante. */
    static String firmar(String mensaje, String d, String s, String h, PrivateKey k, boolean ed25519, String extra) throws Exception {
        int fin = mensaje.indexOf("\r\n\r\n") + 4;
        byte[] cuerpo = mensaje.substring(fin).getBytes(StandardCharsets.ISO_8859_1);
        String bh = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(relajado(cuerpo)));
        String firma = "DKIM-Signature: v=1; a=" + (ed25519 ? "ed25519-sha256" : "rsa-sha256") + "; c=relaxed/relaxed; d=" + d + "; s=" + s
                + "; h=" + h + extra + "; bh=" + bh + "; b=";
        StringBuilder datos = new StringBuilder();
        for (String nombre : h.split(":")) {
            for (String l : mensaje.substring(0, fin - 4).split("\r\n")) {
                if (l.toLowerCase().startsWith(nombre.toLowerCase() + ":")) {
                    datos.append(cabeceraRelajada(l)).append("\r\n");
                }
            }
        }
        datos.append(cabeceraRelajada(firma));
        byte[] entrada = datos.toString().getBytes(StandardCharsets.ISO_8859_1);
        Signature sig = Signature.getInstance(ed25519 ? "Ed25519" : "SHA256withRSA");
        sig.initSign(k);
        sig.update(ed25519 ? MessageDigest.getInstance("SHA-256").digest(entrada) : entrada);
        return firma + Base64.getEncoder().encodeToString(sig.sign()) + "\r\n" + mensaje;
    }

    static String cabeceraRelajada(String l) {
        int dp = l.indexOf(':');
        return l.substring(0, dp).strip().toLowerCase() + ":" + l.substring(dp + 1).replaceAll("[ \\t]+", " ").strip();
    }

    static byte[] relajado(byte[] cuerpo) {
        StringBuilder r = new StringBuilder();
        for (String l : new String(cuerpo, StandardCharsets.ISO_8859_1).split("\r\n")) {
            r.append(l.replaceAll("[ \\t]+", " ").replaceAll(" $", "")).append("\r\n");
        }
        String t = r.toString();
        while (t.endsWith("\r\n\r\n")) {
            t = t.substring(0, t.length() - 2);
        }
        return t.getBytes(StandardCharsets.ISO_8859_1);
    }

    static String claveDns(KeyPair kp, boolean ed25519) {
        byte[] pub = kp.getPublic().getEncoded();
        if (ed25519) {
            pub = java.util.Arrays.copyOfRange(pub, pub.length - 32, pub.length); // RFC 8463: clave cruda de 32 octetos
        }
        return "v=DKIM1; k=" + (ed25519 ? "ed25519" : "rsa") + "; p=" + Base64.getEncoder().encodeToString(pub);
    }

    static final String MENSAJE = "From: Ana <ana@correo.ejemplo.test>\r\nTo: buzon@lab.invalid\r\nSubject: prueba dkim\r\n"
            + "Date: Wed, 25 Nov 2026 10:00:00 -0400\r\nMessage-ID: <1@ejemplo.test>\r\n\r\nhola  mundo \r\n\r\n";

    static List<Dkim.Firma> dkim(String mensaje, String zona) {
        return Dkim.verificar(mensaje.getBytes(StandardCharsets.ISO_8859_1), ResolutorDns.Zona.desde(zona), Instant.parse("2026-11-25T12:00:00Z"));
    }

    // ------------------------------------------------------------------ TLS de laboratorio

    /** Almacén PKCS12 de laboratorio generado con keytool del JDK en {@code dir} (nunca en el repositorio). */
    static Path almacen(Path dir, char[] clave) throws Exception {
        Path p = dir.resolve("smtp-lab.p12");
        Path keytool = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool");
        // H-DOC-F5F7-07: la contraseña viaja por el entorno del proceso hijo (-storepass:env), no en su línea de órdenes.
        ProcessBuilder pb = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "smtp", "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", "CN=smtp.lab.invalid", "-ext", "SAN=dns:smtp.lab.invalid", "-validity", "2", "-keystore", p.toString(),
                "-storetype", "PKCS12", "-storepass:env", "ISC_PRUEBA_CLAVE", "-keypass:env", "ISC_PRUEBA_CLAVE").redirectErrorStream(true);
        pb.environment().put("ISC_PRUEBA_CLAVE", new String(clave));
        Process pr = pb.start();
        pr.getInputStream().readAllBytes();
        verdadero(pr.waitFor(60, TimeUnit.SECONDS) && pr.exitValue() == 0, "keytool genero el almacen de laboratorio");
        return p;
    }

    /** Cliente que confía SOLO en el certificado del almacén de laboratorio. */
    static SSLSocketFactory clienteConfiado(Path almacen, char[] clave) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (FileInputStream in = new FileInputStream(almacen.toFile())) {
            ks.load(in, clave);
        }
        KeyStore confianza = KeyStore.getInstance("PKCS12");
        confianza.load(null, null);
        confianza.setCertificateEntry("lab", ks.getCertificate("smtp"));
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(confianza);
        SSLContext c = SSLContext.getInstance("TLS");
        c.init(null, tmf.getTrustManagers(), null);
        return c.getSocketFactory();
    }

    /** Lee una respuesta SMTP completa (multilínea incluida). */
    static String respuesta(BufferedReader r) throws IOException {
        StringBuilder s = new StringBuilder();
        String l;
        do {
            l = r.readLine();
            if (l == null) {
                return s.isEmpty() ? null : s.toString();
            }
            s.append(l).append('\n');
        } while (l.length() > 3 && l.charAt(3) == '-');
        return s.toString().strip();
    }

    static void escribir(OutputStream o, String linea) throws IOException {
        o.write((linea + "\r\n").getBytes(StandardCharsets.US_ASCII));
        o.flush();
    }

    static Configuracion config() {
        return new Configuracion(0, "smtp.lab.invalid", Set.of("buzon@lab.invalid"), 4, 3, 64 * 1024, 3000, 60_000, 10);
    }

    static void registrar() {
        // ------------------------------------------------------------------ SPF
        prueba("F7-SPF-01 resultados basicos: pass, fail, softfail, neutral, none, permerror por dos registros, temperror", () -> {
            String z = """
                    ejemplo.test TXT "v=spf1 ip4:192.0.2.0/24 -all"
                    suave.test TXT "v=spf1 ~all"
                    neutro.test TXT "v=spf1 ?all"
                    doble.test TXT "v=spf1 -all"
                    doble.test TXT "v=spf1 +all"
                    caido.test TEMPFAIL
                    otro.test TXT "texto que no es spf"
                    """;
            igual(Spf.Resultado.PASS, spf(z, "192.0.2.10", "a@ejemplo.test"));
            igual(Spf.Resultado.FAIL, spf(z, "198.51.100.1", "a@ejemplo.test"));
            igual(Spf.Resultado.SOFTFAIL, spf(z, "198.51.100.1", "a@suave.test"));
            igual(Spf.Resultado.NEUTRAL, spf(z, "198.51.100.1", "a@neutro.test"));
            igual(Spf.Resultado.NONE, spf(z, "198.51.100.1", "a@otro.test"));
            igual(Spf.Resultado.PERMERROR, spf(z, "198.51.100.1", "a@doble.test"));
            igual(Spf.Resultado.TEMPERROR, spf(z, "198.51.100.1", "a@caido.test"));
            igual(Spf.Resultado.NONE, spf(z, "198.51.100.1", "a@sinpunto")); // dominio no valido (§4.3)
        });
        prueba("F7-SPF-02 include, redirect, a/cidr, mx, exists con macro, ip6 y direccion IPv4 en IPv6", () -> {
            String z = """
                    raiz.test TXT "v=spf1 include:socio.test a:web.test/24 mx -all"
                    socio.test TXT "v=spf1 ip4:203.0.113.5 -all"
                    web.test A 198.51.100.7
                    raiz.test MX 10 mx.raiz.test
                    mx.raiz.test A 192.0.2.77
                    red.test TXT "v=spf1 redirect=raiz.test"
                    macro.test TXT "v=spf1 exists:%{ir}.%{v}.permitidos.test -all"
                    10.0.0.192.in-addr.permitidos.test A 127.0.0.2
                    seis.test TXT "v=spf1 ip6:2001:db8::/32 -all"
                    """;
            igual(Spf.Resultado.PASS, spf(z, "203.0.113.5", "a@raiz.test"));   // include
            igual(Spf.Resultado.PASS, spf(z, "198.51.100.200", "a@raiz.test")); // a con /24
            igual(Spf.Resultado.PASS, spf(z, "192.0.2.77", "a@raiz.test"));     // mx
            igual(Spf.Resultado.FAIL, spf(z, "192.0.2.78", "a@raiz.test"));
            igual(Spf.Resultado.PASS, spf(z, "203.0.113.5", "a@red.test"));    // redirect
            igual(Spf.Resultado.PASS, spf(z, "192.0.0.10", "a@macro.test"));   // %{ir}.%{v}
            igual(Spf.Resultado.FAIL, spf(z, "192.0.0.11", "a@macro.test"));
            igual(Spf.Resultado.PASS, spf(z, "2001:db8::1", "a@seis.test"));
            igual(Spf.Resultado.FAIL, spf(z, "192.0.2.1", "a@seis.test"));     // ip6 nunca casa con IPv4
            igual(Spf.Resultado.PASS, spf(z, "::ffff:203.0.113.5", "a@raiz.test")); // §5: IPv4 mapeada
        });
        prueba("F7-SPF-03 limites: mas de 10 consultas, mas de 2 busquedas vacias, include sin registro, mecanismo raro", () -> {
            StringBuilder z = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                z.append("n").append(i).append(".test TXT \"v=spf1 include:n").append(i + 1).append(".test -all\"\n");
            }
            z.append("vacias.test TXT \"v=spf1 a:x1.test a:x2.test a:x3.test -all\"\n");
            z.append("inc.test TXT \"v=spf1 include:nada.test -all\"\n");
            z.append("raro.test TXT \"v=spf1 foo:bar -all\"\n");
            igual(Spf.Resultado.PERMERROR, spf(z.toString(), "192.0.2.1", "a@n0.test"));
            igual(Spf.Resultado.PERMERROR, spf(z.toString(), "192.0.2.1", "a@vacias.test"));
            igual(Spf.Resultado.PERMERROR, spf(z.toString(), "192.0.2.1", "a@inc.test"));
            igual(Spf.Resultado.PERMERROR, spf(z.toString(), "192.0.2.1", "a@raro.test"));
        });
        prueba("F7-SPF-04 MAIL FROM vacio usa postmaster@HELO; HELO evaluado aparte; loopback de laboratorio", () -> {
            String z = """
                    cliente.test TXT "v=spf1 ip4:127.0.0.1 -all"
                    """;
            ResolutorDns.Zona dns = ResolutorDns.Zona.desde(z);
            Spf.Evaluacion e = Spf.evaluar(dns, LOOPBACK, "", "cliente.test", "smtp.lab.invalid");
            igual(Spf.Resultado.PASS, e.resultado());
            igual("cliente.test", e.dominio());
            igual(Spf.Resultado.PASS, Spf.evaluarHelo(dns, LOOPBACK, "cliente.test", "x").resultado());
            igual(Spf.Resultado.NONE, Spf.evaluarHelo(dns, LOOPBACK, "[127.0.0.1]", "x").resultado());
        });
        // ------------------------------------------------------------------ DKIM
        prueba("F7-DKIM-01 vector RFC 6376 3.4.5: canonicalizacion relaxed y simple de cabeceras y cuerpo", () -> {
            byte[] cuerpo = " C \r\nD \t E\r\n\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1);
            igual(" C\r\nD E\r\n", new String((byte[]) metodo("cuerpoRelajado").invoke(null, (Object) cuerpo), StandardCharsets.ISO_8859_1));
            igual(" C \r\nD \t E\r\n", new String((byte[]) metodo("cuerpoSimple").invoke(null, (Object) cuerpo), StandardCharsets.ISO_8859_1));
            igual("\r\n", new String((byte[]) metodo("cuerpoSimple").invoke(null, (Object) new byte[0]), StandardCharsets.ISO_8859_1));
            igual("", new String((byte[]) metodo("cuerpoRelajado").invoke(null, (Object) "\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1)),
                    StandardCharsets.ISO_8859_1));
            igual("a:X", cabeceraRelajada("A: X"));
        });
        prueba("F7-DKIM-02 RSA-SHA256 y Ed25519-SHA256 validas; cuerpo y cabecera alterados; d= distinto del autor", () -> {
            KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
            rsa.initialize(2048);
            KeyPair kr = rsa.generateKeyPair();
            KeyPair ke = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            String z = "sel._domainkey.ejemplo.test TXT \"" + claveDns(kr, false) + "\"\ned._domainkey.ejemplo.test TXT \"" + claveDns(ke, true) + "\"\n";
            String f = firmar(MENSAJE, "ejemplo.test", "sel", "from:to:subject:date", kr.getPrivate(), false, "");
            igual(Dkim.Resultado.PASS, dkim(f, z).get(0).resultado());
            igual("ejemplo.test", dkim(f, z).get(0).dominio());
            String fe = firmar(MENSAJE, "ejemplo.test", "ed", "from:subject", ke.getPrivate(), true, "");
            igual(Dkim.Resultado.PASS, dkim(fe, z).get(0).resultado());
            igual("CUERPO_ALTERADO", dkim(f.replace("hola  mundo", "hola mundx"), z).get(0).motivo());
            igual("FIRMA_NO_VALIDA", dkim(f.replace("Subject: prueba dkim", "Subject: otra cosa"), z).get(0).motivo());
            igual(Dkim.Resultado.PASS, dkim(f.replace("hola  mundo \r\n", "hola mundo\r\n"), z).get(0).resultado()); // relaxed
            igual(Dkim.Resultado.NONE, Dkim.resumen(dkim(MENSAJE, z)));
        });
        prueba("F7-DKIM-03 rechazos: clave revocada, rsa-sha1, clave corta, l=, sin From en h=, caducada, DNS temporal", () -> {
            KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
            rsa.initialize(2048);
            KeyPair kr = rsa.generateKeyPair();
            rsa.initialize(512);
            KeyPair corta = rsa.generateKeyPair();
            String z = "rev._domainkey.ejemplo.test TXT \"v=DKIM1; k=rsa; p=\"\nsel._domainkey.ejemplo.test TXT \"" + claveDns(kr, false)
                    + "\"\ncor._domainkey.ejemplo.test TXT \"" + claveDns(corta, false) + "\"\ntmp._domainkey.ejemplo.test TEMPFAIL\n";
            igual("CLAVE_REVOCADA", dkim(firmar(MENSAJE, "ejemplo.test", "rev", "from", kr.getPrivate(), false, ""), z).get(0).motivo());
            igual("ALGORITMO_NO_ACEPTADO", dkim(firmar(MENSAJE, "ejemplo.test", "sel", "from", kr.getPrivate(), false, "")
                    .replace("a=rsa-sha256", "a=rsa-sha1"), z).get(0).motivo());
            igual("CLAVE_CORTA", dkim(firmar(MENSAJE, "ejemplo.test", "cor", "from", corta.getPrivate(), false, ""), z).get(0).motivo());
            igual("L_NO_ADMITIDO", dkim(firmar(MENSAJE, "ejemplo.test", "sel", "from", kr.getPrivate(), false, "; l=5"), z).get(0).motivo());
            igual("FROM_NO_FIRMADO", dkim(firmar(MENSAJE, "ejemplo.test", "sel", "subject", kr.getPrivate(), false, ""), z).get(0).motivo());
            igual("CADUCADA", dkim(firmar(MENSAJE, "ejemplo.test", "sel", "from", kr.getPrivate(), false, "; x=1000"), z).get(0).motivo());
            igual(Dkim.Resultado.TEMPERROR, dkim(firmar(MENSAJE, "ejemplo.test", "tmp", "from", kr.getPrivate(), false, ""), z).get(0).resultado());
        });
        // ------------------------------------------------------------------ DMARC
        prueba("F7-DMARC-01 alineacion relajada por arbol DNS (sin PSL), estricta, SPF no alineado, sin registro", () -> {
            String z = """
                    _dmarc.ejemplo.test TXT "v=DMARC1; p=reject"
                    _dmarc.estricto.test TXT "v=DMARC1; p=quarantine; adkim=s; aspf=s"
                    """;
            ResolutorDns.Zona dns = ResolutorDns.Zona.desde(z);
            Spf.Evaluacion spfOtro = new Spf.Evaluacion(Spf.Resultado.PASS, "otro.test", "");
            Dmarc.Evaluacion e = Dmarc.evaluar(dns, List.of("Ana <ana@correo.ejemplo.test>"), spfOtro, List.of("ejemplo.test"));
            igual(Dmarc.Resultado.PASS, e.resultado());
            igual("ejemplo.test", e.organizacional());
            igual("DKIM_ALINEADO", e.motivo());
            Dmarc.Evaluacion f = Dmarc.evaluar(dns, List.of("a@correo.ejemplo.test"), spfOtro, List.of("otro.test"));
            igual(Dmarc.Resultado.FAIL, f.resultado()); // SPF pass de otro dominio NO es DMARC pass
            igual("reject", f.disposicion());
            igual(Dmarc.Resultado.FAIL, Dmarc.evaluar(dns, List.of("a@sub.estricto.test"), null, List.of("estricto.test")).resultado());
            igual(Dmarc.Resultado.PASS, Dmarc.evaluar(dns, List.of("a@estricto.test"),
                    new Spf.Evaluacion(Spf.Resultado.PASS, "estricto.test", ""), List.of()).resultado());
            igual(Dmarc.Resultado.NONE, Dmarc.evaluar(dns, List.of("a@nadie.test"), null, List.of()).resultado());
        });
        prueba("F7-DMARC-02 From repetido o con dos dominios, DNS temporal, t=y, registro mal formado, psd=y y np", () -> {
            String z = """
                    _dmarc.prueba.test TXT "v=DMARC1; p=reject; t=y"
                    _dmarc.caido.test TEMPFAIL
                    _dmarc.malo.test TXT "p=reject; v=DMARC1"
                    _dmarc.raro.test TXT "v=DMARC1; p=bogus"
                    _dmarc.psd TXT "v=DMARC1; p=quarantine; np=reject; psd=y"
                    existe.org.psd A 192.0.2.1
                    """;
            ResolutorDns.Zona dns = ResolutorDns.Zona.desde(z);
            igual(Dmarc.Resultado.PERMERROR, Dmarc.evaluar(dns, List.of("a@x.test", "b@x.test"), null, List.of()).resultado());
            igual(Dmarc.Resultado.PERMERROR, Dmarc.evaluar(dns, List.of("a@x.test, b@y.test"), null, List.of()).resultado());
            igual(Dmarc.Resultado.TEMPERROR, Dmarc.evaluar(dns, List.of("a@caido.test"), null, List.of()).resultado());
            igual("quarantine", Dmarc.evaluar(dns, List.of("a@prueba.test"), null, List.of()).disposicion()); // reject→quarantine
            igual(Dmarc.Resultado.NONE, Dmarc.evaluar(dns, List.of("a@malo.test"), null, List.of()).resultado()); // v= no es la primera
            igual(Dmarc.Resultado.NONE, Dmarc.evaluar(dns, List.of("a@raro.test"), null, List.of()).resultado()); // p invalido sin rua
            Dmarc.Evaluacion inexistente = Dmarc.evaluar(dns, List.of("a@noexiste.org.psd"), null, List.of());
            igual("org.psd", inexistente.organizacional()); // psd=y: el organizacional es un nivel por debajo
            igual("reject", inexistente.politica());       // np= para un dominio que no existe
            igual("quarantine", Dmarc.evaluar(dns, List.of("a@existe.org.psd"), null, List.of()).politica());
        });
        // ------------------------------------------------------------------ integración con la política y la entrega
        prueba("F7-POL-01 condiciones spf/dkim/dmarc: solo con autenticacion; DMARC FAIL rechaza; atributos y Authentication-Results", () -> enTemporal(dir -> {
            String pol = "formato=incidesec-smtp-politica/1\nversion=1\nreglas=1\nregla.1.codigo=dmarc-falla\nregla.1.prioridad=1\n"
                    + "regla.1.accion=RECHAZAR\nregla.1.dmarc=FAIL\n";
            lanza(IllegalArgumentException.class, () -> PruebasPoliticas.politica(pol)); // sin autenticación: no evaluable
            java.util.Properties p = new java.util.Properties();
            p.load(new java.io.StringReader(pol));
            Politica politica = Politica.desde(p, true);
            String z = """
                    _dmarc.ejemplo.test TXT "v=DMARC1; p=reject"
                    _dmarc.bueno.test TXT "v=DMARC1; p=reject"
                    bueno.test TXT "v=spf1 ip4:127.0.0.1 -all"
                    """;
            Autenticador aut = new Autenticador(ResolutorDns.Zona.desde(z), "smtp.lab.invalid", Instant::now);
            try (ColaDurable c = ColaDurable.abrir(dir.resolve("cola"), LIMITES, SistemaArchivos.REAL,
                    new ClasificadorPoliticas(() -> politica, "LOCAL", AnalizadorMensaje::analizar, aut))) {
                String falla = "From: a@ejemplo.test\r\nSubject: x\r\n\r\nhola\r\n";
                igual(ClasificadorPoliticas.RECHAZO, PruebasPoliticas.enviar(c, "a@ejemplo.test", falla));
                String bueno = "From: a@bueno.test\r\nSubject: y\r\nAuthentication-Results: smtp.lab.invalid; dmarc=pass (falsificado)\r\n\r\nhola\r\n";
                String id = PruebasCola.idDe(PruebasPoliticas.enviar(c, "a@bueno.test", bueno));
                Metadatos md = c.leer(id).orElseThrow();
                igual("PASS", md.atributos().get("autenticacion.spf"));
                igual("PASS", md.atributos().get("autenticacion.dmarc"));
                igual("NONE", md.atributos().get("autenticacion.dkim"));
                new EntregaMaildir(c, dir.resolve("buzones"), "smtp.lab.invalid", Set.of("buzon@lab.invalid"),
                        x -> Autenticador.cabecera(x, "smtp.lab.invalid"), Instant::now).ejecutar();
                String copia = Files.readString(dir.resolve("buzones/buzon@lab.invalid/new/" + id + ".1.incidesec"), StandardCharsets.ISO_8859_1);
                verdadero(copia.contains("Authentication-Results: smtp.lab.invalid; spf=pass smtp.mailfrom=bueno.test; dkim=none; dmarc=pass header.from=bueno.test\r\n"), copia);
                verdadero(copia.contains("X-IncideSec-AR-Externo: smtp.lab.invalid; dmarc=pass (falsificado)"), "el AR del remitente se neutraliza");
                verdadero(Files.readString(c.contenido(id), StandardCharsets.ISO_8859_1).contains("Authentication-Results: smtp.lab.invalid"),
                        "el original no se toca");
            }
            PoliticasRemotas r = new PoliticasRemotas(Files.createDirectories(dir.resolve("remotas")), SistemaArchivos.REAL, true);
            String cfg = PruebasF5.config("RECHAZAR", true, "{\"dmarc\":[\"FAIL\"]}");
            igual("CONFIRMADO", r.tratar(PruebasF5.despliegue(PruebasF5.DES_ID, "PUBLICAR", cfg)).estado());
        }));
        prueba("F7-POL-02 sin resultado de autenticacion, una condicion spf/dkim/dmarc nunca se cumple (no equivale a PASS)", () -> {
            java.util.Properties p = new java.util.Properties();
            p.load(new java.io.StringReader("formato=incidesec-smtp-politica/1\nversion=1\nreglas=1\nregla.1.codigo=ok\nregla.1.prioridad=1\n"
                    + "regla.1.accion=RETENER\nregla.1.dkim=PASS\n"));
            Politica pol = Politica.desde(p, true);
            var a = AnalizadorMensaje.analizar("From: a@x.test\r\n\r\nx\r\n".getBytes(StandardCharsets.US_ASCII), "a@x.test");
            var s = new com.incidesec.smtp.recepcion.Sobre("h.test", "a@x.test", List.of("buzon@lab.invalid"));
            igual("PREDETERMINADA", pol.evaluar(a, s).regla());
            igual("ok", pol.evaluar(a, s, Map.of("dkim", "PASS")).regla());
            igual("PREDETERMINADA", pol.evaluar(a, s, Map.of("dkim", "TEMPERROR")).regla());
        });
        // ------------------------------------------------------------------ STARTTLS
        prueba("F7-TLS-01 STARTTLS: anunciado, handshake con certificado de laboratorio, EHLO de nuevo, sin STARTTLS tras TLS", () -> enTemporal(dir -> {
            char[] clave = HexFormat.of().formatHex(new SecureRandom().generateSeed(12)).toCharArray();
            Path p12 = almacen(dir, clave);
            SSLSocketFactory servidorTls = ContextoTls.cargar(p12, clave);
            try (ColaDurable c = ColaDurable.abrir(dir.resolve("cola"), LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(Politica.PREDETERMINADA));
                 ServidorSmtp s = new ServidorSmtp(config(), c, servidorTls, true)) {
                s.iniciar();
                try (Socket t = new Socket(LOOPBACK, s.puerto())) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(t.getInputStream(), StandardCharsets.US_ASCII));
                    OutputStream o = t.getOutputStream();
                    respuesta(r);
                    escribir(o, "EHLO cliente.test");
                    verdadero(respuesta(r).contains("250-STARTTLS"), "STARTTLS anunciado");
                    escribir(o, "MAIL FROM:<a@origen.test>");
                    igual("530 5.7.0 Must issue a STARTTLS command first", respuesta(r)); // TLS obligatorio
                    escribir(o, "STARTTLS");
                    igual("220 2.0.0 Ready to start TLS", respuesta(r));
                    SSLSocket ssl = (SSLSocket) clienteConfiado(p12, clave).createSocket(t, "smtp.lab.invalid", s.puerto(), true);
                    ssl.startHandshake();
                    verdadero(Set.of("TLSv1.3", "TLSv1.2").contains(ssl.getSession().getProtocol()), "version TLS segura");
                    BufferedReader rs = new BufferedReader(new InputStreamReader(ssl.getInputStream(), StandardCharsets.US_ASCII));
                    OutputStream os = ssl.getOutputStream();
                    escribir(os, "MAIL FROM:<a@origen.test>");
                    igual("503 5.5.1 Bad sequence of commands", respuesta(rs)); // §4.2: hay que repetir EHLO
                    escribir(os, "EHLO cliente.test");
                    verdadero(!respuesta(rs).contains("STARTTLS"), "no se anuncia STARTTLS dentro de TLS");
                    escribir(os, "MAIL FROM:<a@origen.test>");
                    igual("250 2.1.0 OK", respuesta(rs));
                    escribir(os, "RCPT TO:<buzon@lab.invalid>");
                    igual("250 2.1.5 OK", respuesta(rs));
                    escribir(os, "DATA");
                    respuesta(rs);
                    escribir(os, "Subject: tls\r\n\r\nhola\r\n.");
                    String id = PruebasCola.idDe(respuesta(rs));
                    verdadero(c.leer(id).orElseThrow().atributos().get("autenticacion.tls").startsWith("TLSv1."), "TLS registrado en el estado");
                    escribir(os, "STARTTLS");
                    igual("503 5.5.1 TLS already active", respuesta(rs));
                }
            }
        }));
        prueba("F7-TLS-02 certificado no confiable: el cliente aborta y el servidor no vuelve a texto plano; datos tras STARTTLS", () -> enTemporal(dir -> {
            char[] clave = HexFormat.of().formatHex(new SecureRandom().generateSeed(12)).toCharArray();
            SSLSocketFactory servidorTls = ContextoTls.cargar(almacen(dir, clave), clave);
            try (ServidorSmtp s = new ServidorSmtp(config(), com.incidesec.smtp.recepcion.Aceptacion.SIN_PERSISTENCIA_F1, servidorTls, false)) {
                s.iniciar();
                try (Socket t = new Socket(LOOPBACK, s.puerto())) {
                    t.setSoTimeout(5000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(t.getInputStream(), StandardCharsets.US_ASCII));
                    respuesta(r);
                    escribir(t.getOutputStream(), "EHLO cliente.test");
                    respuesta(r);
                    escribir(t.getOutputStream(), "STARTTLS");
                    igual("220 2.0.0 Ready to start TLS", respuesta(r));
                    SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(t, "smtp.lab.invalid", s.puerto(), true);
                    lanza(javax.net.ssl.SSLException.class, ssl::startHandshake); // la CA de laboratorio no es de confianza
                }
                try (Socket t = new Socket(LOOPBACK, s.puerto())) {
                    t.setSoTimeout(5000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(t.getInputStream(), StandardCharsets.US_ASCII));
                    respuesta(r);
                    escribir(t.getOutputStream(), "EHLO cliente.test");
                    respuesta(r);
                    // Inyección: comando en claro detrás de STARTTLS en el mismo paquete.
                    t.getOutputStream().write("STARTTLS\r\nMAIL FROM:<inyectado@x.test>\r\n".getBytes(StandardCharsets.US_ASCII));
                    t.getOutputStream().flush();
                    igual("554 5.5.1 Error: data after STARTTLS", respuesta(r));
                    igual(null, respuesta(r)); // conexión cerrada
                }
                try (Socket t = new Socket(LOOPBACK, s.puerto())) {
                    t.setSoTimeout(5000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(t.getInputStream(), StandardCharsets.US_ASCII));
                    respuesta(r);
                    escribir(t.getOutputStream(), "EHLO cliente.test");
                    respuesta(r);
                    escribir(t.getOutputStream(), "STARTTLS");
                    respuesta(r);
                    escribir(t.getOutputStream(), "EHLO esto no es TLS"); // handshake inválido
                    String x = respuesta(r); // a lo sumo una alerta TLS (binaria): nunca una respuesta SMTP en claro
                    verdadero(x == null || !x.matches("(?s)[0-9]{3}.*"), "sin vuelta a texto plano: " + x);
                }
            }
        }));
        prueba("F7-TLS-03 almacen: clave erronea, archivo ausente; sin TLS configurado STARTTLS sigue siendo 502", () -> enTemporal(dir -> {
            char[] clave = "clave-de-laboratorio".toCharArray();
            Path p12 = almacen(dir, clave);
            lanza(IOException.class, () -> ContextoTls.cargar(p12, "otra".toCharArray()));
            lanza(IOException.class, () -> ContextoTls.cargar(dir.resolve("no.p12"), clave));
            try (ServidorSmtp s = new ServidorSmtp(config(), com.incidesec.smtp.recepcion.Aceptacion.SIN_PERSISTENCIA_F1)) {
                s.iniciar();
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    c.respuesta();
                    verdadero(!c.enviar("EHLO cliente.test").contains("STARTTLS"), "sin TLS no se anuncia");
                    igual("502 5.5.1 Command not implemented", c.enviar("STARTTLS"));
                }
            }
        }));
    }

    /** Regresiones de los hallazgos de la documentación de F5–F7 (H-DOC-F5F7-xx), 2026-11-25. */
    static void registrarRevisionDocumental() {
        prueba("REV2-01 H-01 DKIM con d=/s= manipulados: Authentication-Results no muestra pass falso y no rompe", () -> {
            String m = "DKIM-Signature: v=1; a=rsa-sha1; d=x,y; s=x pass; h=from; bh=AA==; b=AA==\r\n" + MENSAJE;
            Map<String, String> a = new Autenticador(ResolutorDns.Zona.desde(""), "smtp.lab.invalid", Instant::now)
                    .evaluar(m.getBytes(StandardCharsets.ISO_8859_1), "127.0.0.1", "a@x.test", "cliente.test");
            igual("PERMERROR", a.get("autenticacion.dkim"));
            Metadatos md = PruebasCola.ejemplo("ABCDEFGHIJ0123456789").con(EstadoMensaje.PENDIENTE_ENTREGA, a);
            String ar = Autenticador.cabecera(md, "smtp.lab.invalid").get(0);
            verdadero(ar.contains("dkim=permerror") && !ar.contains("dkim=pass"), ar);
        });
        prueba("REV2-02 H-02 Authentication-Results falsificado plegado o con comentario tambien se neutraliza", () -> {
            java.lang.reflect.Method n = EntregaMaildir.class.getDeclaredMethod("neutralizar", byte[].class, String.class);
            n.setAccessible(true);
            for (String ar : List.of("Authentication-Results: smtp.lab.invalid\r\n\tdkim=pass", "Authentication-Results: smtp.lab.invalid (x); dmarc=pass",
                    "authentication-results: SMTP.LAB.INVALID; spf=pass")) {
                byte[] r = (byte[]) n.invoke(null, (ar + "\r\nFrom: a@x.test\r\n\r\ncuerpo\r\n").getBytes(StandardCharsets.ISO_8859_1), "smtp.lab.invalid");
                verdadero(new String(r, StandardCharsets.ISO_8859_1).startsWith("X-IncideSec-AR-Externo:"), ar);
            }
            byte[] ajeno = "Authentication-Results: otro.test; spf=pass\r\n\r\nx\r\n".getBytes(StandardCharsets.ISO_8859_1);
            igual(new String(ajeno, StandardCharsets.ISO_8859_1), new String((byte[]) n.invoke(null, ajeno, "smtp.lab.invalid"), StandardCharsets.ISO_8859_1));
        });
        prueba("REV2-03 H-05 filename y name distintos: se revisan ambos y se marca MIME malformado", () -> {
            String parte = "Content-Type: application/octet-stream; name=\"factura.exe\"\r\nContent-Disposition: attachment; filename=\"factura.pdf\"\r\n\r\nx";
            var i = AnalizadorMensaje.analizar(PruebasPoliticas.correo(PruebasPoliticas.multipart("b1", parte)), "a@x.test").indicadores();
            verdadero(i.contains(com.incidesec.smtp.analisis.Indicador.ISC_ADJUNTO_EJECUTABLE)
                    && i.contains(com.incidesec.smtp.analisis.Indicador.ISC_MIME_MALFORMADO), "indicadores: " + i);
        });
        prueba("REV2-04 H-03 cuerpo HTTP que gotea: el tiempo maximo total corta la peticion", () -> {
            com.sun.net.httpserver.HttpServer h = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(LOOPBACK, 0), 0);
            h.createContext("/", ex -> {
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, 100);
                ex.getResponseBody().write('{');
                ex.getResponseBody().flush();
                try {
                    Thread.sleep(8000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                ex.close();
            });
            h.start();
            try {
                var c = new com.incidesec.smtp.integracion.ClienteIncideSec(java.net.URI.create("http://127.0.0.1:" + h.getAddress().getPort() + "/api"),
                        Map.of(com.incidesec.smtp.integracion.ClienteIncideSec.Ambito.ORDENES, PruebasF5.CLAVE), Map.of(), java.time.Duration.ofMillis(700));
                long t0 = System.nanoTime();
                lanza(IOException.class, () -> c.get("/ordenes", com.incidesec.smtp.integracion.ClienteIncideSec.Ambito.ORDENES));
                verdadero((System.nanoTime() - t0) / 1_000_000 < 5000, "cortado antes de que termine el goteo");
            } finally {
                h.stop(0);
            }
        });
        prueba("REV2-05 H-04 JSON: escape \\u con signo se rechaza", () ->
                lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.integracion.Json.leer("\"\\u+041\"")));
        prueba("REV3-01 H-10 presupuesto DNS total: agotado por consultas o por tiempo es temporal (TEMPERROR)", () -> {
            ResolutorDns z = ResolutorDns.Zona.desde("a.test TXT \"x\"\n");
            ResolutorDns p = ResolutorDns.conPresupuesto(z, 60_000, 2);
            igual(List.of("x"), p.txt("a.test"));
            p.existe("a.test");
            lanza(ResolutorDns.Temporal.class, () -> p.txt("a.test"));
            ResolutorDns vencido = ResolutorDns.conPresupuesto(z, -1, 100);
            lanza(ResolutorDns.Temporal.class, () -> vencido.mx("a.test"));
        });
    }

    static java.lang.reflect.Method metodo(String nombre) throws Exception {
        java.lang.reflect.Method m = Dkim.class.getDeclaredMethod(nombre, byte[].class);
        m.setAccessible(true);
        return m;
    }
}
