import { describe, expect, it } from 'vitest'
import type { RetenidoCorreo } from '../types'
import { estadoDeRetenido } from './estadoCorreo'

const base = { senalId: 's', fuenteId: 'f', smtpQueueId: 'Q', fechaEvento: '2026-12-03T00:00:00Z' } as RetenidoCorreo
const r = (extra: Partial<RetenidoCorreo> = {}): RetenidoCorreo => ({ ...base, ...extra })

describe('estado visible del correo (solo datos del servidor)', () => {
  it('retenido liberable sin orden = RETENIDO', () => expect(estadoDeRetenido(r({ evaluacionVeredicto: 'RETENER_LIBERABLE', liberable: true }), null)).toEqual({ estado: 'RETENIDO', entregado: false }))
  it('sin datos de evaluacion tambien es RETENIDO (nunca se inventa otro estado)', () => expect(estadoDeRetenido(r(), null).estado).toBe('RETENIDO'))
  it('bloqueado y retenido no liberable = BLOQUEADO', () => {
    expect(estadoDeRetenido(r({ evaluacionVeredicto: 'BLOQUEAR', liberable: false }), null).estado).toBe('BLOQUEADO')
    expect(estadoDeRetenido(r({ evaluacionVeredicto: 'RETENER_NO_LIBERABLE', liberable: false }), null).estado).toBe('BLOQUEADO')
  })
  it('sin veredicto y no liberable = PENDIENTE_EVALUACION', () => expect(estadoDeRetenido(r({ evaluacionVeredicto: null, liberable: false }), null).estado).toBe('PENDIENTE_EVALUACION'))
  it('liberado: entregado despues de liberar se distingue del liberado con entrega pendiente', () => {
    expect(estadoDeRetenido(r(), 'ENTREGADO')).toEqual({ estado: 'LIBERADO', entregado: true })
    for (const f of ['ESPERANDO_GATEWAY', 'EJECUTANDO', 'LIBERADO_SIN_ENTREGA', 'DIFERIDO', 'GATEWAY_SIN_RESPUESTA'] as const) expect(estadoDeRetenido(r(), f)).toEqual({ estado: 'LIBERADO', entregado: false })
  })
  it('fallos de liberacion o de entrega = ERROR', () => {
    expect(estadoDeRetenido(r(), 'FALLIDA').estado).toBe('ERROR')
    expect(estadoDeRetenido(r(), 'ENTREGA_FALLIDA').estado).toBe('ERROR')
  })
  it('una solicitud pendiente o cancelada no cambia el estado de retencion', () => {
    for (const f of ['PENDIENTE_APROBACION', 'RECHAZADA', 'VENCIDA', 'CANCELADA'] as const) expect(estadoDeRetenido(r({ evaluacionVeredicto: 'RETENER_LIBERABLE', liberable: true }), f).estado).toBe('RETENIDO')
  })
})
