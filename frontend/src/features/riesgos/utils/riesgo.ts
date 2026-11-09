import type { TFunction } from 'i18next'
import { ApiError } from '@/shared/api/http'
import { mensajeDeError } from '@/shared/lib/errores'

/** Codigos propios del modulo (risk.errors.*) primero; si no, el catalogo general. */
export function mensajeRiesgo(e: unknown, t: TFunction): { texto: string; referencia?: string } {
  if (e instanceof ApiError) {
    const propio = t(`risk.errors.${e.codigo}`, { defaultValue: '' })
    if (propio) return { texto: propio, referencia: e.correlacion }
  }
  return mensajeDeError(e, t)
}

export const sinModelo = (e: unknown) => e instanceof ApiError && e.codigo === 'MODELO_NO_CONFIGURADO'

export interface Criterio {
  valor: string
  texto: string
}

const aTexto = (v: unknown): string => {
  if (typeof v === 'string') return v
  if (typeof v === 'number' || typeof v === 'boolean') return String(v)
  if (Array.isArray(v)) return v.map(aTexto).filter(Boolean).join(' — ')
  if (v && typeof v === 'object') return Object.values(v).map(aTexto).filter(Boolean).join(' — ')
  return ''
}

/** Convierte el JSON libre de criterios (lista u objeto) en pares valor/texto. Solo texto: React lo escapa. */
export function criterios(json: unknown): Criterio[] {
  if (Array.isArray(json)) return json.map((v, i) => ({ valor: String(i + 1), texto: aTexto(v) })).filter((c) => c.texto)
  if (json && typeof json === 'object') return Object.entries(json).map(([k, v]) => ({ valor: k, texto: aTexto(v) })).filter((c) => c.texto)
  const texto = aTexto(json)
  return texto ? [{ valor: '', texto }] : []
}
