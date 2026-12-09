import { describe, expect, it } from 'vitest'
import { correoEfectivo } from './correoEfectivo'

const base = { fuenteTipo: 'CORREO' as const, correoVeredicto: null, correoCategoria: null, correoGateway: null, correoClasificacionIa: null, correoMotivos: [] as string[] }

describe('correoEfectivo', () => {
  it('retencion preventiva por IA 1 aplicada: sospecha real y estado preventivo', () => {
    expect(correoEfectivo({ ...base, correoVeredicto: 'RETENER_LIBERABLE', correoCategoria: 'INCIERTO', correoGateway: 'APLICADO', correoClasificacionIa: 'PHISHING', correoMotivos: ['IA1_PHISHING_PILOTO'] }))
      .toEqual({ sospecha: 'PHISHING', estadoClave: 'senales.mailEffective.preventive' })
  })
  it('veredicto de retencion aun no aplicado NO se presenta como retenido', () => {
    expect(correoEfectivo({ ...base, correoVeredicto: 'RETENER_LIBERABLE', correoCategoria: 'INCIERTO', correoGateway: 'PENDIENTE', correoMotivos: [] })?.estadoClave).toBe('senales.mailEffective.pending')
  })
  it('retencion por politica, no liberable y entrega usan el veredicto existente', () => {
    expect(correoEfectivo({ ...base, correoVeredicto: 'RETENER_NO_LIBERABLE', correoCategoria: 'SPAM', correoGateway: 'APLICADO' })?.estadoClave).toBe('mail.eval.verdicts.RETENER_NO_LIBERABLE')
    expect(correoEfectivo({ ...base, correoVeredicto: 'ENTREGAR', correoCategoria: 'LEGITIMO', correoGateway: 'APLICADO', correoMotivos: ['ABSTENCION', 'ENTREGA_ABSTENCION_RIESGO_BAJO'] }))
      .toEqual({ sospecha: null, estadoClave: 'mail.eval.verdicts.ENTREGAR' })
  })
  it('sin evaluacion o de otro origen: null', () => {
    expect(correoEfectivo(base)).toBeNull()
    expect(correoEfectivo({ ...base, fuenteTipo: 'WAZUH' as never, correoVeredicto: 'ENTREGAR' })).toBeNull()
  })
})
