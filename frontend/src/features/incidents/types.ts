/** Contratos reales de Spring Boot (incidentes/web/dto/IncidenteDtos.java y seguridad Dtos.PaginaResponse). */

export type EstadoIncidente = 'NUEVO' | 'EN_REVISION' | 'EN_TRATAMIENTO' | 'CERRADO' | 'FALSO_POSITIVO'

export interface IncidenteResumen {
  id: string
  codigo: string
  titulo: string
  estado: EstadoIncidente
  responsableId: string | null
  abiertoAt: string
}

export interface Incidente {
  id: string
  codigo: string
  titulo: string
  descripcion: string
  categoriaId: string | null
  activoPrincipalId: string | null
  responsableId: string | null
  creadoPor: string
  estado: EstadoIncidente
  abiertoAt: string
  cerradoAt: string | null
}

export interface Accion {
  id: string
  actorId: string
  accion: string
  detalle: string | null
  estadoAnterior: string | null
  estadoNuevo: string | null
  creadaAt: string
}

export interface Pagina<T> {
  contenido: T[]
  pagina: number
  tamano: number
  total: number
}

export interface CrearIncidente {
  titulo: string
  descripcion: string
}
