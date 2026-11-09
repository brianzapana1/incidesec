/** Contratos reales de EvidenciaDtos.java. Nunca incluyen la ruta privada ni organizacionId. */

export type EstadoEvidencia = 'VIGENTE' | 'RETENIDA' | 'ARCHIVADA'

export interface Evidencia {
  id: string
  incidenteId: string
  nombreOriginal: string
  mime: string | null
  tamanoBytes: number
  sha256: string
  estado: EstadoEvidencia
  subidaPor: string
  /** null si la cuenta ya no esta disponible. */
  subidaPorNombre: string | null
  creadaAt: string
  retencionHasta: string | null
}
