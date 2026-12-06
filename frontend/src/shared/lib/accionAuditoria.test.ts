import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { accionAuditoria } from './accionAuditoria'

const t = i18n.t.bind(i18n)

describe('accionAuditoria', () => {
  it('traduce los codigos del catalogo y humaniza los demas', async () => {
    await i18n.changeLanguage('es')
    expect(accionAuditoria('CORREO_EVALUACION_INCIERTA', t)).toMatch(/sin veredicto/i)
    expect(accionAuditoria('ALGO_NUEVO_SIN_CATALOGO', t)).toBe('Algo nuevo sin catalogo')
  })
  it('en ingles', async () => {
    await i18n.changeLanguage('en')
    expect(accionAuditoria('CORREO_LIBERACION_APROBADA', t)).toMatch(/approved/i)
    await i18n.changeLanguage('es')
  })
})
