import type { TFunction } from 'i18next'

export interface CampoAuditoria {
  etiqueta: string
  valor: string
  /** Valor completo cuando se abrevia (identificadores). */
  completo?: string
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
/** i18next usa ":" y "." como separadores: un codigo como ESTADO:X se consulta con "__". */
const clave = (c: string) => c.replace(/:/g, '__').replace(/[^A-Za-z0-9_]/g, '_').slice(0, 80)
const humanizar = (c: string) => {
  const t = c.toLowerCase().replace(/[_:]/g, ' ').trim()
  return t.charAt(0).toUpperCase() + t.slice(1)
}

/**
 * Detalle de un evento de auditoria en lenguaje comprensible. El JSON original NO se descarta: la pantalla lo conserva aparte («Datos originales»).
 * Solo traduce lo que el registro contiene: una clave o un codigo sin traduccion se muestra humanizado y literal, sin inferir una causa que el registro no trae.
 * Devuelve null si el detalle no es un objeto JSON (se muestra tal cual).
 */
export function describirDetalle(detalle: string | null, t: TFunction): { resumen: string | null; campos: CampoAuditoria[] } | null {
  if (!detalle) return null
  let o: unknown
  try {
    o = JSON.parse(detalle)
  } catch {
    return null
  }
  if (!o || typeof o !== 'object' || Array.isArray(o)) return null
  const campos: CampoAuditoria[] = []
  let resumen: string | null = null
  for (const [k, v] of Object.entries(o as Record<string, unknown>)) {
    if (v === null || v === undefined || typeof v === 'object') continue
    const txt = String(v)
    if (k === 'motivo') {
      const traducido = t(`admin.audit.motivos.${clave(txt)}`, { defaultValue: '' })
      if (traducido) resumen = traducido
    }
    const etiqueta = t(`admin.audit.fields.${clave(k)}`, { defaultValue: humanizar(k) })
    if (UUID.test(txt)) campos.push({ etiqueta, valor: `${txt.slice(0, 8)}…`, completo: txt })
    else campos.push({ etiqueta, valor: t(`admin.audit.values.${clave(txt)}`, { defaultValue: txt.length > 120 ? `${txt.slice(0, 120)}…` : txt }) })
  }
  return { resumen, campos }
}
