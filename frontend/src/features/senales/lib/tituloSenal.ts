import type { TFunction } from 'i18next'

const CORREO = /^Correo ([A-Z_]+) \((FILTRADO|ENTREGA)\)$/

/**
 * Titulo para personas. El servidor guarda «Correo ENTREGAR (FILTRADO)»: la accion es la decision TECNICA inicial del gateway, no una entrega fisica,
 * y «(ENTREGA)» es el evento de entrega al buzon. Solo se reescribe en pantalla (el dato guardado no cambia, forma parte de su huella); cualquier otro titulo pasa tal cual.
 */
export function tituloSenal(titulo: string, fuenteTipo: string, t: TFunction): string {
  if (fuenteTipo !== 'CORREO') return titulo
  const m = CORREO.exec(titulo)
  if (!m) return titulo
  const accion = t(`senales.mailTitle.actions.${m[1]}`, { defaultValue: m[1] })
  return t(m[2] === 'FILTRADO' ? 'senales.mailTitle.received' : 'senales.mailTitle.delivery', { action: accion })
}
