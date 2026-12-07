import i18n from '@/i18n'

/** Zona horaria del escenario (Bolivia, sin horario de verano). Solo cambia la PRESENTACION: la API y la base siguen en ISO-8601/UTC. */
export const ZONA_HORARIA = 'America/La_Paz'

/**
 * Fecha y hora con hora de 12 h y AM/PM explicitos («7 dic 2026, 04:52 PM» / «Dec 7, 2026, 04:52 PM»), segun el idioma activo; se llama durante el render, asi se
 * actualiza al cambiar ES <-> EN. `segundos` agrega «:SS» cuando la trazabilidad lo necesita. 00:00 = 12:00 AM; 12:00 = 12:00 PM. Una fecha invalida devuelve «—».
 */
export function fechaHora(iso: string, segundos = false): string {
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return '—'
  const lengua = i18n.language
  const fecha = new Intl.DateTimeFormat(lengua, { day: 'numeric', month: 'short', year: 'numeric', timeZone: ZONA_HORARIA }).format(d).replace(/\.(?=\s|$)/g, '')
  const partes = new Intl.DateTimeFormat(lengua, { hour: '2-digit', minute: '2-digit', ...(segundos ? { second: '2-digit' as const } : {}), hour12: true, timeZone: ZONA_HORARIA }).formatToParts(d)
  const de = (t: string) => partes.find((p) => p.type === t)?.value ?? ''
  const periodo = de('dayPeriod').replace(/[\s.]/g, '').toUpperCase() // «p. m.» -> «PM»
  const hora = `${de('hour')}:${de('minute')}${segundos ? `:${de('second')}` : ''} ${periodo}`
  return `${fecha}, ${hora}`
}
