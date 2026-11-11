/** Contrato de IaController (backend). La salida es la propuesta ORIGINAL de la IA tal como se guardo (inmutable). */
export type TipoSugerencia = 'CLASIFICACION' | 'RECUPERACION' | 'RESUMEN' | 'RESPUESTA_CHAT'
export type Decision = 'PENDIENTE' | 'ACEPTADA' | 'MODIFICADA' | 'RECHAZADA' | 'NO_APLICA'

export interface EstadoIa {
  habilitada: boolean
  servicioDisponible: boolean
  clasificadorDisponible: boolean
  motivoClasificador: string | null
  versionModelo: string | null
  versionTaxonomia: string | null
  datosEnsayo: boolean
  permitirNoValidado: boolean
  mecanismos: Record<string, string>
}

export interface Hecho { etiqueta: string; texto: string; fuente: string }

export interface SalidaClasificacion {
  categoriaCanonica: string | null
  abstencion: boolean
  margen: number
  umbral: number
  aplicable: boolean
  categoriaNombre: string | null
  estadoModelo: string
  datosEnsayo: boolean
}

export interface SalidaSimilares {
  resultados: { incidenteId: string; codigo: string; titulo: string; estado: string; similitud: number }[]
  umbral: number
  umbralValidado: boolean
  sinAntecedentes: boolean
  candidatosEvaluados: number
}

export interface SalidaResumen {
  estado_actual: { texto: string; fuente: string } | null
  hechos: Hecho[]
  evidencias_consultadas: { id: string; texto: string; estado: string; fecha: string }[]
  acciones_registradas: { tipo: string; texto: string; fecha: string }[]
  incertidumbres: { regla: string; texto: string }[]
  datos_desconocidos: string[]
  advertencias: string[]
  /** Permisos que el lector no tiene: esas secciones las ocultó el servidor. */
  seccionesOcultas?: string[]
}

export interface Sugerencia {
  id: string
  tipo: TipoSugerencia
  incidenteId: string | null
  modeloCodigo: string
  versionModelo: string
  estadoModelo: string
  salida: Record<string, unknown>
  referencias: unknown[]
  decision: Decision
  solicitadoPor: string | null
  creadaAt: string
  decisionPor: string | null
  decisionAt: string | null
  justificacion: string | null
  salidaModificada: Record<string, unknown> | null
}

export interface DecisionCuerpo {
  decision: 'ACEPTADA' | 'MODIFICADA' | 'RECHAZADA'
  motivo?: string
  salidaModificada?: Record<string, string>
}

export interface RespuestaAsistente {
  resultadoId: string
  intencion: string
  texto: string
  hayDatos: boolean
  rechazada: boolean
  referencias: string[]
  advertencias: string[]
  versionMecanismo: string
}

export const CATEGORIAS_V2 = ['PHISHING', 'MALWARE', 'ACCESO_NO_AUTORIZADO', 'USO_INDEBIDO_DE_DATOS', 'VULNERABILIDAD_CONFIGURACION', 'EVENTO_BENIGNO'] as const
export const ESTADOS_HUMANOS = ['EVIDENCIA_INSUFICIENTE', 'FUERA_DE_ALCANCE'] as const
