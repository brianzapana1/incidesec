import { z } from 'zod'

// Limites de EvaluarRequest: P e I 1..5, justificacion obligatoria <= 4000. Mensajes = claves i18n.
const sinNul = (s: string) => !s.includes(String.fromCharCode(0))
const escala = z.string().regex(/^[1-5]$/, 'validation.required')

export const evaluacionSchema = z.object({
  probabilidad: escala,
  impacto: escala,
  justificacion: z.string().trim().min(1, 'validation.required').max(4000, 'validation.tooLong').refine(sinNul, 'validation.required'),
})
export type EvaluacionForm = z.infer<typeof evaluacionSchema>
