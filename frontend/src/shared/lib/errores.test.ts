import i18n from 'i18next'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import { ApiError, NetworkError } from '@/shared/api/http'
import { siguientes, esFinal } from '@/features/incidents/utils/estados'
import { mensajeDeError } from './errores'

const t = i18n.t.bind(i18n)

describe('mensajeDeError', () => {
  it('usa el texto traducido del codigo, nunca el mensaje crudo del servidor', () => {
    const r = mensajeDeError(new ApiError(401, 'CREDENCIALES_INVALIDAS', 'texto interno', 'ref-1'), t)
    expect(r.texto).toBe('Organización, correo o contraseña incorrectos.')
    expect(r.referencia).toBe('ref-1')
  })
  it('429 sin Retry-After usa el mensaje generico', () => {
    expect(mensajeDeError(new ApiError(429, 'X', 'm'), t).texto).toContain('unos minutos')
  })
  it('codigo desconocido: 5xx -> error interno, 4xx -> inesperado', () => {
    expect(mensajeDeError(new ApiError(502, 'NUEVO', 'm'), t).texto).toContain('problema')
    expect(mensajeDeError(new ApiError(418, 'NUEVO', 'm'), t).texto).toContain('inesperado')
  })
  it('red caida', () => {
    expect(mensajeDeError(new NetworkError(), t).texto).toContain('No se pudo conectar')
  })
})

describe('transiciones de estado (espejo de la interfaz)', () => {
  it('replica la maquina de estados del backend', () => {
    expect(siguientes('NUEVO')).toEqual(['EN_REVISION', 'FALSO_POSITIVO'])
    expect(siguientes('EN_TRATAMIENTO')).toEqual(['CERRADO', 'EN_REVISION'])
    expect(siguientes('CERRADO')).toEqual(['EN_REVISION'])
    expect(esFinal('CERRADO') && esFinal('FALSO_POSITIVO') && !esFinal('NUEVO')).toBe(true)
  })
})
