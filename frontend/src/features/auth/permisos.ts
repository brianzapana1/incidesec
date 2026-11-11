import type { QueryClient } from '@tanstack/react-query'
import type { Perfil } from './types'

/**
 * Codigos EXACTOS del catalogo del backend (Permisos.java). Fuente unica para menus, rutas y acciones: no escribir literales
 * nuevos en los componentes. Solo muestran u ocultan interfaz; la autorizacion real la impone Spring Security.
 */
export const PERM = {
  USUARIOS_LEER: 'USUARIOS_LEER',
  USUARIOS_CREAR: 'USUARIOS_CREAR',
  USUARIOS_EDITAR: 'USUARIOS_EDITAR',
  ROLES_LEER: 'ROLES_LEER',
  ROLES_ASIGNAR: 'ROLES_ASIGNAR',
  ROLES_GESTIONAR: 'ROLES_GESTIONAR',
  AUDITORIA_LEER: 'AUDITORIA_LEER',
  INCIDENTES_LEER: 'INCIDENTES_LEER',
  INCIDENTES_CREAR: 'INCIDENTES_CREAR',
  INCIDENTES_EDITAR: 'INCIDENTES_EDITAR',
  INCIDENTES_CAMBIAR_ESTADO: 'INCIDENTES_CAMBIAR_ESTADO',
  INCIDENTES_ASIGNAR: 'INCIDENTES_ASIGNAR',
  INCIDENTES_SEGUIMIENTO: 'INCIDENTES_SEGUIMIENTO',
  RIESGOS_LEER: 'RIESGOS_LEER',
  RIESGOS_EVALUAR: 'RIESGOS_EVALUAR',
  EVIDENCIAS_LEER: 'EVIDENCIAS_LEER',
  EVIDENCIAS_GESTIONAR: 'EVIDENCIAS_GESTIONAR',
  ORGANIZACION_CONFIGURAR: 'ORGANIZACION_CONFIGURAR',
  SEGURIDAD_LEER: 'SEGURIDAD_LEER',
  SEGURIDAD_CONFIGURAR: 'SEGURIDAD_CONFIGURAR',
  IA_USAR: 'IA_USAR',
  IA_DECIDIR: 'IA_DECIDIR',
} as const

/** Prefijo de clave de TanStack Query -> permiso de lectura que la protege. Al perder el permiso, esa cache se descarta. */
export const CACHE_POR_PERMISO: { clave: string; subclave?: string; permiso: string }[] = [
  { clave: 'admin', subclave: 'usuarios', permiso: PERM.USUARIOS_LEER },
  { clave: 'admin', subclave: 'roles', permiso: PERM.ROLES_LEER },
  { clave: 'admin', subclave: 'permisos', permiso: PERM.ROLES_LEER },
  { clave: 'admin', subclave: 'auditoria', permiso: PERM.AUDITORIA_LEER },
  { clave: 'incidentes', permiso: PERM.INCIDENTES_LEER },
  { clave: 'riesgos', permiso: PERM.RIESGOS_LEER },
  { clave: 'evidencias', permiso: PERM.EVIDENCIAS_LEER },
  { clave: 'seguridad', permiso: PERM.SEGURIDAD_LEER },
  { clave: 'ia', permiso: PERM.IA_USAR },
]

/** Descarta de la cache lo que el perfil vigente ya no autoriza (los datos protegidos no deben quedar visibles tras una revocacion). */
export function descartarCacheNoAutorizada(qc: QueryClient, permisos: readonly string[]) {
  for (const r of CACHE_POR_PERMISO) {
    if (!permisos.includes(r.permiso)) qc.removeQueries({ queryKey: r.subclave ? [r.clave, r.subclave] : [r.clave] })
  }
}

/**
 * Valida la respuesta de GET /api/auth/me. Si falta algo esencial NO se concede nada por defecto: se rechaza el perfil
 * (el llamador mantiene la sesion anterior o no abre sesion).
 */
export function validarPerfil(p: unknown): Perfil {
  const o = p as Partial<Perfil> | null
  const textos = (v: unknown): v is string[] => Array.isArray(v) && v.every((x) => typeof x === 'string')
  if (!o || typeof o.usuarioId !== 'string' || typeof o.organizacionId !== 'string' || !textos(o.permisos) || !textos(o.roles)) {
    throw new Error('perfil-invalido')
  }
  return { usuarioId: o.usuarioId, organizacionId: o.organizacionId, organizacion: String(o.organizacion ?? ''), correo: String(o.correo ?? ''),
    nombre: String(o.nombre ?? ''), roles: o.roles, permisos: o.permisos,
    // Respuestas antiguas no traen estos campos: se tratan como "sin cambio exigido" (no concede nada).
    cambioPasswordRequerido: o.cambioPasswordRequerido === true, passwordVenceEn: typeof o.passwordVenceEn === 'string' ? o.passwordVenceEn : null,
    mfaInscripcionRequerida: o.mfaInscripcionRequerida === true, primerAcceso: o.primerAcceso === true }
}
