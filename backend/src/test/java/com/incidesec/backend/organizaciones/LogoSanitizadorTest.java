package com.incidesec.backend.organizaciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.organizaciones.servicio.LogoSanitizador;
import com.incidesec.backend.organizaciones.servicio.LogoValidador;
import com.incidesec.backend.organizaciones.servicio.LogoValidador.Imagen;
import com.incidesec.backend.seguridad.web.ApiException;

/** Privacidad del logotipo: el archivo guardado no conserva EXIF, XMP ni datos anexos. */
class LogoSanitizadorTest {

    private static boolean contiene(byte[] datos, String texto) {
        return new String(datos, StandardCharsets.ISO_8859_1).contains(texto);
    }

    private static byte[] sanear(byte[] original) {
        Imagen i = LogoValidador.analizar(original);
        return LogoSanitizador.sanear(original, i);
    }

    @Test
    void jpegPierdeExifPeroConservaLaImagenYSusDimensiones() throws Exception {
        byte[] original = ImagenesPrueba.jpegConExif(120, 80, "GPS-SECRETO-16.5S-68.1W");
        assertTrue(contiene(original, "GPS-SECRETO"));
        byte[] limpio = sanear(original);
        assertFalse(contiene(limpio, "GPS-SECRETO"));
        assertFalse(contiene(limpio, "Exif"));
        var bi = ImageIO.read(new ByteArrayInputStream(limpio));
        assertEquals(120, bi.getWidth());
        assertEquals(80, bi.getHeight());
        assertEquals("image/jpeg", LogoValidador.analizar(limpio).mime());
    }

    @Test
    void pngPierdeDatosAnexosTrasIend() {
        byte[] original = ImagenesPrueba.pngConDatosAnexos(64, 64, "<html><script>alert(1)</script></html>");
        assertTrue(contiene(original, "<script>"));
        byte[] limpio = sanear(original);
        assertFalse(contiene(limpio, "<script>"));
        assertEquals("image/png", LogoValidador.analizar(limpio).mime());
    }

    @Test
    void webpPierdeExifXmpYDatosPosterioresAlRiff() {
        byte[] original = ImagenesPrueba.webpConMetadatos(40, 30, "UBICACION-PRIVADA");
        assertTrue(contiene(original, "UBICACION-PRIVADA"));
        byte[] limpio = sanear(original);
        assertFalse(contiene(limpio, "UBICACION-PRIVADA"));
        assertFalse(contiene(limpio, "EXIF"));
        assertFalse(contiene(limpio, "XMP "));
        assertFalse(contiene(limpio, "DATOS-ANEXOS"));
        Imagen i = LogoValidador.analizar(limpio);
        assertEquals("image/webp", i.mime());
        assertEquals(40, i.ancho());
        assertEquals(30, i.alto());
        assertEquals(0, limpio[20] & 0x0C, "banderas EXIF/XMP de VP8X apagadas");
    }

    @Test
    void rechazaImagenesQueSoloTienenCabeceraValidaOCorrupta() {
        byte[] solocabecera = LogoValidadorTest.png(30, 30); // firma + IHDR sin datos de imagen
        Imagen i = LogoValidador.analizar(solocabecera);
        ApiException e = assertThrows(ApiException.class, () -> LogoSanitizador.sanear(solocabecera, i));
        assertEquals("ARCHIVO_INVALIDO", e.getCodigo());
    }

    private static final Imagen WEBP = new Imagen("image/webp", "webp", 1, 1);

    @Test
    void webpConLienzoDistintoDeLaImagenOConDimensionesExcesivasSeRechaza() {
        byte[] lienzoMal = ImagenesPrueba.webpConMetadatos(40, 30, "x");
        lienzoMal[24] = (byte) (lienzoMal[24] + 5); // ancho del lienzo VP8X (offset 12 + 12) distinto del de VP8L
        assertEquals("ARCHIVO_INVALIDO", assertThrows(ApiException.class, () -> LogoSanitizador.sanear(lienzoMal, WEBP)).getCodigo());
        byte[] grande = ImagenesPrueba.webpConMetadatos(3000, 30, "x"); // VP8L admite 16384; el tope de la aplicacion es 2048
        assertEquals("DIMENSIONES_NO_PERMITIDAS", assertThrows(ApiException.class, () -> LogoSanitizador.sanear(grande, WEBP)).getCodigo());
    }

    @Test
    void webpSinTrozoDeImagenOConTrozoTruncadoSeRechaza() {
        byte[] sinImagen = ImagenesPrueba.webpConMetadatos(10, 10, "x");
        sinImagen[32] = 'Z'; // renombra el trozo VP8L (inicia en 12 + 18): ya no hay trozo de imagen
        assertEquals("ARCHIVO_INVALIDO", assertThrows(ApiException.class, () -> LogoSanitizador.sanear(sinImagen, WEBP)).getCodigo());
        byte[] truncado = java.util.Arrays.copyOf(ImagenesPrueba.webpConMetadatos(10, 10, "x"), 25);
        assertEquals("ARCHIVO_INVALIDO", assertThrows(ApiException.class, () -> LogoSanitizador.sanear(truncado, WEBP)).getCodigo());
    }

    @Test
    void rechazaWebpAnimadoOSinImagen() {
        byte[] webp = ImagenesPrueba.webpConMetadatos(10, 10, "x");
        webp[20] = (byte) (webp[20] | 0x02); // bandera de animacion en VP8X
        ApiException e = assertThrows(ApiException.class, () -> LogoSanitizador.sanear(webp, LogoValidador.analizar(webp)));
        assertEquals("TIPO_NO_PERMITIDO", e.getCodigo());
    }
}
