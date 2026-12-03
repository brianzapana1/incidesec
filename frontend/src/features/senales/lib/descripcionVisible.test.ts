import { describe, expect, it } from 'vitest'
import { descripcionVisible } from './descripcionVisible'
import { leerMotivoTecnico } from '../../correo/lib/motivoTecnico'

describe('textos del servidor de correo propio', () => {
  it('oculta solo las lineas Rspamd no informadas y conserva las informadas', () => {
    const d = 'Fase: FILTRADO\nAccion propuesta por Rspamd: no informada\nPuntuacion Rspamd: no informada\nSPF: no informado'
    expect(descripcionVisible(d)).toBe('Fase: FILTRADO\nSPF: no informado')
    expect(descripcionVisible('Accion propuesta por Rspamd: quarantine\nPuntuacion Rspamd: 9.5')).toContain('quarantine')
  })

  it('lee puntuacion e indicadores ISC del motivo tecnico sin inferir nada mas', () => {
    const m = leerMotivoTecnico('motor=incidesec-smtp/0.8.0-F8; procedencia=analisis propio ISC (no Rspamd); regla=retener-x; puntuacionIsc=2; indicadores=ISC_SIN_DATE,ISC_SIN_MESSAGE_ID')
    expect(m).toEqual({ puntuacionIsc: '2', indicadores: ['ISC_SIN_DATE', 'ISC_SIN_MESSAGE_ID'], regla: 'retener-x' })
    expect(leerMotivoTecnico(null)).toEqual({ puntuacionIsc: null, indicadores: [], regla: null })
    expect(leerMotivoTecnico('milter-hold').puntuacionIsc).toBeNull()
  })
})
