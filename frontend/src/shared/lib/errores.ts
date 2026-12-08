import type { TFunction } from 'i18next'
import { ApiError, NetworkError } from '@/shared/api/http'

/**
 * Convierte cualquier error en un mensaje comprensible y traducido. Se muestra el texto del recurso i18n (no el del
 * servidor, que esta en espanol) y, si existe, la referencia de correlacion para soporte. 429 usa Retry-After.
 */
/** 872 -> "14 min 32 s"; menos de un minuto -> "42 s". Solo da formato: el tiempo lo decide el servidor (Retry-After). */
export function formatearEspera(segundos: number): string {
  const s = Math.max(0, Math.ceil(segundos))
  return s < 60 ? `${s} s` : `${Math.floor(s / 60)} min ${s % 60} s`
}

export function mensajeDeError(e: unknown, t: TFunction, restante?: number): { texto: string; referencia?: string } {
  if (e instanceof NetworkError) return { texto: t('errors.network') }
  if (e instanceof ApiError) {
    if (e.status === 429) {
      const seg = restante ?? e.retryAfter
      return { texto: seg ? t('errors.tooManyAttempts', { time: formatearEspera(seg) }) : t('errors.tooManyAttemptsNoTime') }
    }
    const clave = `errors.${e.codigo}`
    const texto = t(clave, { defaultValue: '' }) || (e.status >= 500 ? t('errors.ERROR_INTERNO') : t('errors.unknown'))
    return { texto, referencia: e.correlacion }
  }
  return { texto: t('errors.unknown') }
}
