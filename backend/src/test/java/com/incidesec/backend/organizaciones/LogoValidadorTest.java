package com.incidesec.backend.organizaciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.organizaciones.servicio.LogoValidador;
import com.incidesec.backend.organizaciones.servicio.LogoValidador.Imagen;
import com.incidesec.backend.seguridad.web.ApiException;

/** Validacion por contenido de logotipos con cabeceras sinteticas (sin PostgreSQL). */
class LogoValidadorTest {

    /** PNG minimo: firma + IHDR con ancho/alto; no hace falta que sea decodificable, el validador solo lee la cabecera. */
    static byte[] png(int ancho, int alto) {
        byte[] b = new byte[33];
        byte[] firma = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
        System.arraycopy(firma, 0, b, 0, 8);
        b[11] = 13;
        System.arraycopy("IHDR".getBytes(StandardCharsets.US_ASCII), 0, b, 12, 4);
        escribir32(b, 16, ancho);
        escribir32(b, 20, alto);
        return b;
    }

    static byte[] jpeg(int ancho, int alto) {
        return new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x04, 0x00, 0x00, // APP0 de 4 bytes
                (byte) 0xFF, (byte) 0xC0, 0x00, 0x0B, 0x08, (byte) (alto >> 8), (byte) alto, (byte) (ancho >> 8), (byte) ancho, 0x01, 0x01, 0x11, 0x00 };
    }

    static byte[] webpLossless(int ancho, int alto) {
        byte[] b = new byte[40];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, b, 0, 4);
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, b, 8, 4);
        System.arraycopy("VP8L".getBytes(StandardCharsets.US_ASCII), 0, b, 12, 4);
        b[20] = 0x2F;
        int w = ancho - 1, h = alto - 1;
        b[21] = (byte) w;
        b[22] = (byte) (((w >> 8) & 0x3F) | ((h & 0x03) << 6));
        b[23] = (byte) (h >> 2);
        b[24] = (byte) ((h >> 10) & 0x0F);
        return b;
    }

    private static void escribir32(byte[] b, int pos, int v) {
        b[pos] = (byte) (v >> 24);
        b[pos + 1] = (byte) (v >> 16);
        b[pos + 2] = (byte) (v >> 8);
        b[pos + 3] = (byte) v;
    }

    private static void codigo(String esperado, byte[] datos) {
        ApiException e = assertThrows(ApiException.class, () -> LogoValidador.analizar(datos));
        assertEquals(esperado, e.getCodigo());
    }

    @Test
    void aceptaPngJpegYWebpPorContenidoYLeeDimensiones() {
        Imagen p = LogoValidador.analizar(png(300, 120));
        assertEquals("image/png", p.mime());
        assertEquals(300, p.ancho());
        assertEquals(120, p.alto());
        Imagen j = LogoValidador.analizar(jpeg(640, 480));
        assertEquals("image/jpeg", j.mime());
        assertEquals(640, j.ancho());
        assertEquals(480, j.alto());
        Imagen w = LogoValidador.analizar(webpLossless(512, 256));
        assertEquals("image/webp", w.mime());
        assertEquals(512, w.ancho());
        assertEquals(256, w.alto());
    }

    @Test
    void rechazaSvgHtmlYOtrosFormatosAunqueDigan_ser_imagen() {
        codigo("TIPO_NO_PERMITIDO", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8));
        codigo("TIPO_NO_PERMITIDO", "<html><body>x</body></html>".getBytes(StandardCharsets.UTF_8));
        codigo("TIPO_NO_PERMITIDO", "GIF89a......".getBytes(StandardCharsets.US_ASCII));
        codigo("TIPO_NO_PERMITIDO", "%PDF-1.7 ....".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void rechazaVacioDemasiadoGrandeYDimensionesExcesivas() {
        codigo("ARCHIVO_INVALIDO", new byte[0]);
        byte[] grande = png(10, 10);
        byte[] enorme = new byte[LogoValidador.MAX_BYTES + 1];
        System.arraycopy(grande, 0, enorme, 0, grande.length);
        codigo("ARCHIVO_DEMASIADO_GRANDE", enorme);
        codigo("DIMENSIONES_NO_PERMITIDAS", png(LogoValidador.MAX_LADO + 1, 100));
        codigo("DIMENSIONES_NO_PERMITIDAS", jpeg(100, LogoValidador.MAX_LADO + 1));
        codigo("ARCHIVO_INVALIDO", png(0, 10));
    }

    @Test
    void rechazaCabecerasTruncadasOCorruptas() {
        codigo("ARCHIVO_INVALIDO", new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0 });
        codigo("ARCHIVO_INVALIDO", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9 });
        byte[] w = webpLossless(10, 10);
        w[20] = 0x00;
        codigo("ARCHIVO_INVALIDO", w);
    }

    @Test
    void extensionYContentTypeDelClienteNoInfluyen() {
        // El validador solo recibe bytes: un PNG "llamado .svg" sigue siendo PNG, y un SVG "llamado .png" sigue rechazado.
        assertEquals("png", LogoValidador.analizar(png(10, 10)).extension());
        codigo("TIPO_NO_PERMITIDO", "<svg/>".getBytes(StandardCharsets.UTF_8));
    }
}
