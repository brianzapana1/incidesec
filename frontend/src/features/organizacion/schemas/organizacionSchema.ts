import { z } from 'zod'
import { COLOR_HEX } from '../lib/identidad'

// Mensajes = claves i18n. Limites iguales a OrganizacionDtos.java; la validacion real la repite el servidor.
export const configuracionSchema = z.object({
  // Misma regla que el servidor: sin caracteres de control, de formato (bidi, ancho cero) ni separadores de linea.
  nombreVisible: z.string().max(160, 'validation.tooLong').refine((v) => !/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/u.test(v), 'validation.nameChars').transform((v) => v.trim()),
  colorPrimario: z.string().trim().regex(COLOR_HEX, 'validation.colorHex'),
  colorSecundario: z.string().trim().regex(COLOR_HEX, 'validation.colorHex'),
  modoInterfaz: z.enum(['CLARO', 'OSCURO', 'SISTEMA']),
  idioma: z.string().regex(/^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})?$/),
  zonaHoraria: z.string().min(1).max(80),
})
export type ConfiguracionForm = z.infer<typeof configuracionSchema>
