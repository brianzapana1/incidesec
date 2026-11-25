package com.incidesec.smtp.analisis;

/**
 * Indicadores propios del análisis local (F4). El prefijo {@code ISC_} los distingue de los símbolos de Rspamd: NO son
 * símbolos de Rspamd ni equivalen a su puntuación (H-INT-18). Cada uno tiene un peso entero fijo; la puntuación de un
 * mensaje es la suma de los pesos de sus indicadores. Son reglas sencillas y explicables, no una detección completa de
 * malware ni de phishing.
 */
public enum Indicador {
    /** Falta la cabecera From (obligatoria, RFC 5322 §3.6). */
    ISC_SIN_FROM(3),
    /** Más de una cabecera From (RFC 5322 §3.6 admite una sola). */
    ISC_FROM_MULTIPLE(3),
    /** Falta la cabecera Date (obligatoria, RFC 5322 §3.6). */
    ISC_SIN_DATE(1),
    /** Falta Message-ID (recomendada, RFC 5322 §3.6.4). */
    ISC_SIN_MESSAGE_ID(1),
    /** Una línea de la sección de cabeceras no tiene la forma {@code nombre: valor}. */
    ISC_CABECERA_MALFORMADA(2),
    /** El dominio de Reply-To no es el de From. */
    ISC_REPLY_TO_DISTINTO(2),
    /** El dominio de MAIL FROM (sobre) no es el de la cabecera From. */
    ISC_REMITENTE_SOBRE_DISTINTO(1),
    /** Estructura MIME inválida: multipart sin boundary, sin cierre, base64 inválido o similar. */
    ISC_MIME_MALFORMADO(3),
    /** Se alcanzó un límite de análisis (cabeceras, partes, profundidad o adjuntos); el resto no se analizó. */
    ISC_LIMITE_ANALISIS(2),
    /** El mensaje tiene al menos un adjunto. Informativo. */
    ISC_ADJUNTO(0),
    /** Un adjunto tiene una extensión ejecutable o de script (exe, js, scr, bat, ...). */
    ISC_ADJUNTO_EJECUTABLE(6),
    /** Un adjunto ofimático con macros (docm, xlsm, pptm, ...). */
    ISC_ADJUNTO_MACROS(4),
    /** Un adjunto con doble extensión engañosa, como {@code factura.pdf.exe}. */
    ISC_DOBLE_EXTENSION(4),
    /** Una parte text/html. Informativo. */
    ISC_HTML(0),
    /** El texto contiene al menos un enlace http o https. Informativo; los enlaces nunca se abren. */
    ISC_URL(0),
    /** Un enlace apunta a una dirección IP literal en vez de a un nombre. */
    ISC_URL_IP(3),
    /** El análisis falló de forma inesperada; el mensaje se retiene (fallo cerrado). */
    ISC_ERROR_ANALISIS(0);

    private final int peso;

    Indicador(int peso) {
        this.peso = peso;
    }

    public int peso() {
        return peso;
    }
}
