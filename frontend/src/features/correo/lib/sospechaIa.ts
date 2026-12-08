import type { RetenidoCorreo } from '../types'

/** Etiqueta de sospecha que se muestra en lugar de «Incierto» cuando hay una causa concreta. Es una SOSPECHA de una clasificacion asistida, nunca una amenaza confirmada. */
export type Sospecha = 'INTERNO_NO_VERIFICABLE' | 'POLITICA' | 'PHISHING' | 'SPAM' | 'MALWARE_INDICIO' | 'ABSTIENE'

/**
 * Prioridad: mensaje interno no verificable > retencion por politica > prediccion de IA 1 > abstencion. Solo aplica a categoria persistida INCIERTO (que no se altera: es la
 * representacion tecnica de V14/V15); una categoria decidida (PHISHING, SPAM, MALWARE_INDICIO con BLOQUEAR) se muestra como siempre.
 */
export function sospechaDe(categoria: string | null | undefined, motivos: string[] | undefined, clasificacionIa: string | null | undefined): Sospecha | null {
  const m = motivos ?? []
  if (m.includes('INTERNO_NO_VERIFICABLE')) return 'INTERNO_NO_VERIFICABLE'
  if (categoria !== 'INCIERTO') return null
  if (m.includes('POLITICA_RETENER')) return 'POLITICA'
  if (clasificacionIa === 'PHISHING' || clasificacionIa === 'SPAM' || clasificacionIa === 'MALWARE_INDICIO') return clasificacionIa
  if (clasificacionIa === 'ABSTIENE' || m.includes('ABSTENCION')) return 'ABSTIENE'
  return null
}

export const sospechaDeRetenido = (r: RetenidoCorreo) => sospechaDe(r.evaluacionCategoria, r.evaluacionMotivos, r.evaluacionClasificacionIa)
