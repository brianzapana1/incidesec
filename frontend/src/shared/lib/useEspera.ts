import { useEffect, useState } from 'react'
import { ApiError } from '@/shared/api/http'

/**
 * Cuenta regresiva del bloqueo 429: parte del Retry-After que envio el servidor (la autoridad) y baja cada segundo.
 * Devuelve los segundos restantes, o null si el fallo no es un 429 con Retry-After. Un fallo nuevo reinicia la cuenta.
 */
export function useEspera(fallo: unknown): number | null {
  const retry = fallo instanceof ApiError && fallo.status === 429 && fallo.retryAfter ? fallo.retryAfter : null
  const [estado, setEstado] = useState<{ fallo: unknown; restante: number } | null>(null)
  useEffect(() => {
    if (retry === null) return
    const fin = Date.now() + retry * 1000
    const id = setInterval(() => {
      const restante = Math.max(0, Math.ceil((fin - Date.now()) / 1000))
      setEstado({ fallo, restante })
      if (restante === 0) clearInterval(id)
    }, 1000)
    return () => clearInterval(id)
  }, [fallo, retry])
  if (retry === null) return null
  return estado !== null && estado.fallo === fallo ? estado.restante : retry
}
