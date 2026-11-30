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
