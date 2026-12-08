import type { RetenidoCorreo } from '../types'

/** Etiqueta de sospecha que se muestra en lugar de «Incierto» cuando hay una causa concreta. Es una SOSPECHA de una clasificacion asistida, nunca una amenaza confirmada. */
export type Sospecha = 'INTERNO_NO_VERIFICABLE' | 'ADJUNTO' | 'AUTENTICACION' | 'POLITICA' | 'PHISHING' | 'SPAM' | 'MALWARE_INDICIO' | 'INDICADORES' | 'ABSTIENE'

/**
 * Dice la CONDICION REAL que produjo el tratamiento, tomada de los motivos que registro el motor. Prioridad: mensaje interno no verificable > adjunto peligroso > fallo de autenticacion >
 * retencion por politica > prediccion de IA 1 (solo con categoria persistida INCIERTO, que no se altera: es la representacion de V14/V15) > indicadores tecnicos > abstencion.
 */
export function sospechaDe(categoria: string | null | undefined, motivos: string[] | undefined, clasificacionIa: string | null | undefined): Sospecha | null {
  const m = motivos ?? []
  if (m.includes('INTERNO_NO_VERIFICABLE')) return 'INTERNO_NO_VERIFICABLE'
  // con una categoria decidida (LEGITIMO retenido por politica o DMARC, MALWARE_INDICIO por adjunto...) la fila muestra la categoria y la causa va en «Motivo de retencion»: aqui solo se sustituye «Incierto»
  if (categoria !== 'INCIERTO') return null
  if (m.includes('TECNICO_ADJUNTO_PELIGROSO')) return 'ADJUNTO'
  if (m.includes('DMARC_FAIL')) return 'AUTENTICACION'
  if (m.includes('POLITICA_RETENER') || m.some((x) => x.startsWith('POLITICA_IA_RETENER'))) return 'POLITICA'
  if (clasificacionIa === 'PHISHING' || clasificacionIa === 'SPAM' || clasificacionIa === 'MALWARE_INDICIO') return clasificacionIa
  if (m.includes('SOSPECHA_SOSPECHOSO') || m.includes('SOSPECHA_ALTA')) return 'INDICADORES'
  if (clasificacionIa === 'ABSTIENE' || m.includes('ABSTENCION')) return 'ABSTIENE'
  return null
}

export const sospechaDeRetenido = (r: RetenidoCorreo) => sospechaDe(r.evaluacionCategoria, r.evaluacionMotivos, r.evaluacionClasificacionIa)
