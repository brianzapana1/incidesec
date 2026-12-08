import i18n from 'i18next'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import { textoDeAviso } from './plantillas'

const t = i18n.t.bind(i18n)
const aviso = (subtipo: string, datos: Record<string, string>, equipo: string | null = null) => textoDeAviso({ subtipo, datos, equipo }, t)

describe('plantillas de avisos', () => {
  it('incidente automatico por autenticacion: titulo y descripcion con codigo y equipo reales', () => {
    const a = aviso('INCIDENTE_AUTOMATICO', { codigo: 'INC-000017', motivo: 'FALLOS_AUTENTICACION_REPETIDOS', equipo: 'windows-escritorio' })
    expect(a?.titulo).toBe('Múltiples intentos fallidos de inicio de sesión')
    expect(a?.detalle).toBe('Se detectaron intentos reiterados de autenticación fallida en el equipo supervisado «windows-escritorio». IncideSec generó automáticamente el incidente INC-000017 para su revisión.')
  })
  it('sin equipo o sin codigo no se inventa nada', () => {
    const a = aviso('INCIDENTE_AUTOMATICO', { motivo: 'FALLOS_AUTENTICACION_REPETIDOS' })
    expect(a?.detalle).toContain('en un equipo supervisado')
    expect(a?.detalle).toContain('generó automáticamente un incidente')
    expect(a?.detalle).not.toContain('INC-')
  })
  it('antivirus con y sin nombre de amenaza; otros incidentes de Wazuh', () => {
    expect(aviso('INCIDENTE_AUTOMATICO', { codigo: 'INC-000020', motivo: 'DEFENDER_DETECCION', amenaza: 'Virus:DOS/EICAR_Test_File', equipo: 'pc1' })?.detalle).toContain('«Virus:DOS/EICAR_Test_File»')
    expect(aviso('INCIDENTE_AUTOMATICO', { codigo: 'INC-000020', motivo: 'DEFENDER_DETECCION' })?.titulo).toBe('Detección del antivirus')
    expect(aviso('INCIDENTE_AUTOMATICO', { codigo: 'INC-000021', motivo: 'IA' })?.titulo).toBe('Incidente automático de Wazuh')
  })
  it('incidente registrado, asignado y liberacion decidida', () => {
    expect(aviso('INCIDENTE_REGISTRADO', { codigo: 'INC-000001' })?.detalle).toBe('Se registró el incidente INC-000001.')
    expect(aviso('INCIDENTE_ASIGNADO', { codigo: 'INC-000001' })?.detalle).toBe('Se te asignó el incidente INC-000001.')
    expect(aviso('LIBERACION_DECIDIDA', { aprobada: 'true' })?.titulo).toBe('Solicitud de liberación aprobada')
    expect(aviso('LIBERACION_DECIDIDA', { aprobada: 'false' })?.titulo).toBe('Solicitud de liberación rechazada')
  })
  it('correo retenido describe la sospecha sin afirmar una amenaza', () => {
    expect(aviso('CORREO_RETENIDO', { clasificacion: 'PHISHING' })?.detalle).toMatch(/sospecha de phishing.*No es una amenaza confirmada/)
    expect(aviso('CORREO_RETENIDO', { motivo: 'INTERNO_NO_VERIFICABLE' })?.detalle).toMatch(/no pudo verificarse/)
    expect(aviso('CORREO_RETENIDO', { clasificacion: 'LEGITIMO' })?.detalle).toBe('Un correo quedó retenido y requiere revisión.')
  })
  it('avisos anteriores (sin datos) y subtipos sin plantilla caen al texto generico', () => {
    expect(aviso('INCIDENTE_AUTOMATICO', {})).toBeNull()
    expect(aviso('SOLICITUD_LIBERACION', { codigo: 'x' })).toBeNull()
  })
})
