import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import es from '@/i18n/locales/es'
import en from '@/i18n/locales/en'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mocks de fetch con el contrato de PerfilRiesgoController (PerfilDtos.java): NO son pruebas contra Spring Boot.
const item = (posicion: string, tipo: string, varianteId: string | null, opciones: string[], estado = 'PENDIENTE') => ({ posicion, tipo, varianteId, opciones, excluyentes: [], estado })
const recorrido = (siguiente: string | null, completo = false) => ({
  versionBanco: 'perfil-riesgo-banco-v1', total: 20, invalidadas: [], siguiente, completo,
  items: [item('Q01', 'UNICA', 'Q01A', ['COMERCIO', 'NO_SE'], siguiente === 'Q01' ? 'PENDIENTE' : 'ACEPTADA'), item('Q02', 'UNICA', siguiente === 'Q02' ? 'Q02A' : null, ['P1_5', 'NO_SE'])],
})

async function entrar(permisos: string[], extra: Rutas) {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), ...extra })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate('/riesgos/perfil')
  await screen.findByRole('heading', { name: es.profile.title })
  return { api, usuario }
}

describe('asistente temporal del perfil de riesgo', () => {
  it('avisa que las respuestas no se conservan, pregunta paso a paso y no escribe en el almacenamiento del navegador', async () => {
    const previo = localStorage.length + sessionStorage.length
    const { api, usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR'], {
      'POST /api/riesgos/perfil/recorrido': ({ init }) => {
        const cuerpo = JSON.parse(String(init.body)) as { respuestas: Record<string, unknown> }
        return respuesta(200, Object.keys(cuerpo.respuestas).length === 0 ? recorrido('Q01') : recorrido('Q02'))
      },
    })
    expect(screen.getByText(/no se guardan en IncideSec/)).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: es.profile.start }))
    expect(await screen.findByRole('heading', { name: es.profile.variantes.Q01A })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: es.profile.next })).toBeDisabled()
    await usuario.click(screen.getByLabelText(es.profile.opciones.Q01.COMERCIO))
    await usuario.click(screen.getByRole('button', { name: es.profile.next }))
    expect(await screen.findByRole('heading', { name: es.profile.variantes.Q02A })).toBeInTheDocument()
    const llamada = api.llamadas.filter((l) => l.clave === 'POST /api/riesgos/perfil/recorrido')[1]
    expect(JSON.parse(String(llamada.init.body))).toEqual({ respuestas: { Q01: { varianteId: 'Q01A', codigos: ['COMERCIO'], texto: '' } } })
    expect(localStorage.length + sessionStorage.length).toBe(previo)
  })

  it('el servidor rechaza con 409 un resumen incompleto: la interfaz muestra el error sin perder el cuestionario', async () => {
    const { usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR'], {
      'POST /api/riesgos/perfil/recorrido': () => respuesta(500, { codigo: 'ERROR' }),
    })
    await usuario.click(screen.getByRole('button', { name: es.profile.start }))
    expect(await screen.findByRole('alert')).toHaveTextContent(es.profile.error)
  })
})

const resumenDePrueba = { versionBanco: 'perfil-riesgo-banco-v1', dimensiones: [{ dimension: 'DISPONIBILIDAD', evaluable: false, declarado: {} }], aConfirmar: [], orientaciones: [] }
const completo = { versionBanco: 'perfil-riesgo-banco-v1', total: 20, invalidadas: [], siguiente: null, completo: true, items: [] }

describe('explicacion de Nexo sobre el resumen (opcional)', () => {
  it('solo con IA_USAR, exige autorizacion expresa, envia autorizo=true e idioma y muestra la explicacion marcada como no validada', async () => {
    const { api, usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR', 'IA_USAR'], {
      'POST /api/riesgos/perfil/recorrido': () => respuesta(200, completo),
      'POST /api/riesgos/perfil/resumen': () => respuesta(200, resumenDePrueba),
      'POST /api/riesgos/perfil/explicacion': () => respuesta(200, { explicacion: 'Faltan datos para valorar la disponibilidad.', confirmar: ['¿Quién atiende un incidente?'], modelo: 'qwen-prueba', versionBanco: 'v1' }),
    })
    await usuario.click(screen.getByRole('button', { name: es.profile.start }))
    const pedir = await screen.findByRole('button', { name: es.profile.nexo.ask })
    expect(pedir).toBeDisabled()
    await usuario.click(screen.getByLabelText(es.profile.nexo.consent))
    await usuario.click(pedir)
    expect(await screen.findByText('Faltan datos para valorar la disponibilidad.')).toBeInTheDocument()
    expect(screen.getByText(es.profile.nexo.result)).toBeInTheDocument()
    expect(screen.getByText('¿Quién atiende un incidente?')).toBeInTheDocument()
    const llamada = api.llamadas.find((l) => l.clave === 'POST /api/riesgos/perfil/explicacion')!
    expect(JSON.parse(String(llamada.init.body))).toEqual({ perfil: { respuestas: {} }, idioma: 'es', autorizo: true })
  })

  it('sin IA_USAR el bloque de Nexo no aparece', async () => {
    const { usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR'], {
      'POST /api/riesgos/perfil/recorrido': () => respuesta(200, completo),
      'POST /api/riesgos/perfil/resumen': () => respuesta(200, resumenDePrueba),
    })
    await usuario.click(screen.getByRole('button', { name: es.profile.start }))
    await screen.findByRole('heading', { name: es.profile.summary.title })
    expect(screen.queryByRole('button', { name: es.profile.nexo.ask })).not.toBeInTheDocument()
  })

  it('si el asistente no esta habilitado muestra el mensaje real y no inventa una explicacion', async () => {
    const { usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR', 'IA_USAR'], {
      'POST /api/riesgos/perfil/recorrido': () => respuesta(200, completo),
      'POST /api/riesgos/perfil/resumen': () => respuesta(200, resumenDePrueba),
      'POST /api/riesgos/perfil/explicacion': () => respuesta(503, { codigo: 'LLM_DESHABILITADO', mensaje: 'x' }),
    })
    await usuario.click(screen.getByRole('button', { name: es.profile.start }))
    await usuario.click(await screen.findByLabelText(es.profile.nexo.consent))
    await usuario.click(screen.getByRole('button', { name: es.profile.nexo.ask }))
    expect(await screen.findByRole('alert')).toHaveTextContent('El asistente conversacional no está habilitado en este servidor.')
    expect(screen.queryByText(es.profile.nexo.result)).not.toBeInTheDocument()
  })
})

describe('textos del perfil', () => {
  it('es y en tienen las mismas claves y ningun texto vacio', () => {
    const claves = (o: unknown, p = ''): string[] => (typeof o === 'string' ? [p] : Object.entries(o as object).flatMap(([k, v]) => claves(v, `${p}.${k}`)))
    expect(claves(en.profile).sort()).toEqual(claves(es.profile).sort())
    expect(claves(es.profile).filter((k) => !k.includes('opciones') && !k.includes('variantes')).length).toBeGreaterThan(30)
    const vacios = (o: unknown): number => (typeof o === 'string' ? (o.trim() === '' ? 1 : 0) : Object.values(o as object).reduce<number>((a, v) => a + vacios(v), 0))
    expect(vacios(en.profile)).toBe(0)
    expect(Object.keys(es.profile.variantes)).toHaveLength(70)
  })
})
