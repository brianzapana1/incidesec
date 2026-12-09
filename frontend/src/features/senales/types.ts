/** Contratos reales de Spring Boot (senales/web/dto/SenalDtos.java y seguridad Dtos.PaginaResponse). */
export type EstadoSenal = 'PENDIENTE' | 'REVISADA' | 'DESCARTADA' | 'FALSO_POSITIVO' | 'ASOCIADA'
export type TipoFuente = 'CORREO' | 'WAZUH' | 'API' | 'MANUAL'

export const ESTADOS_SENAL: EstadoSenal[] = ['PENDIENTE', 'REVISADA', 'DESCARTADA', 'FALSO_POSITIVO', 'ASOCIADA']
export const ORIGENES: TipoFuente[] = ['CORREO', 'WAZUH', 'API', 'MANUAL']
export type NivelSospecha = 'INFORMATIVA' | 'SOSPECHOSA' | 'ALTA'
export const NIVELES_SOSPECHA: NivelSospecha[] = ['INFORMATIVA', 'SOSPECHOSA', 'ALTA']

export interface Pagina<T> { contenido: T[]; pagina: number; tamano: number; total: number }

export interface SenalResumen {
  id: string
  fuenteTipo: TipoFuente
  fuenteClave: string
  titulo: string
  fechaEvento: string
  recibidaAt: string
  severidadTecnica: number | null
  estado: EstadoSenal
  asociaciones: number
  /** Criterio relevancia-senales-v1 del servidor: false = trafico rutinario (solo visible con SENALES_LEER_CONTENIDO). */
  relevante: boolean
  /** Solo Wazuh: INFORMATIVA | SOSPECHOSA | ALTA (reglas explicables del servidor; no es una probabilidad de ataque). null en otros origenes o en un backend anterior. */
  sospecha?: NivelSospecha | null
  /** Solo correo: lo que el motor decidio DESPUES de la decision tecnica inicial (puede faltar en un backend anterior). */
  correoVeredicto?: string | null
  correoCategoria?: string | null
  correoGateway?: string | null
  correoClasificacionIa?: string | null
  correoMotivos?: string[]
}

export interface Asociacion {
  incidenteId: string
  /** null si la sesion no tiene INCIDENTES_LEER. */
  incidenteCodigo: string | null
  incidenteTitulo: string | null
  incidenteEstado: string | null
  vinculadaPor: string
  vinculadaAt: string
  motivo: string | null
}

export interface AdjuntoMeta { nombreOriginal: string | null; nombreNormalizado: string | null; mime: string | null; tamanoBytes: number | null; sha256: string | null }
export interface EventoHistorial { accion: string; actorId: string | null; fecha: string; motivo: string | null }

export interface SenalDetalle {
  id: string
  fuenteTipo: TipoFuente
  fuenteClave: string
  identificadorExterno: string | null
  titulo: string
  descripcion: string | null
  fechaEvento: string
  recibidaAt: string
  severidadTecnica: number | null
  estado: EstadoSenal
  hashOrigen: string | null
  /** null sin SENALES_LEER_CONTENIDO. */
  payloadOriginal: Record<string, unknown> | null
  correo: Record<string, unknown> | null
  wazuh: Record<string, unknown> | null
  adjuntos: AdjuntoMeta[]
  asociaciones: Asociacion[]
  historial: EventoHistorial[]
}

export interface FiltroSenales {
  q?: string
  sospecha?: string
  fuenteTipo?: string
  estado?: string
  desde?: string
  hasta?: string
  severidadMin?: number
  severidadMax?: number
  /** TODAS solo con SENALES_LEER_CONTENIDO; por defecto el servidor devuelve RELEVANTES. */
  relevancia?: 'RELEVANTES' | 'TODAS'
  /** Finalidad operativa (10-300 caracteres): obligatoria con relevancia=TODAS; queda auditada. */
  motivo?: string
  pagina: number
  tamano: number
}
