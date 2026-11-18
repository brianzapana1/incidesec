import { peticion } from '@/shared/api/http'
import type { OrdenCorreo, RetenidoCorreo, SolicitudContenido } from '../types'

const ruta = (id: string) => encodeURIComponent(id)

/** Solo endpoints de OrdenCorreoController. La organizacion sale de la sesion; los permisos los vuelve a comprobar el servidor. */
export const correoApi = {
  retenidos: () => peticion<RetenidoCorreo[]>('/api/correo/retenidos'),
  ordenes: (senalId?: string) => peticion<OrdenCorreo[]>('/api/correo/ordenes', { query: senalId ? { senalId } : {} }),
  liberar: (senalId: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/senales/${ruta(senalId)}/liberar`, { metodo: 'POST', cuerpo: { motivo } }),
  retener: (senalId: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/senales/${ruta(senalId)}/retener`, { metodo: 'POST', cuerpo: { motivo } }),
  aprobar: (id: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/ordenes/${ruta(id)}/aprobar`, { metodo: 'POST', cuerpo: motivo ? { motivo } : {} }),
  cancelar: (id: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/ordenes/${ruta(id)}/cancelar`, { metodo: 'POST', cuerpo: { motivo } }),
  solicitarContenido: (senalId: string) => peticion<SolicitudContenido>(`/api/correo/senales/${ruta(senalId)}/contenido`, { metodo: 'POST' }),
  contenido: (id: string) => peticion<SolicitudContenido>(`/api/correo/contenido/${ruta(id)}`),
  rechazar: (id: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/ordenes/${ruta(id)}/rechazar`, { metodo: 'POST', cuerpo: { motivo } }),
}
