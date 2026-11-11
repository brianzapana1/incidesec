import { peticion } from '@/shared/api/http'
import type { DecisionCuerpo, EstadoIa, RespuestaAsistente, Sugerencia } from '../types'

const inc = (id: string) => `/api/incidentes/${encodeURIComponent(id)}/ia`

/** Solo endpoints existentes en IaController. La organizacion sale de la sesion en el servidor. */
export const iaApi = {
  estado: () => peticion<EstadoIa>('/api/ia/estado'),
  sugerencias: (id: string) => peticion<Sugerencia[]>(`${inc(id)}/sugerencias`),
  clasificar: (id: string) => peticion<Sugerencia>(`${inc(id)}/clasificacion`, { metodo: 'POST' }),
  similares: (id: string) => peticion<Sugerencia>(`${inc(id)}/similares`, { metodo: 'POST' }),
  resumen: (id: string) => peticion<Sugerencia>(`${inc(id)}/resumen`, { metodo: 'POST' }),
  decidir: (sugerenciaId: string, cuerpo: DecisionCuerpo) =>
    peticion<Sugerencia>(`/api/ia/sugerencias/${encodeURIComponent(sugerenciaId)}/decision`, { metodo: 'POST', cuerpo }),
  asistente: (consulta: string, incidenteId?: string) =>
    peticion<RespuestaAsistente>('/api/ia/asistente', { metodo: 'POST', cuerpo: { consulta, incidenteId } }),
}
