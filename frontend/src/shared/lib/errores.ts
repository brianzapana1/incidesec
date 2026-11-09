import type { TFunction } from 'i18next'
import { ApiError, NetworkError } from '@/shared/api/http'

/**
 * Convierte cualquier error en un mensaje comprensible y traducido. Se muestra el texto del recurso i18n (no el del
 * servidor, que esta en espanol) y, si existe, la referencia de correlacion para soporte. 429 usa Retry-After.
 */
export function mensajeDeError(e: unknown, t: TFunction): { texto: string; referencia?: string } {
  if (e instanceof NetworkError) return { texto: t('errors.network') }
  if (e instanceof ApiError) {
    if (e.status === 429) {
      return { texto: e.retryAfter ? t('errors.tooManyAttempts', { seconds: e.retryAfter }) : t('errors.tooManyAttemptsNoTime') }
    }
    const clave = `errors.${e.codigo}`
    const texto = t(clave, { defaultValue: '' }) || (e.status >= 500 ? t('errors.ERROR_INTERNO') : t('errors.unknown'))
    return { texto, referencia: e.correlacion }
  }
  return { texto: t('errors.unknown') }
}
