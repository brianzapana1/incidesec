import type { TFunction } from 'i18next'

/**
 * Motivos del motor con parametro (POLITICA_IA_RETENER:<codigo>, POLITICA_IA_ENTREGAR:<codigo>): i18next trata ':' como separador de espacio de nombres, asi que se separa
 * el codigo y se interpola; el resto se traduce por su clave (con el propio codigo como respaldo).
 */
export function textoMotivo(t: TFunction, prefijo: string, motivo: string): string {
  const i = motivo.indexOf(':')
  if (i > 0) return t(`${prefijo}.${motivo.slice(0, i)}`, { defaultValue: motivo, codigo: motivo.slice(i + 1) })
  return t(`${prefijo}.${motivo}`, { defaultValue: motivo })
}
