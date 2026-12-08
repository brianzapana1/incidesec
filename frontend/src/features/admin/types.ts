/** Contratos reales de Spring Boot (seguridad/web/dto/Dtos.java, AdminController). */

export interface Usuario {
  id: string
  correo: string
  nombre: string
  activo: boolean
  roles: string[] // codigos de rol
}

export interface Rol {
  id: string
  codigo: string
  nombre: string
  permisos: string[]
}

export interface Permiso {
  codigo: string
  descripcion: string
}

export interface EventoAuditoria {
  id: string
  actorId: string | null
  accion: string
  entidad: string
  entidadId: string | null
  /** JSON de "despues" como texto, tal como lo entrega el backend. */
  detalle: string | null
  creadoAt: string
  correlacionId: string | null
  /** USUARIO, SISTEMA o INTEGRACION. Opcional: respuestas de versiones anteriores no lo traen. */
  actorTipo?: 'USUARIO' | 'SISTEMA' | 'INTEGRACION'
  actorNombre?: string | null
  actorCorreo?: string | null
  /** Solo para usuarios: ACTIVO, INACTIVO, ELIMINADO o NO_DISPONIBLE (identidad no resoluble). */
  actorEstado?: 'ACTIVO' | 'INACTIVO' | 'ELIMINADO' | 'NO_DISPONIBLE' | null
}

export interface Pagina<T> {
  contenido: T[]
  pagina: number
  tamano: number
  total: number
}

export interface CrearUsuario {
  correo: string
  nombre: string
  password: string
  rolIds: string[]
}

export interface FiltroAuditoria {
  pagina: number
  tamano: number
  accion?: string
  entidad?: string
  desde?: string
  hasta?: string
  /** Busqueda libre (parcial) resuelta en el servidor. */
  q?: string
}
