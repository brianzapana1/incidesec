import type { Factores } from './types'

/** Un metodo se ofrece solo si el despliegue lo tiene disponible Y la politica de la organizacion lo permite. */
export const metodoOperativo = (d: Factores, m: 'totp' | 'correo') => d.disponibles[m] && d.permitidos[m]
