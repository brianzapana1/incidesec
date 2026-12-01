package com.incidesec.backend.evidencias;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.evidencias.servicio.EvidenciaValidador;
import com.incidesec.backend.seguridad.web.ApiException;

class EvidenciaValidadorTest {

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static void codigo(String esperado, byte[] datos, String nombre) {
        assertEquals(esperado, assertThrows(ApiException.class, () -> EvidenciaValidador.analizar(datos, nombre)).getCodigo());
    }

    @Test
    void clasificaPorContenido() {
        assertEquals("application/pdf", EvidenciaValidador.analizar(b("%PDF-1.7 ..."), "x.bin").mime());
        assertEquals("image/png", EvidenciaValidador.analizar(new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0 }, "a").mime());
        assertEquals("image/jpeg", EvidenciaValidador.analizar(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }, "a").mime());
        assertEquals("application/vnd.tcpdump.pcap", EvidenciaValidador.analizar(
                new byte[] { (byte) 0xD4, (byte) 0xC3, (byte) 0xB2, (byte) 0xA1, 2, 0, 4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0 }, "t.pcap").mime());
        assertEquals("text/plain", EvidenciaValidador.analizar(b("linea de log\n"), "auth.LOG").mime());
        assertEquals("text/csv", EvidenciaValidador.analizar(b("a,b\n1,2"), "t.csv").mime());
        assertEquals("message/rfc822", EvidenciaValidador.analizar(b("From: a@b.c\n\nhola"), "m.eml").mime());
    }

    @Test
    void rechazaEjecutablesScriptsYContenidoQueMiente() {
        codigo("TIPO_NO_PERMITIDO", new byte[] { 'M', 'Z', (byte) 0x90, 0, 3, 0 }, "malware.exe");
        codigo("TIPO_NO_PERMITIDO", b("<svg xmlns=\"http://www.w3.org/2000/svg\"/>"), "logo.png"); // sin extension de texto permitida
        codigo("TIPO_NO_PERMITIDO", b("#!/bin/sh\nrm -rf /"), "script.sh");
        codigo("TIPO_NO_PERMITIDO", new byte[] { 'a', 0, 'b' }, "binario.txt"); // NUL: no es texto
        codigo("TIPO_NO_PERMITIDO", new byte[] { (byte) 0xC3, (byte) 0x28 }, "mal.txt"); // UTF-8 invalido
        codigo("TIPO_NO_PERMITIDO", new byte[] { 'P', 'K', 3, 4 }, "archivo.zip");
    }

    /** H-EVI-03: una cabecera %PDF- no legitima un nombre ejecutable (se descarga con el nombre original). */
    @Test
    void unaCabeceraValidaNoLegitimaUnNombreEjecutable() {
        byte[] pdf = b("%PDF-1.7\r\necho hola\r\n");
        for (String n : new String[] { "x.bat", "X.CMD", "informe.pdf.bat", "x.ps1", "x.vbs", "x.js", "x.jar", "x.lnk", "x.hta", "x.bat.", "x.bat ", "x.bat. .", "x.sh" }) {
            codigo("TIPO_NO_PERMITIDO", pdf, n);
        }
        // los nombres legitimos y los sin extension siguen aceptandose
        assertEquals("application/pdf", EvidenciaValidador.analizar(pdf, "x.pdf").mime());
        assertEquals("application/pdf", EvidenciaValidador.analizar(pdf, "bat.pdf").mime());
        assertEquals("application/pdf", EvidenciaValidador.analizar(pdf, "sin_extension").mime());
        assertEquals("application/pdf", EvidenciaValidador.analizar(pdf, null).mime());
    }

    @Test
    void validaVacioYTamano() {
        codigo("ARCHIVO_INVALIDO", new byte[0], "a.txt");
        codigo("ARCHIVO_DEMASIADO_GRANDE", new byte[(int) EvidenciaValidador.MAX_BYTES + 1], "a.txt");
    }

    @Test
    void nombreSeguroQuitaRutasControlYCaracteresPeligrosos() {
        assertEquals("passwd.pdf", EvidenciaValidador.nombreSeguro("../../etc/passwd.pdf"));
        assertEquals("x.pdf", EvidenciaValidador.nombreSeguro("C:\\Users\\a\\x.pdf"));
        assertEquals("evidencia", EvidenciaValidador.nombreSeguro("../.."));
        assertEquals("evidencia", EvidenciaValidador.nombreSeguro(null));
        assertEquals("Acmeevil.txt", EvidenciaValidador.nombreSeguro("Acme\u202Eevil.txt"));
        assertEquals("ab.txt", EvidenciaValidador.nombreSeguro("a\u0007b<>.txt"));
        assertEquals(255, EvidenciaValidador.nombreSeguro("x".repeat(400)).length());
        String emoji = "x".repeat(254) + "😀😀"; // el recorte no parte un par sustituto
        String corto = EvidenciaValidador.nombreSeguro(emoji);
        assertEquals(255, corto.codePointCount(0, corto.length()));
        assertEquals(corto, new String(corto.getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.UTF_8));
    }
}
