import { z } from 'zod'

// Limites iguales a IncidenteDtos: titulo <= 250, descripcion <= 10000, detalle de accion <= 4000. Mensajes = claves i18n.
// PostgreSQL no admite U+0000: el backend lo rechaza con 400, aqui se evita el viaje.
const sinNul = (s: string) => !s.includes(String.fromCharCode(0))

export const incidenteSchema = z.object({
  titulo: z.string().trim().min(1, 'validation.required').max(250, 'validation.tooLong').refine(sinNul, 'validation.required'),
  descripcion: z.string().trim().min(1, 'validation.required').max(10000, 'validation.tooLong').refine(sinNul, 'validation.required'),
})
export type IncidenteForm = z.infer<typeof incidenteSchema>

export const accionSchema = z.object({
  detalle: z.string().trim().min(1, 'validation.required').max(4000, 'validation.tooLong').refine(sinNul, 'validation.required'),
})
export type AccionForm = z.infer<typeof accionSchema>

export const estadoSchema = z.object({
  estado: z.enum(['NUEVO', 'EN_REVISION', 'EN_TRATAMIENTO', 'CERRADO', 'FALSO_POSITIVO']),
  detalle: z.string().max(4000, 'validation.tooLong'),
})
export type EstadoForm = z.infer<typeof estadoSchema>
