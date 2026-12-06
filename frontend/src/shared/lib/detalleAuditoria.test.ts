import { beforeAll, describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { describirDetalle } from './detalleAuditoria'

const t = i18n.t.bind(i18n)
beforeAll(async () => { await i18n.changeLanguage('es') })

describe('describirDetalle', () => {
  it('traduce el motivo conocido sin inventar causas y conserva el resto como campos legibles', () => {
    const d = describirDetalle('{"motivo":"ESTADO:PENDIENTE_CONFIGURACION","cola":"0FXS6UZVWBI0V3FQHSAI"}', t)!
    expect(d.resumen).toBe('La conexión requiere completar su configuración.')
    expect(d.campos.map((c) => c.etiqueta)).toEqual(['Motivo', 'Cola SMTP'])
  })
  it('un motivo sin traduccion no genera resumen y los identificadores se abrevian', () => {
    const d = describirDetalle('{"motivo":"OTRO_CODIGO","incidenteId":"3f2b8f0e-1c4a-4d5e-9a7b-0123456789ab"}', t)!
    expect(d.resumen).toBeNull()
    expect(d.campos[1]).toMatchObject({ etiqueta: 'Incidente', valor: '3f2b8f0e…', completo: '3f2b8f0e-1c4a-4d5e-9a7b-0123456789ab' })
  })
  it('un detalle que no es un objeto JSON no se interpreta', () => {
    expect(describirDetalle('texto libre', t)).toBeNull()
    expect(describirDetalle('[1,2]', t)).toBeNull()
    expect(describirDetalle(null, t)).toBeNull()
  })
})
