import { describe, expect, it } from 'vitest'
import { cuerpoDe, formDe } from './formulario'
import type { Politica } from '../types'

const base: Politica = {
  rotacionHabilitada: false, rotacionIntervaloValor: 90, rotacionIntervaloUnidad: 'DIAS', rotacionActivadaAt: null, longitudMinima: 12,
  exigirMayusculas: false, exigirMinusculas: false, exigirNumeros: false, exigirSimbolos: false, bloquearReutilizacion: false,
  historialCantidad: 5, mfaObligatorio: false, totpPermitido: false, correoOtpPermitido: false, personalizada: true,
  metodosDisponibles: { totp: false, correo: false }, usuariosActivos: 1, usuariosSinFechaDeCambio: 1, actualizadaAt: null,
}

describe('formulario de politica', () => {
  it('conserva historialCantidad del servidor al enviar (no lo pisa con 3)', () => {
    expect(cuerpoDe(formDe(base), base.metodosDisponibles).historialCantidad).toBe(5)
  })
})
