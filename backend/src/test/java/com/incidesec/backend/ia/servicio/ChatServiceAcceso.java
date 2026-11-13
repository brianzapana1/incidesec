package com.incidesec.backend.ia.servicio;

/** Acceso de pruebas a textos del servidor que son package-private en ChatService. */
public final class ChatServiceAcceso {

    private ChatServiceAcceso() {
    }

    public static String privacidad() {
        return ChatService.PRIVACIDAD_ES;
    }
}
