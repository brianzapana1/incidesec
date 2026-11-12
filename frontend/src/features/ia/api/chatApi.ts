import { peticion } from '@/shared/api/http'

export interface EstadoChat { habilitado: boolean; modelo: string | null; local: boolean; maxCaracteresPregunta: number; retencionDias: number }
export interface Conversacion { id: string; titulo: string | null; estado: 'ACTIVA' | 'CERRADA' | 'ARCHIVADA'; incidenteId: string | null; creadaAt: string; actualizadaAt: string }
export interface Referencia { tipo: 'incidente'; id: string; codigo: string }
export interface MensajeChat { id: string; rol: 'USUARIO' | 'ASISTENTE'; contenido: string | null; referencias: Referencia[]; oculto: boolean; creadaAt: string }
export interface RespuestaChat { pregunta: MensajeChat; respuesta: MensajeChat; generado: boolean; modelo: string; advertencias: string[] }

const conv = (id: string) => `/api/ia/conversaciones/${encodeURIComponent(id)}`

/** Solo endpoints de ChatController. La organizacion y el usuario salen de la sesion en el servidor. */
export const chatApi = {
  estado: () => peticion<EstadoChat>('/api/ia/chat/estado'),
  conversaciones: () => peticion<Conversacion[]>('/api/ia/conversaciones'),
  crear: (incidenteId?: string) => peticion<Conversacion>('/api/ia/conversaciones', { metodo: 'POST', cuerpo: incidenteId ? { incidenteId } : {} }),
  mensajes: (id: string) => peticion<MensajeChat[]>(`${conv(id)}/mensajes`),
  preguntar: (id: string, pregunta: string, idioma: 'es' | 'en') =>
    peticion<RespuestaChat>(`${conv(id)}/mensajes`, { metodo: 'POST', cuerpo: { pregunta, idioma } }),
  cerrar: (id: string) => peticion<Conversacion>(`${conv(id)}/cerrar`, { metodo: 'POST' }),
}
