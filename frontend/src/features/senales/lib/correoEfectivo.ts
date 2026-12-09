import { sospechaDe, type Sospecha } from '../../correo/lib/sospechaIa'
import type { SenalResumen } from '../types'

export interface CorreoEfectivo {
  /** Causa concreta (sospecha de IA 1, adjunto, autenticacion, politica...) o null. Es una sospecha, no una amenaza confirmada. */
  sospecha: Sospecha | null
  /** Clave i18n del estado operativo: lo que el motor decidio DESPUES de la decision tecnica inicial y si el gateway ya lo aplico. */
  estadoClave: string
}

/** Estado EFECTIVO de una senal de correo. No cambia el estado de revision de la senal (Pendiente puede convivir con un correo ya retenido). null si no hay evaluacion decidida. */
export function correoEfectivo(s: Pick<SenalResumen, 'fuenteTipo' | 'correoVeredicto' | 'correoCategoria' | 'correoGateway' | 'correoClasificacionIa' | 'correoMotivos'>): CorreoEfectivo | null {
  if (s.fuenteTipo !== 'CORREO' || !s.correoVeredicto) return null
  const motivos = s.correoMotivos ?? []
  const sospecha = sospechaDe(s.correoCategoria, motivos, s.correoClasificacionIa)
  const retiene = s.correoVeredicto.startsWith('RETENER') || s.correoVeredicto === 'BLOQUEAR'
  if (retiene && s.correoGateway !== 'APLICADO') return { sospecha, estadoClave: 'senales.mailEffective.pending' } // veredicto aun no aplicado: NO es una retencion fisica
  if (s.correoVeredicto === 'RETENER_LIBERABLE' && motivos.some((m) => m === 'IA1_PHISHING_PILOTO' || m === 'IA1_SPAM_PILOTO')) return { sospecha, estadoClave: 'senales.mailEffective.preventive' }
  return { sospecha, estadoClave: `mail.eval.verdicts.${s.correoVeredicto}` }
}
