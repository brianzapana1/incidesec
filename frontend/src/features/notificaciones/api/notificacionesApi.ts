import { peticion } from '@/shared/api/http'

export interface Notificacion {
  id: string
  tipo: string
  subtipo: string | null
  prioridad: 'MEDIA' | 'ALTA' | 'CRITICA' | null
  titulo: string | null
  equipo: string | null
  /** Ruta interna escrita por el servidor (p. ej. /senales/<id>). */
  enlace: string | null
  leida: boolean
  creadaAt: string
  leidaAt: string | null
  /** Datos reales y autorizados del evento (codigo, equipo, motivo...) para las plantillas; vacio en avisos anteriores. */
  datos?: Record<string, string>
}
export interface PaginaNotificaciones { contenido: Notificacion[]; pagina: number; tamano: number; total: number }

const base = '/api/notificaciones'

/** Solo endpoints de NotificacionController. El usuario y la organizacion salen de la sesion en el servidor. */
export const notificacionesApi = {
  listar: (pagina: number, tamano: number) => peticion<PaginaNotificaciones>(base, { query: { pagina, tamano } }),
  conteo: () => peticion<{ noLeidas: number }>(`${base}/conteo`),
  leer: (id: string) => peticion<void>(`${base}/${encodeURIComponent(id)}/leer`, { metodo: 'POST' }),
  leerTodas: () => peticion<{ noLeidas: number }>(`${base}/leer-todas`, { metodo: 'POST' }),
}
