import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mocks de fetch con el contrato real de ChatController: NO es una prueba contra Spring Boot ni contra un modelo de lenguaje.
const USAR = ['INCIDENTES_LEER', 'IA_USAR']
const estadoOk = { habilitado: true, modelo: 'qwen2.5:7b-instruct', local: true, maxCaracteresPregunta: 2000, retencionDias: 90 }
const conv = { id: 'c-1', titulo: 'Pendientes', estado: 'ACTIVA', incidenteId: null, creadaAt: '2026-11-11T10:00:00Z', actualizadaAt: '2026-11-11T10:00:00Z' }
const pregunta = { id: 'm-1', rol: 'USUARIO', contenido: '¿Qué tengo pendiente?', referencias: [], oculto: false, creadaAt: '2026-11-11T10:01:00Z' }
const respuestaTexto = 'Hechos registrados: [INC-000001] sigue abierto. <img src=x onerror=alert(1)>'
const respuestaMsg = { id: 'm-2', rol: 'ASISTENTE', contenido: respuestaTexto, referencias: [{ tipo: 'incidente', id: 'i-1', codigo: 'INC-000001' }],
  oculto: false, creadaAt: '2026-11-11T10:01:05Z' }

function entrar(permisos: string[], rutas: Rutas, ruta = '/asistente?c=c-1') {
  const api = simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), 'GET /api/ia/chat/estado': () => respuesta(200, estadoOk),
    'GET /api/ia/conversaciones': () => respuesta(200, [conv]), ...rutas }, { conSesion: true })
  return { api, montaje: montar(ruta), usuario: userEvent.setup() }
}

describe('asistente conversacional (LLM + RAG)', () => {
  it('sin IA_USAR no aparece en el menu y la ruta queda protegida', async () => {
    const { montaje } = entrar(['INCIDENTES_LEER'], {})
    await montaje
    expect(screen.queryByRole('link', { name: 'Asistente' })).not.toBeInTheDocument()
    expect(await screen.findByText(/No tiene acceso/)).toBeInTheDocument()
  })

  it('sin modelo configurado lo dice y no permite preguntar', async () => {
    const { montaje } = entrar(USAR, { 'GET /api/ia/chat/estado': () => respuesta(200, { ...estadoOk, habilitado: false, modelo: null }),
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, []) })
    await montaje
    expect(await screen.findByText(/no hay un modelo de lenguaje configurado/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Nueva conversación' })).toBeDisabled()
    expect(screen.getByLabelText('Su pregunta')).toBeDisabled()
  })

  it('pregunta, muestra la respuesta como texto plano, el modelo y la referencia al incidente', async () => {
    let enviados = false
    const { api, montaje, usuario } = entrar(USAR, {
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, enviados ? [pregunta, respuestaMsg] : []),
      'POST /api/ia/conversaciones/c-1/mensajes': () => {
        enviados = true
        return respuesta(201, { pregunta, respuesta: respuestaMsg, generado: true, modelo: 'qwen2.5:7b-instruct', advertencias: ['SIN_CITAS'] })
      },
    })
    await montaje
    expect(await screen.findByText('Haga una pregunta para empezar.')).toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Su pregunta'), '¿Qué tengo pendiente?')
    await usuario.click(screen.getByRole('button', { name: 'Enviar' }))
    const hilo = await screen.findByText(/sigue abierto/)
    expect(hilo.textContent).toContain('<img src=x onerror=alert(1)>')
    expect(document.querySelector('img[src="x"]')).toBeNull()
    expect(screen.getByText('Generado por qwen2.5:7b-instruct')).toBeInTheDocument()
    expect(screen.getByText('La respuesta no cita ningún incidente: trátela con cautela.')).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'Pendientes' })).getByRole('link', { name: 'INC-000001' })).toHaveAttribute('href', '/incidentes/i-1')
    const post = api.llamadas.find((l) => l.clave === 'POST /api/ia/conversaciones/c-1/mensajes')!
    expect(JSON.parse(post.init.body as string)).toEqual({ pregunta: '¿Qué tengo pendiente?', idioma: 'es' })
  })

  it('respuesta oculta por permisos revocados y error del proveedor traducido', async () => {
    const { montaje, usuario } = entrar(USAR, {
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, [pregunta, { ...respuestaMsg, contenido: null, referencias: [], oculto: true }]),
      'POST /api/ia/conversaciones/c-1/mensajes': () => respuesta(504, { codigo: 'LLM_TIEMPO_AGOTADO', mensaje: 'x' }),
    })
    await montaje
    expect(await screen.findByText('Esta respuesta usó información que usted ya no tiene permiso para ver.')).toBeInTheDocument()
    expect(screen.queryByText(/sigue abierto/)).not.toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Su pregunta'), 'otra')
    await usuario.click(screen.getByRole('button', { name: 'Enviar' }))
    expect(await screen.findByText('El modelo tardó demasiado en responder. Intente con una pregunta más concreta.')).toBeInTheDocument()
  })

  it('conversacion cerrada: no ofrece el formulario', async () => {
    const { montaje } = entrar(USAR, { 'GET /api/ia/conversaciones': () => respuesta(200, [{ ...conv, estado: 'CERRADA' }]),
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, [pregunta]) })
    await montaje
    expect(await screen.findByText('Esta conversación está cerrada. Abra una nueva para seguir preguntando.')).toBeInTheDocument()
    expect(screen.queryByLabelText('Su pregunta')).not.toBeInTheDocument()
  })
})
