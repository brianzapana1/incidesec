import { describe, expect, it } from 'vitest'
import { PRIORIDAD_DEFECTO, condiciones, formularioVacio, generarCodigo, tieneCriterios } from './politicasModelo'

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

  it('politica asistida por IA: solo envia sospecha, remitentes y DMARC; ENTREGAR exige remitentes y fija NORMAL + DMARC PASS; no se mezcla con criterios del gateway', () => {
    const retener = { ...formularioVacio('RETENER'), usarIa: true, destinos: 'mayecy.com', simbolos: 'GTUBE', spf: 'FAIL', remitentes: 'Proveedor.bo' }
    expect(condiciones(retener)).toEqual({ sospechaIa: ['SOSPECHOSO', 'ALTA'], remitentes: ['@proveedor.bo'] }) // lo del gateway no viaja: la regla no se aplicaria a medias
    expect(condiciones({ ...retener, altos: false }).sospechaIa).toEqual(['SOSPECHOSO'])
    expect(tieneCriterios({ ...retener, sospechosos: false, altos: false })).toBe(false) // sin niveles retendria nada util
    const entregar = { ...formularioVacio('ENTREGAR'), usarIa: true }
    expect(tieneCriterios(entregar)).toBe(false) // sin remitentes abarcaria todo el correo
    expect(condiciones({ ...entregar, remitentes: 'socio.bo' })).toEqual({ sospechaIa: ['NORMAL'], remitentes: ['@socio.bo'], dmarc: ['PASS'] })
    // otras acciones ignoran la opcion
    expect(condiciones({ ...formularioVacio('RECHAZAR'), usarIa: true, spf: 'FAIL' })).toEqual({ spf: ['FAIL'] })
  })
})
