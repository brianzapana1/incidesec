/** Contratos de riesgos/web/dto/PerfilDtos.java. El servidor solo devuelve codigos e identificadores; los textos viven en i18n (`profile.*`). */
export interface RespuestaPerfil {
  varianteId: string
  codigos: string[]
  texto: string
}
export type RespuestasPerfil = Record<string, RespuestaPerfil>

export interface ItemRecorrido {
  posicion: string
  tipo: 'UNICA' | 'MULTIPLE' | 'TEXTO'
  varianteId: string | null
  opciones: string[]
  excluyentes: string[]
  estado: 'ACEPTADA' | 'PENDIENTE' | 'INVALIDADA'
}

export interface Recorrido {
  versionBanco: string
  total: number
  items: ItemRecorrido[]
  invalidadas: string[]
  siguiente: string | null
  completo: boolean
}

export interface DimensionPerfil {
  dimension: string
  evaluable: boolean
  declarado: Record<string, string[]>
}

export interface ResumenPerfil {
  versionBanco: string
  dimensiones: DimensionPerfil[]
  aConfirmar: string[]
  orientaciones: string[]
}

export interface ExplicacionNexo {
  explicacion: string
  confirmar: string[]
  modelo: string
  versionBanco: string
}

export const MAX_TEXTO = 500

/** Contratos de riesgos/web/dto/PerfilOrganizacionalDtos.java (cuestionario PERSISTENTE). El estado y el historial no llevan respuestas. */
export interface EstadoPerfilOrg {
  disponible: boolean
  exigido: boolean
  finalizado: boolean
  versionVigente: number | null
  versionBancoVigente: string | null
  finalizadoAt: string | null
  hayBorrador: boolean
  versionBorrador: number | null
  versionBancoActual: string
  bancoDesactualizado: boolean
  versionConsentimientoActual: string
}

export interface MetaPerfilOrg {
  versionPerfil: number
  versionBanco: string
  estado: 'EN_CURSO' | 'FINALIZADO' | 'REEMPLAZADO'
  versionConsentimiento: string
  consentimientoAt: string | null
  creadoAt: string
  actualizadoAt: string
  finalizadoAt: string | null
  reemplazadoAt: string | null
  conContenido: boolean
}

export interface ContenidoPerfilOrg {
  meta: MetaPerfilOrg
  respuestas: { respuestas: RespuestasPerfil }
}
