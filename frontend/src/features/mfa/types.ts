/** Contratos de /api/auth/mfa/** con sesion (MfaController). Secretos y codigos de recuperacion NUNCA se guardan: viven en el estado del asistente. */
export interface Factor {
  id: string
  tipo: string
  /** PENDIENTE (sin confirmar) | ACTIVO. Los revocados no se listan. */
  estado: string
  creadoAt: string | null
  confirmadoAt: string | null
  ultimoUsoAt: string | null
}

export interface Metodos {
  totp: boolean
  correo: boolean
}

export interface Factores {
  mfaObligatorio: boolean
  /** Del despliegue (SMTP/clave configurados). */
  disponibles: Metodos
  /** De la politica de la organizacion. */
  permitidos: Metodos
  factores: Factor[]
  codigosRecuperacionDisponibles: number
}

export interface InscripcionTotp {
  factorId: string
  secreto: string
  otpauthUri: string
}

export interface InscripcionCorreo {
  factorId: string
  desafioId: string
  correoLocal?: boolean
}
