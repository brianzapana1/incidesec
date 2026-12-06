import { describe, expect, it } from 'vitest'
import type { RetenidoCorreo } from '../types'
import { claseTarjeta, estadoDeRetenido, faseDeRetenido } from './estadoCorreo'

const base = { senalId: 's', fuenteId: 'f', smtpQueueId: 'Q', fechaEvento: '2026-12-03T00:00:00Z' } as RetenidoCorreo
const r = (extra: Partial<RetenidoCorreo> = {}): RetenidoCorreo => ({ ...base, ...extra })

describe('estado visible del correo (solo datos del servidor)', () => {
  it('retenido liberable sin orden = RETENIDO', () => expect(estadoDeRetenido(r({ evaluacionVeredicto: 'RETENER_LIBERABLE', liberable: true }), null)).toEqual({ estado: 'RETENIDO', entregado: false }))
  it('sin datos de evaluacion tambien es RETENIDO (nunca se inventa otro estado)', () => expect(estadoDeRetenido(r(), null).estado).toBe('RETENIDO'))
  it('bloqueado y retenido no liberable = BLOQUEADO', () => {
    expect(estadoDeRetenido(r({ evaluacionVeredicto: 'BLOQUEAR', liberable: false }), null).estado).toBe('BLOQUEADO')
    expect(estadoDeRetenido(r({ evaluacionVeredicto: 'RETENER_NO_LIBERABLE', liberable: false }), null).estado).toBe('BLOQUEADO')
  })
  it('sin veredicto, categoria INCIERTO y liberable = INCIERTA_REVISION (no entrega sola)', () => expect(estadoDeRetenido(r({ evaluacionVeredicto: null, evaluacionCategoria: 'INCIERTO', liberable: true }), null).estado).toBe('INCIERTA_REVISION'))
  it('sin veredicto y no liberable = PENDIENTE_EVALUACION', () => expect(estadoDeRetenido(r({ evaluacionVeredicto: null, liberable: false }), null).estado).toBe('PENDIENTE_EVALUACION'))
  it('una solicitud sin aprobar es SOLICITUD_PENDIENTE y una orden aprobada es LIBERACION_AUTORIZADA, nunca liberado ni entregado', () => {
    expect(estadoDeRetenido(r(), 'PENDIENTE_APROBACION').estado).toBe('SOLICITUD_PENDIENTE')
    for (const f of ['ESPERANDO_GATEWAY', 'GATEWAY_SIN_RESPUESTA', 'EJECUTANDO'] as const) expect(estadoDeRetenido(r(), f)).toEqual({ estado: 'LIBERACION_AUTORIZADA', entregado: false })
  })
  it('liberado: entregado despues de liberar se distingue del liberado con entrega pendiente', () => {
    expect(estadoDeRetenido(r(), 'ENTREGADO')).toEqual({ estado: 'LIBERADO', entregado: true })
    for (const f of ['LIBERADO_SIN_ENTREGA', 'DIFERIDO'] as const) expect(estadoDeRetenido(r(), f)).toEqual({ estado: 'LIBERADO', entregado: false })
  })
  it('fallos de liberacion o de entrega = ERROR', () => {
    expect(estadoDeRetenido(r(), 'FALLIDA').estado).toBe('ERROR')
    expect(estadoDeRetenido(r(), 'ENTREGA_FALLIDA').estado).toBe('ERROR')
  })
  it('una solicitud rechazada, vencida o cancelada vuelve al estado de retencion', () => {
    for (const f of ['RECHAZADA', 'VENCIDA', 'CANCELADA'] as const) expect(estadoDeRetenido(r({ evaluacionVeredicto: 'RETENER_LIBERABLE', liberable: true }), f).estado).toBe('RETENIDO')
  })
  it('la fase se puede derivar de los campos del propio retenido (visor)', () => {
    expect(faseDeRetenido(r())).toBeNull()
    expect(faseDeRetenido(r({ ordenTipo: 'LIBERAR', ordenEstado: 'SOLICITADA' }))).toBe('PENDIENTE_APROBACION')
    expect(faseDeRetenido(r({ ordenTipo: 'LIBERAR', ordenEstado: 'APROBADA' }))).toBe('ESPERANDO_GATEWAY')
    expect(faseDeRetenido(r({ ordenTipo: 'LIBERAR', ordenEstado: 'EJECUTADA', entregaConfirmada: false }))).toBe('LIBERADO_SIN_ENTREGA')
    expect(faseDeRetenido(r({ ordenTipo: 'LIBERAR', ordenEstado: 'EJECUTADA', entregaConfirmada: true }))).toBe('ENTREGADO')
    expect(faseDeRetenido(r({ ordenTipo: 'RETENER', ordenEstado: 'EJECUTADA' }))).toBeNull()
  })
  it('cada estado tiene un fondo/borde distinto (liberado entregado y sin entregar no se confunden)', () => {
    const clases = [
      claseTarjeta({ estado: 'PENDIENTE_EVALUACION', entregado: false }), claseTarjeta({ estado: 'RETENIDO', entregado: false }), claseTarjeta({ estado: 'SOLICITUD_PENDIENTE', entregado: false }),
      claseTarjeta({ estado: 'LIBERACION_AUTORIZADA', entregado: false }), claseTarjeta({ estado: 'LIBERADO', entregado: false }), claseTarjeta({ estado: 'LIBERADO', entregado: true }),
      claseTarjeta({ estado: 'ENTREGADO', entregado: false }), claseTarjeta({ estado: 'BLOQUEADO', entregado: false }), claseTarjeta({ estado: 'ERROR', entregado: false }),
    ]
    expect(new Set(clases).size).toBe(clases.length)
  })
})
