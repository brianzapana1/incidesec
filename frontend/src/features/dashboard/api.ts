import { peticion } from '@/shared/api/http'
import type { CodigoPeriodo, Resumen } from './types'

/** Unico endpoint: GET /api/dashboard/resumen (DashboardController). La organizacion sale de la sesion en el servidor. */
export const dashboardApi = {
  resumen: (periodo: CodigoPeriodo, desde?: string, hasta?: string) =>
    peticion<Resumen>('/api/dashboard/resumen', { query: periodo === 'PERSONALIZADO' ? { periodo, desde, hasta } : { periodo } }),
}
