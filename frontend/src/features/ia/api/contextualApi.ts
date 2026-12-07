import { ApiError, flujo, peticion } from '@/shared/api/http'

export interface SolicitudContextual {
  tema: string
  tipoRecurso?: 'SENAL' | 'INCIDENTE'
  recursoId?: string
  idioma: 'es' | 'en'
  /** Seleccion PROVISIONAL de un formulario aun no guardado (el servidor la trata como dato no confiable y acotado). */
  formulario?: Record<string, string>
  /** Campos VISIBLES de la seccion, en el orden de la pantalla (clave y titulo localizado). Los valores los relee el servidor; aqui no viajan. */
  campos?: { clave: string; etiqueta: string }[]
}

/**
 * Nexo contextual: UNA explicacion en vivo (NDJSON), sin conversacion. alFragmento recibe el texto a medida que el modelo lo genera; la promesa resuelve con el
 * texto final verificado por el servidor. Abortar la senal detiene la generacion en el servidor. No crea conversaciones ni guarda mensajes.
 */
export const contextualApi = {
  /** Avisa al servidor de que se mostrara una explicacion de la cache de sesion: revalida permisos/recurso y audita la reutilizacion (no ejecuta el modelo). 403/404 = la cache ya no vale. */
  reutilizada: (cuerpo: SolicitudContextual) => peticion<void>('/api/ia/contexto/reutilizada', { metodo: 'POST', cuerpo }),
  explicar: async (cuerpo: SolicitudContextual, alFragmento: (texto: string) => void, signal: AbortSignal) => {
    let final: string | undefined
    let error: ApiError | undefined
    await flujo('/api/ia/contexto/explicar', { metodo: 'POST', cuerpo, signal }, (e) => {
      const ev = e as { tipo?: string; texto?: string; codigo?: string; mensaje?: string }
      if (ev.tipo === 'fragmento' && typeof ev.texto === 'string') alFragmento(ev.texto)
      else if (ev.tipo === 'fin' && typeof ev.texto === 'string') final = ev.texto
      else if (ev.tipo === 'error') error = new ApiError(502, ev.codigo ?? 'LLM_ERROR', ev.mensaje ?? '')
    })
    if (error) throw error
    if (final === undefined) throw new ApiError(502, 'LLM_RESPUESTA_INCOMPLETA', '')
    return final
  },
}
