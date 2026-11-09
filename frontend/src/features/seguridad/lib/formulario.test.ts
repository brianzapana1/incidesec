import { describe, expect, it } from 'vitest'
import { cuerpoDe, erroresDe, formDe, rotacionCorta } from './formulario'
import type { Politica } from '../types'

const base: Politica = {
  rotacionHabilitada: false, rotacionIntervaloValor: 90, rotacionIntervaloUnidad: 'DIAS', rotacionActivadaAt: null, longitudMinima: 15,
  exigirMayusculas: false, exigirMinusculas: false, exigirNumeros: false, exigirSimbolos: false, bloquearReutilizacion: false,
  historialCantidad: 5, mfaObligatorio: false, totpPermitido: false, correoOtpPermitido: false, personalizada: true,
  metodosDisponibles: { totp: false, correo: false }, usuariosActivos: 1, usuariosSinFechaDeCambio: 1, actualizadaAt: null,
}

const con = (c: Partial<ReturnType<typeof formDe>>) => ({ ...formDe(base), ...c })

describe('formulario de politica', () => {
  it('exige longitud minima de 15 a 128', () => {
    expect(erroresDe(con({ longitudMinima: '14' })).longitudMinima).toBe('security.errLength')
    expect(erroresDe(con({ longitudMinima: '15' })).longitudMinima).toBeUndefined()
    expect(erroresDe(con({ longitudMinima: '129' })).longitudMinima).toBe('security.errLength')
  })

  it.each([
    ['DIAS', '6', false], ['DIAS', '7', true], ['DIAS', '1095', true], ['DIAS', '1096', false],
    ['MESES', '0', false], ['MESES', '1', true], ['MESES', '36', true], ['MESES', '37', false],
    ['ANIOS', '0', false], ['ANIOS', '1', true], ['ANIOS', '3', true], ['ANIOS', '4', false],
  ] as const)('limites del intervalo: %s %s -> valido=%s', (unidad, valor, ok) => {
    const e = erroresDe(con({ rotacionHabilitada: true, rotacionIntervaloUnidad: unidad, rotacionIntervaloValor: valor, confirmarRotacionCorta: true }))
    expect(e.rotacionIntervaloValor).toBe(ok ? undefined : `security.errInterval.${unidad}`)
  })

  it('con rotacion apagada no valida el intervalo', () => {
    expect(erroresDe(con({ rotacionHabilitada: false, rotacionIntervaloValor: '1' })).rotacionIntervaloValor).toBeUndefined()
  })

  it('rotacion corta (DIAS < 30) exige confirmacion y solo entonces envia confirmarRotacionCorta', () => {
    const f = con({ rotacionHabilitada: true, rotacionIntervaloUnidad: 'DIAS', rotacionIntervaloValor: '29' })
    expect(rotacionCorta(f)).toBe(true)
    expect(erroresDe(f).rotacionConfirmacion).toBe('security.shortRotationRequired')
    expect(cuerpoDe(f, base.metodosDisponibles).confirmarRotacionCorta).toBeUndefined()
    const c = { ...f, confirmarRotacionCorta: true }
    expect(erroresDe(c).rotacionConfirmacion).toBeUndefined()
    expect(cuerpoDe(c, base.metodosDisponibles).confirmarRotacionCorta).toBe(true)
    expect(rotacionCorta({ ...c, rotacionIntervaloValor: '30' })).toBe(false)
    expect(cuerpoDe({ ...c, rotacionIntervaloValor: '30' }, base.metodosDisponibles).confirmarRotacionCorta).toBeUndefined()
    expect(rotacionCorta({ ...c, rotacionIntervaloUnidad: 'MESES', rotacionIntervaloValor: '1' })).toBe(false)
  })

  it('conserva historialCantidad del servidor al enviar (no lo pisa con 3)', () => {
    expect(cuerpoDe(formDe(base), base.metodosDisponibles).historialCantidad).toBe(5)
  })
})
