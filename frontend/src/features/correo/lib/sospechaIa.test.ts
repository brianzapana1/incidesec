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
  it('una categoria decidida o una clasificacion legitima NO se convierte en sospecha', () => {
    expect(sospechaDe('PHISHING', ['IA1_PHISHING'], 'PHISHING')).toBeNull()
    expect(sospechaDe('LEGITIMO', [], 'LEGITIMO')).toBeNull()
    expect(sospechaDe('INCIERTO', [], 'LEGITIMO')).toBeNull()
    expect(sospechaDe(null, undefined, undefined)).toBeNull()
  })
})
