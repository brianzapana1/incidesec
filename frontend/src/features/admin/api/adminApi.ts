import { peticion } from '@/shared/api/http'
import type { CrearUsuario, EventoAuditoria, FiltroAuditoria, Pagina, Permiso, Rol, Usuario } from '../types'

const base = '/api/admin'
const id = (v: string) => encodeURIComponent(v)

/** Solo endpoints existentes en AdminController. La organizacion sale de la sesion en el servidor, nunca de aqui. */
export const adminApi = {
  usuarios: () => peticion<Usuario[]>(`${base}/usuarios`),
  crearUsuario: (d: CrearUsuario) => peticion<Usuario>(`${base}/usuarios`, { metodo: 'POST', cuerpo: d }),
  estadoUsuario: (uid: string, activo: boolean) => peticion<Usuario>(`${base}/usuarios/${id(uid)}/estado`, { metodo: 'PATCH', cuerpo: { activo } }),
  asignarRoles: (uid: string, rolIds: string[]) => peticion<Usuario>(`${base}/usuarios/${id(uid)}/roles`, { metodo: 'PUT', cuerpo: { rolIds } }),

  /** M4: 204 sin cuerpo. Exige USUARIOS_EDITAR y SEGURIDAD_CONFIGURAR; no fija ni revela contrasenas. */
  exigirCambioPassword: (uid: string, passwordActual: string) => peticion<void>(`${base}/usuarios/${id(uid)}/exigir-cambio-password`, { metodo: 'POST', cuerpo: { passwordActual } }),

  /** 204. Exige USUARIOS_EDITAR y SEGURIDAD_CONFIGURAR; no actua sobre uno mismo ni sobre administradores. Revoca factores y codigos; queda auditado. */
  restablecerMfa: (uid: string, passwordActual: string) => peticion<void>(`${base}/usuarios/${id(uid)}/restablecer-mfa`, { metodo: 'POST', cuerpo: { passwordActual } }),

  roles: () => peticion<Rol[]>(`${base}/roles`),
  crearRol: (d: { codigo: string; nombre: string; permisos: string[] }) => peticion<Rol>(`${base}/roles`, { metodo: 'POST', cuerpo: d }),
  renombrarRol: (rid: string, nombre: string) => peticion<Rol>(`${base}/roles/${id(rid)}`, { metodo: 'PUT', cuerpo: { nombre } }),
  permisosDelRol: (rid: string, permisos: string[]) => peticion<Rol>(`${base}/roles/${id(rid)}/permisos`, { metodo: 'PUT', cuerpo: { permisos } }),
  permisos: () => peticion<Permiso[]>(`${base}/permisos`),

  auditoria: (f: FiltroAuditoria) => peticion<Pagina<EventoAuditoria>>(`${base}/auditoria`, { query: { ...f } }),
}
