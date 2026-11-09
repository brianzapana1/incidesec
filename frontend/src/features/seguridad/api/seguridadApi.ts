import { peticion } from '@/shared/api/http'
import type { ActualizarPolitica, Politica } from '../types'

/** Solo /api/seguridad/politica (GET y PUT). */
export const seguridadApi = {
  politica: () => peticion<Politica>('/api/seguridad/politica'),
  actualizar: (d: ActualizarPolitica) => peticion<Politica>('/api/seguridad/politica', { metodo: 'PUT', cuerpo: d }),
}
