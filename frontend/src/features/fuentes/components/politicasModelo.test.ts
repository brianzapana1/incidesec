import { describe, expect, it } from 'vitest'
import { PRIORIDAD_DEFECTO, condiciones, formularioVacio, generarCodigo } from './politicasModelo'

const CODIGO = /^[A-Za-z0-9][A-Za-z0-9_.-]{0,79}$/ // mismo patron que PoliticaCorreoValidador.CODIGO

describe('modelo del asistente de politicas', () => {
  it('genera codigos validos, legibles y distintos de los existentes', () => {
    const f = { ...formularioVacio('RECHAZAR'), remitentes: 'Spam.Example, otro@x.com' }
    const c = generarCodigo(f, [], () => 0.5)
    expect(c).toMatch(CODIGO)
    expect(c).toMatch(/^bloquear-spam-example-[a-z0-9]{4}$/)
    const repetido = generarCodigo(f, [c], (() => { let n = 0; return () => (n++ === 0 ? 0.5 : 0.25) })())
    expect(repetido).not.toBe(c)
    expect(generarCodigo({ ...formularioVacio('RETENER'), remitentes: 'x'.repeat(200) + '.com' }, [])).toMatch(CODIGO)
    expect(generarCodigo(formularioVacio('ADVERTIR'), [])).toMatch(/^advertir-riesgo-/)
  })

  it('las prioridades por defecto ponen las excepciones primero y respetan el rango del servidor', () => {
    expect(PRIORIDAD_DEFECTO.ENTREGAR).toBeLessThan(PRIORIDAD_DEFECTO.RECHAZAR)
    expect(PRIORIDAD_DEFECTO.RECHAZAR).toBeLessThan(PRIORIDAD_DEFECTO.RETENER)
    expect(PRIORIDAD_DEFECTO.RETENER).toBeLessThan(PRIORIDAD_DEFECTO.ADVERTIR)
    for (const v of Object.values(PRIORIDAD_DEFECTO)) expect(v).toBeGreaterThanOrEqual(1)
  })

  it('normaliza remitentes y dominios y solo envia lo rellenado; permitir por remitente fuerza DMARC PASS', () => {
    const f = { ...formularioVacio('ENTREGAR'), remitentes: 'Empresa.com, Socio@Empresa.com', destinos: '@Mayecy.com', dmarc: 'FAIL' }
    expect(condiciones(f)).toEqual({ remitentes: ['@empresa.com', 'socio@empresa.com'], dominiosDestino: ['mayecy.com'], dmarc: ['PASS'] })
    expect(condiciones(formularioVacio())).toEqual({})
    expect(condiciones({ ...formularioVacio(), spf: 'FAIL', puntuacion: '5.5' })).toEqual({ spf: ['FAIL'], puntuacionMinima: 5.5 })
  })
})
