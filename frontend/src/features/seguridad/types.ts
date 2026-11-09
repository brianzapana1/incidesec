/** Contrato de /api/seguridad/politica (GET: SEGURIDAD_LEER; PUT: SEGURIDAD_CONFIGURAR). */
export type UnidadRotacion = 'DIAS' | 'MESES' | 'ANIOS'

export interface PoliticaEditable {
  rotacionHabilitada: boolean
  rotacionIntervaloValor: number
  rotacionIntervaloUnidad: UnidadRotacion
  longitudMinima: number
  exigirMayusculas: boolean
  exigirMinusculas: boolean
  exigirNumeros: boolean
  exigirSimbolos: boolean
  bloquearReutilizacion: boolean
  historialCantidad: number
  mfaObligatorio: boolean
  totpPermitido: boolean
  correoOtpPermitido: boolean
  /** Solo se envia (true) con rotacion en DIAS < 30; si falta el servidor responde 409 CONFIRMACION_REQUERIDA. */
  confirmarRotacionCorta?: boolean
}

export interface Politica extends PoliticaEditable {
  rotacionActivadaAt: string | null
  personalizada: boolean
  metodosDisponibles: { totp: boolean; correo: boolean }
  usuariosActivos: number
  usuariosSinFechaDeCambio: number
  actualizadaAt: string | null
}

/** Cuerpo del PUT: campos editables + reautenticacion. La organizacion sale de la sesion, nunca de aqui. */
export interface ActualizarPolitica extends PoliticaEditable {
  passwordActual: string
}
