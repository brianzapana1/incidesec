import { peticion } from '@/shared/api/http'
import type { Evaluacion, EvaluarRiesgo, IncidenteRiesgo, Matriz, ModeloRiesgo, Pagina } from '../types'

const inc = (id: string) => `/api/riesgos/incidentes/${encodeURIComponent(id)}`

/** Solo endpoints existentes en RiesgoController. La organizacion sale de la sesion en el servidor. */
export const riesgosApi = {
  modelo: () => peticion<ModeloRiesgo>('/api/riesgos/modelo'),
  matriz: () => peticion<Matriz>('/api/riesgos/matriz'),
  porNivel: (nivel: string, pagina: number, tamano: number) =>
    peticion<Pagina<IncidenteRiesgo>>('/api/riesgos/incidentes', { query: { nivel, pagina, tamano } }),
  vigente: (id: string) => peticion<Evaluacion>(`${inc(id)}/evaluacion-vigente`),
  historial: (id: string, pagina: number, tamano: number) =>
    peticion<Pagina<Evaluacion>>(`${inc(id)}/evaluaciones`, { query: { pagina, tamano } }),
  evaluar: (id: string, cuerpo: EvaluarRiesgo) => peticion<Evaluacion>(`${inc(id)}/evaluaciones`, { metodo: 'POST', cuerpo }),
}
