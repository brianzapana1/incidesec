import { describe, expect, it } from 'vitest'
import { sospechaDe } from './sospechaIa'

describe('sospechaDe', () => {
  it('categoria INCIERTO con prediccion de IA 1: muestra la sospecha concreta', () => {
    expect(sospechaDe('INCIERTO', ['IA1_PHISHING_PILOTO'], 'PHISHING')).toBe('PHISHING')
    expect(sospechaDe('INCIERTO', ['IA1_SPAM_PILOTO'], 'SPAM')).toBe('SPAM')
    expect(sospechaDe('INCIERTO', [], 'MALWARE_INDICIO')).toBe('MALWARE_INDICIO')
  })
  it('abstencion y politica', () => {
    expect(sospechaDe('INCIERTO', ['ABSTENCION'], 'ABSTIENE')).toBe('ABSTIENE')
    expect(sospechaDe('INCIERTO', ['ABSTENCION'], null)).toBe('ABSTIENE')
    expect(sospechaDe('INCIERTO', ['ABSTENCION', 'POLITICA_RETENER'], 'ABSTIENE')).toBe('POLITICA')
  })
  it('mensaje interno no verificable tiene prioridad aunque la categoria sea INCIERTO', () => {
    expect(sospechaDe('INCIERTO', ['INTERNO_NO_VERIFICABLE'], null)).toBe('INTERNO_NO_VERIFICABLE')
  })
  it('condicion tecnica real: adjunto peligroso, fallo de autenticacion, indicadores tecnicos y politica', () => {
    expect(sospechaDe('INCIERTO', ['TECNICO_ADJUNTO_PELIGROSO'], null)).toBe('ADJUNTO')
    expect(sospechaDe('INCIERTO', ['DMARC_FAIL'], 'ABSTIENE')).toBe('AUTENTICACION')
    expect(sospechaDe('LEGITIMO', ['DMARC_FAIL'], 'LEGITIMO')).toBeNull() // categoria decidida: se muestra la categoria y la causa va en el motivo
    expect(sospechaDe('MALWARE_INDICIO', ['TECNICO_ADJUNTO_PELIGROSO'], null)).toBeNull()
    expect(sospechaDe('INCIERTO', ['ABSTENCION', 'SOSPECHA_SOSPECHOSO'], 'ABSTIENE')).toBe('INDICADORES')
    expect(sospechaDe('INCIERTO', ['ABSTENCION', 'SOSPECHA_ALTA'], null)).toBe('INDICADORES')
    expect(sospechaDe('INCIERTO', ['POLITICA_IA_RETENER:retener-riesgo-x4oi'], 'ABSTIENE')).toBe('POLITICA')
    expect(sospechaDe('LEGITIMO', ['POLITICA_RETENER'], 'LEGITIMO')).toBeNull()
    expect(sospechaDe('INCIERTO', ['IA1_PHISHING_PILOTO', 'SOSPECHA_ALTA'], 'PHISHING')).toBe('PHISHING') // la sospecha de IA 1 precede a los indicadores
  })

  it('una categoria decidida o una clasificacion legitima NO se convierte en sospecha', () => {
    expect(sospechaDe('PHISHING', ['IA1_PHISHING'], 'PHISHING')).toBeNull()
    expect(sospechaDe('LEGITIMO', [], 'LEGITIMO')).toBeNull()
    expect(sospechaDe('INCIERTO', [], 'LEGITIMO')).toBeNull()
    expect(sospechaDe(null, undefined, undefined)).toBeNull()
  })
})
