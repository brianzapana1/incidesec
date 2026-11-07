package com.incidesec.backend.seguridad.seguridad;

import java.util.UUID;

/** Principal: la organizacion efectiva sale de la BD (sesion verificada), nunca de datos del cliente. */
public record UsuarioAutenticado(UUID usuarioId, UUID organizacionId, UUID sesionId, String correo, String nombre) {
}
