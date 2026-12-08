import i18n from 'i18next'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import { textoMotivo } from './motivos'

const t = i18n.t.bind(i18n)

describe('textoMotivo', () => {
  it('motivo con parametro (politica de IA): interpola el codigo y no se rompe por el separador «:»', () => {
    expect(textoMotivo(t, 'mail.motives', 'POLITICA_IA_RETENER:retener-riesgo-x4oi')).toContain('«retener-riesgo-x4oi»')
    expect(textoMotivo(t, 'mail.eval.reasonNames', 'POLITICA_IA_RETENER:retener-riesgo-x4oi')).toBe('Política «retener-riesgo-x4oi» por sospecha técnica')
  })
  it('motivo simple y desconocido', () => {
    expect(textoMotivo(t, 'mail.motives', 'INTERNO_NO_VERIFICABLE')).toMatch(/no pudo verificarse/)
    expect(textoMotivo(t, 'mail.motives', 'CODIGO_NUEVO')).toBe('CODIGO_NUEVO')
  })
})
