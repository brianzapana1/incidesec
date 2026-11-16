import { ApiError, flujo, peticion } from '@/shared/api/http'

export interface EstadoChat { habilitado: boolean; modelo: string | null; local: boolean; maxCaracteresPregunta: number; retencionDias: number }
export interface Conversacion { id: string; titulo: string | null; estado: 'ACTIVA' | 'CERRADA' | 'ARCHIVADA'; incidenteId: string | null; creadaAt: string; actualizadaAt: string }
export interface Referencia { tipo: 'incidente'; id: string; codigo: string }
export interface MensajeChat { id: string; rol: 'USUARIO' | 'ASISTENTE'; contenido: string | null; referencias: Referencia[]; oculto: boolean; creadaAt: string }
/** Pantalla actual (solo orienta al servidor; nunca autoriza): ver usePaginaActual. */
export interface PaginaContexto {
  tipo: 'INICIO' | 'INCIDENTES' | 'INCIDENTE' | 'NUEVO_INCIDENTE' | 'SENALES' | 'SENAL' | 'FUENTES' | 'AGENTES' | 'RIESGOS' | 'ASISTENTE' | 'USUARIOS'
    | 'ROLES' | 'ORGANIZACION' | 'AUDITORIA' | 'SEGURIDAD' | 'CUENTA' | 'NOTIFICACIONES'
  id?: string
  filtro?: string
  pagina?: number
  /** Filtros de la URL de la bandeja de señales (q, origen, estado, desde, hasta, sevMin, sevMax). */
  filtros?: Record<string, string>
}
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
  /**
   * Respuesta en vivo: alFragmento recibe el texto a medida que el servidor lo genera y verifica; la promesa resuelve con la respuesta
   * final guardada (texto verificado que reemplaza lo provisional). Abortar la senal detiene la generacion y no se guarda nada.
   */
  preguntarEnVivo: async (id: string, pregunta: string, idioma: 'es' | 'en', alFragmento: (texto: string) => void, signal?: AbortSignal, pagina?: PaginaContexto) => {
    let final: RespuestaChat | undefined
    let error: ApiError | undefined
    await flujo(`${conv(id)}/mensajes/flujo`, { metodo: 'POST', cuerpo: { pregunta, idioma, ...(pagina ? { pagina } : {}) }, signal }, (e) => {
      const ev = e as { tipo?: string; texto?: string; respuesta?: RespuestaChat; codigo?: string; mensaje?: string }
      if (ev.tipo === 'fragmento' && typeof ev.texto === 'string') alFragmento(ev.texto)
      else if (ev.tipo === 'fin' && ev.respuesta) final = ev.respuesta
      else if (ev.tipo === 'error') error = new ApiError(502, ev.codigo ?? 'LLM_ERROR', ev.mensaje ?? '')
    })
    if (error) throw error
    if (!final) throw new ApiError(502, 'LLM_RESPUESTA_INCOMPLETA', '')
    return final
  },
  cerrar: (id: string) => peticion<Conversacion>(`${conv(id)}/cerrar`, { metodo: 'POST' }),
}
