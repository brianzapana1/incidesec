import { z } from 'zod'

// Los mensajes son CLAVES i18n (validation.*): el componente las traduce al renderizar, asi cambian al cambiar de idioma.
// Limites iguales a los del backend (LoginRequest): dominio <= 255, correo <= 320, password <= 128.
export const loginSchema = z.object({
  dominio: z.string().trim().min(1, 'validation.required').max(255, 'validation.tooLong').regex(/^[^\s@/]*$/, 'validation.domain'),
  correo: z.string().trim().min(1, 'validation.required').max(320, 'validation.tooLong').email('validation.email'),
  password: z.string().min(1, 'validation.required').max(128, 'validation.tooLong'),
})

export type LoginForm = z.infer<typeof loginSchema>

/** Codigo del segundo factor: 6 digitos (TOTP/correo) o de recuperacion XXXXX-XXXXX (solo TOTP). */
export const CODIGO_6 = /^\d{6}$/
export const CODIGO_RECUPERACION = /^[A-Za-z0-9]{5}-[A-Za-z0-9]{5}$/
