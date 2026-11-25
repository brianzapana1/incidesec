package com.incidesec.smtp.red;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.logging.Logger;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;

/**
 * Contexto TLS del servidor para STARTTLS (F7) con JSSE del JDK: un almacén PKCS12 (creado con {@code keytool}) que
 * contiene UNA clave privada y su certificado. La contraseña llega por la variable de entorno
 * {@code INCIDESEC_SMTP_TLS_CLAVE}, nunca por argumento ni archivo versionado. Se rechaza un certificado caducado o
 * aún no válido y se avisa si caduca en menos de 30 días. Sin criptografía propia: protocolos y suites los elige JSSE
 * (la sesión limita a TLS 1.2 y 1.3, RFC 8996).
 */
public final class ContextoTls {

    private static final Logger LOG = Logger.getLogger(ContextoTls.class.getName());

    private ContextoTls() {
    }

    public static SSLSocketFactory cargar(Path almacen, char[] clave) throws IOException, GeneralSecurityException {
        if (Files.isSymbolicLink(almacen) || !Files.isRegularFile(almacen, LinkOption.NOFOLLOW_LINKS) || Files.size(almacen) > 1024 * 1024) {
            throw new IOException("almacen TLS ausente, enlazado o demasiado grande");
        }
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(almacen, LinkOption.NOFOLLOW_LINKS)) {
            ks.load(in, clave);
        }
        int claves = 0;
        for (String alias : Collections.list(ks.aliases())) {
            if (!ks.isKeyEntry(alias)) {
                continue;
            }
            claves++;
            if (ks.getCertificate(alias) instanceof X509Certificate c) {
                try {
                    c.checkValidity();
                } catch (CertificateExpiredException | CertificateNotYetValidException e) {
                    throw new GeneralSecurityException("certificado TLS fuera de vigencia");
                }
                if (c.getNotAfter().toInstant().isBefore(Instant.now().plus(Duration.ofDays(30)))) {
                    LOG.warning("tls: el certificado caduca el " + c.getNotAfter().toInstant());
                }
                LOG.info("tls: certificado " + c.getSubjectX500Principal().getName() + " hasta " + c.getNotAfter().toInstant());
            }
        }
        if (claves != 1) {
            throw new GeneralSecurityException("el almacen TLS debe tener exactamente una clave privada");
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, clave);
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        return ctx.getSocketFactory();
    }
}
