import { peticion } from '@/shared/api/http'

/** Contrato de PlataformaController. Cabecera propia (CSRF del plano de plataforma) y 401 publicos: no es la sesion de organizacion. */
const OP = { publica: true, cabeceras: { 'X-Incidesec-Plataforma': '1' } } as const

export interface DatosInvitacion { organizacion: string; dominio: string; correo: string }
export interface Inscripcion { secretoBase32: string; otpauthUri: string }
export interface OrganizacionPlataforma {
  id: string; nombre: string; dominio: string; activa: boolean; creadaAt: string; usuarios: number
  invitacionEstado: 'PENDIENTE' | 'USADA' | 'REVOCADA' | null; invitacionExpira: string | null; envioEstado: 'PENDIENTE' | 'ENVIADO' | 'FALLIDO' | null
}

/** GET /api/plataforma/wazuh/dedicadas: metadatos tecnicos de fuentes Wazuh dedicadas verificadas (sin contenido de la empresa). */
export interface DedicadaWazuh {
  fuenteId: string; organizacionId: string; organizacion: string; fuente: string; modalidad: 'DEDICADA' | 'COMPARTIDA'; activa: boolean
  instancia: string; clusterUuid: string; verificadaAt: string | null; confirmada: boolean
}

export const invitacionApi = {
  validar: (token: string) => peticion<DatosInvitacion>('/api/invitaciones/validar', { ...OP, metodo: 'POST', cuerpo: { token } }),
  aceptar: (token: string, password: string) => peticion<DatosInvitacion>('/api/invitaciones/aceptar', { ...OP, metodo: 'POST', cuerpo: { token, password } }),
}

export const plataformaApi = {
  yo: () => peticion<{ correo: string; nombre: string }>('/api/plataforma/auth/yo', OP),
  login: (correo: string, password: string, codigo: string) =>
    peticion<{ estado: string }>('/api/plataforma/auth/login', { ...OP, metodo: 'POST', cuerpo: { correo, password, codigo } }),
  inscribir: (correo: string, password: string) => peticion<Inscripcion>('/api/plataforma/auth/inscribir', { ...OP, metodo: 'POST', cuerpo: { correo, password } }),
  confirmar: (correo: string, password: string, nuevaPassword: string, codigo: string) =>
    peticion<void>('/api/plataforma/auth/confirmar', { ...OP, metodo: 'POST', cuerpo: { correo, password, nuevaPassword, codigo } }),
  logout: () => peticion<void>('/api/plataforma/auth/logout', { ...OP, metodo: 'POST' }),
  organizaciones: () => peticion<OrganizacionPlataforma[]>('/api/plataforma/organizaciones', OP),
  crear: (d: { nombre: string; dominio: string; correoAdmin: string; nombreAdmin?: string }) =>
    peticion<{ organizacionId: string; invitacionEnviada: boolean }>('/api/plataforma/organizaciones', { ...OP, metodo: 'POST', cuerpo: d }),
  reenviar: (id: string) => peticion<{ invitacionEnviada: boolean }>(`/api/plataforma/organizaciones/${encodeURIComponent(id)}/reenviar-invitacion`, { ...OP, metodo: 'POST' }),
  dedicadas: () => peticion<DedicadaWazuh[]>('/api/plataforma/wazuh/dedicadas', OP),
  confirmarDedicada: (id: string, instancia: string, clusterUuid: string) =>
    peticion<void>(`/api/plataforma/wazuh/fuentes/${encodeURIComponent(id)}/confirmar`, { ...OP, metodo: 'POST', cuerpo: { instancia, clusterUuid } }),
  descartarAcceso: (id: string) => peticion<void>(`/api/plataforma/wazuh/fuentes/${encodeURIComponent(id)}/descartar-acceso`, { ...OP, metodo: 'POST' }),
  retirarDedicada: (id: string) => peticion<void>(`/api/plataforma/wazuh/fuentes/${encodeURIComponent(id)}/retirar`, { ...OP, metodo: 'POST' }),
  /** D-F8-PERM-03: concede al ADMIN de la organizacion los permisos empresariales nuevos del catalogo; devuelve solo los codigos agregados. */
  sincronizarPermisos: (id: string) =>
    peticion<{ agregados: string[] }>(`/api/plataforma/organizaciones/${encodeURIComponent(id)}/sincronizar-permisos`, { ...OP, metodo: 'POST' }),
  estado: (id: string, activa: boolean) => peticion<void>(`/api/plataforma/organizaciones/${encodeURIComponent(id)}/${activa ? 'reactivar' : 'suspender'}`, { ...OP, metodo: 'POST' }),
}
