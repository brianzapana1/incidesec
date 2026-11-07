package com.incidesec.backend.seguridad;

import java.util.Map;

/** Catalogo inicial de permisos (codigo -> descripcion). Las autoridades de Spring llevan el prefijo PERM_. */
public final class Permisos {

    public static final String USUARIOS_LEER = "USUARIOS_LEER";
    public static final String USUARIOS_CREAR = "USUARIOS_CREAR";
    public static final String USUARIOS_EDITAR = "USUARIOS_EDITAR";
    public static final String ROLES_LEER = "ROLES_LEER";
    public static final String ROLES_ASIGNAR = "ROLES_ASIGNAR";
    public static final String ROLES_GESTIONAR = "ROLES_GESTIONAR";
    public static final String AUDITORIA_LEER = "AUDITORIA_LEER";

    public static final Map<String, String> CATALOGO = Map.of(
            USUARIOS_LEER, "Listar usuarios de la organizacion",
            USUARIOS_CREAR, "Crear usuarios",
            USUARIOS_EDITAR, "Activar o desactivar usuarios",
            ROLES_LEER, "Listar roles y sus permisos",
            ROLES_ASIGNAR, "Asignar roles a usuarios",
            ROLES_GESTIONAR, "Crear roles y modificar sus permisos",
            AUDITORIA_LEER, "Consultar eventos de auditoria");

    private Permisos() {
    }
}
