import { z } from 'zod'

// Mensajes = claves i18n. Limites iguales a los de seguridad/web/dto/Dtos.java; la politica de contrasena
// (>= 15 caracteres, <= 72 bytes, sin claves obvias) la impone el servidor y se traduce desde PASSWORD_NO_VALIDA.
export const usuarioSchema = z.object({
  correo: z.string().trim().min(1, 'validation.required').max(320, 'validation.tooLong').email('validation.email'),
  nombre: z.string().trim().min(1, 'validation.required').max(160, 'validation.tooLong'),
  password: z.string().min(15, 'validation.passwordMin').max(128, 'validation.tooLong'),
})
export type UsuarioForm = z.infer<typeof usuarioSchema>

export const rolSchema = z.object({
  codigo: z.string().trim().regex(/^[A-Za-z][A-Za-z0-9_]{1,59}$/, 'validation.roleCode'),
  nombre: z.string().trim().min(1, 'validation.required').max(100, 'validation.tooLong'),
})
export type RolForm = z.infer<typeof rolSchema>

export const nombreRolSchema = rolSchema.pick({ nombre: true })
