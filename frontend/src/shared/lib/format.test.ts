import { afterEach, describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { fechaHora } from './format'

afterEach(async () => { await i18n.changeLanguage('es') })

// America/La_Paz = UTC-4 todo el año: 04:00Z = 00:00 local
describe('fechaHora: 12 horas con AM/PM explicitos en America/La_Paz', () => {
  it('medianoche, mediodia y 23:59', async () => {
    await i18n.changeLanguage('es')
    expect(fechaHora('2026-12-07T04:00:00Z')).toBe('7 dic 2026, 12:00 AM')
    expect(fechaHora('2026-12-07T16:00:00Z')).toBe('7 dic 2026, 12:00 PM')
    expect(fechaHora('2026-12-08T03:59:00Z')).toBe('7 dic 2026, 11:59 PM')
  })
  it('convierte desde UTC y cambia de dia con la zona', async () => {
    await i18n.changeLanguage('es')
    expect(fechaHora('2026-12-07T20:52:00Z')).toBe('7 dic 2026, 04:52 PM')
    expect(fechaHora('2026-12-07T06:31:00Z')).toBe('7 dic 2026, 02:31 AM')
    expect(fechaHora('2026-12-07T01:00:00Z')).toBe('6 dic 2026, 09:00 PM') // en UTC ya es 7 dic
    expect(fechaHora('2026-12-06T04:44:00Z')).toBe('6 dic 2026, 12:44 AM')
  })
  it('en ingles tambien AM/PM y nunca 24 h; los segundos son opcionales', async () => {
    await i18n.changeLanguage('en')
    expect(fechaHora('2026-12-07T20:52:00Z')).toBe('Dec 7, 2026, 04:52 PM')
    expect(fechaHora('2026-12-07T20:52:09Z', true)).toBe('Dec 7, 2026, 04:52:09 PM')
    expect(fechaHora('2026-12-07T23:59:00Z')).not.toMatch(/\b(1[3-9]|2[0-3]):/)
  })
  it('una fecha invalida no rompe la pantalla', () => {
    expect(fechaHora('no-es-fecha')).toBe('—')
  })
})
