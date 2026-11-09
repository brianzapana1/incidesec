/** Contratos reales de Spring Boot (riesgos/web/dto/RiesgoDtos.java). El nivel oficial lo calcula el servidor. */
export type NivelRiesgo = 'BAJO' | 'MEDIO' | 'ALTO' | 'CRITICO'
export const NIVELES: NivelRiesgo[] = ['BAJO', 'MEDIO', 'ALTO', 'CRITICO']

export interface ModeloRiesgo {
  id: string
  codigo: string
  version: number
  descripcion: string | null
  criteriosProbabilidad: unknown
  criteriosImpacto: unknown
  vigenteDesde: string
}

export interface CeldaMatriz {
  probabilidad: number
  impacto: number
  valor: number
  /** Codigo del servidor; se trata como texto por si el modelo define otros niveles. */
  nivel: string
  prioridad: number
}

export interface Matriz {
  modelo: ModeloRiesgo
  celdas: CeldaMatriz[]
}

export interface Evaluacion {
  id: string
  incidenteId: string
  modeloId: string
  modeloCodigo: string
  versionModelo: number
  evaluadorId: string
  probabilidad: number
  impacto: number
  valor: number
  nivel: string
  justificacion: string
  evaluadaAt: string
}

export interface IncidenteRiesgo {
  incidenteId: string
  codigo: string
  titulo: string
  estado: string
  probabilidad: number
  impacto: number
  valor: number
  nivel: string
  evaluadaAt: string
}

export interface Pagina<T> {
  contenido: T[]
  pagina: number
  tamano: number
  total: number
}

export interface EvaluarRiesgo {
  probabilidad: number
  impacto: number
  justificacion: string
}
