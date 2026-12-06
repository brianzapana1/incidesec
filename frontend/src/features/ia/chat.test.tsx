import { act, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'
import { preguntarANexo } from './lib/preguntarNexo'

// Mocks de fetch con el contrato real de ChatController: NO es una prueba contra Spring Boot ni contra un modelo de lenguaje.
const USAR = ['INCIDENTES_LEER', 'IA_USAR']
const estadoOk = { habilitado: true, modelo: 'qwen2.5:7b-instruct', local: true, maxCaracteresPregunta: 2000, retencionDias: 90 }
const conv = { id: 'c-1', titulo: 'Pendientes', estado: 'ACTIVA', incidenteId: null, creadaAt: '2026-11-11T10:00:00Z', actualizadaAt: '2026-11-11T10:00:00Z' }
const pregunta = { id: 'm-1', rol: 'USUARIO', contenido: '¿Qué tengo pendiente?', referencias: [], oculto: false, creadaAt: '2026-11-11T10:01:00Z' }
const respuestaTexto = 'Hechos registrados: [INC-000001] sigue abierto. <img src=x onerror=alert(1)>'
const respuestaMsg = { id: 'm-2', rol: 'ASISTENTE', contenido: respuestaTexto, referencias: [{ tipo: 'incidente', id: 'i-1', codigo: 'INC-000001' }],
  oculto: false, creadaAt: '2026-11-11T10:01:05Z' }

const FLUJO = 'POST /api/ia/conversaciones/c-1/mensajes/flujo'
/** Respuesta NDJSON del endpoint en vivo, entera de una vez. */
const ndjson = (...eventos: unknown[]) =>
  new Response(eventos.map((e) => JSON.stringify(e)).join('\n') + '\n', { status: 200, headers: { 'Content-Type': 'application/x-ndjson' } })

/** Flujo controlado por la prueba: emitir() escribe una linea; abortar la senal de fetch corta el flujo como lo haria el navegador. */
function flujoManual(init: RequestInit) {
  let ctrl!: ReadableStreamDefaultController<Uint8Array>
  const cuerpo = new ReadableStream<Uint8Array>({ start: (c) => { ctrl = c } })
  init.signal?.addEventListener('abort', () => ctrl.error(new DOMException('Aborted', 'AbortError')))
  return {
    respuesta: new Response(cuerpo, { status: 200, headers: { 'Content-Type': 'application/x-ndjson' } }),
    emitir: (e: unknown) => ctrl.enqueue(new TextEncoder().encode(JSON.stringify(e) + '\n')),
    cerrar: () => ctrl.close(),
  }
}

function entrar(permisos: string[], rutas: Rutas, ruta = '/asistente?c=c-1') {
  const api = simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), 'GET /api/ia/chat/estado': () => respuesta(200, estadoOk),
    'GET /api/ia/conversaciones': () => respuesta(200, [conv]), ...rutas }, { conSesion: true })
  return { api, montaje: montar(ruta), usuario: userEvent.setup() }
}

describe('asistente conversacional (LLM + RAG)', () => {
  it('sin IA_USAR no aparece en el menu y la ruta queda protegida', async () => {
    const { montaje } = entrar(['INCIDENTES_LEER'], {})
    await montaje
    expect(screen.queryByRole('link', { name: 'Nexo' })).not.toBeInTheDocument()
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
      [FLUJO]: () => {
        enviados = true
        return ndjson({ tipo: 'fragmento', texto: 'Hechos registrados: ' },
          { tipo: 'fin', respuesta: { pregunta, respuesta: respuestaMsg, generado: true, modelo: 'qwen2.5:7b-instruct', advertencias: ['SIN_CITAS'] } })
      },
    })
    await montaje
    expect(await screen.findByText('Haga una pregunta para empezar.')).toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Su pregunta'), '¿Qué tengo pendiente?')
    await usuario.click(screen.getByRole('button', { name: 'Enviar' }))
    const hilo = await screen.findByText(/sigue abierto/)
    expect(hilo.textContent).toContain('<img src=x onerror=alert(1)>')
    expect(document.querySelector('img[src="x"]')).toBeNull()
    expect(screen.getByText(/Respuesta generada por IA/)).toBeInTheDocument() // identidad visible: Asistente de IA de IncideSec
    expect(screen.getAllByText(/Asistente de IA de IncideSec ·/).length).toBeGreaterThan(0)
    expect(screen.queryByText(/qwen/i)).toBeNull() // el nombre del modelo no se muestra (queda en la trazabilidad del servidor)
    expect(screen.getAllByText(/Nexo · Asistente de IA de IncideSec ·/).length).toBeGreaterThan(0)
    // la cita verificada dentro del texto es un enlace real al detalle (ruta construida por la interfaz)
    expect(within(screen.getByText(/sigue abierto/)).getByRole('link', { name: 'INC-000001' })).toHaveAttribute('href', '/incidentes/i-1')
    expect(screen.getByText('La respuesta no cita ningún incidente: trátela con cautela.')).toBeInTheDocument()
    for (const l of within(screen.getByRole('region', { name: 'Pendientes' })).getAllByRole('link', { name: 'INC-000001' })) expect(l).toHaveAttribute('href', '/incidentes/i-1')
    const post = api.llamadas.find((l) => l.clave === FLUJO)!
    expect(new Headers(post.init.headers).get('Accept')).toContain('application/x-ndjson')
    expect(JSON.parse(post.init.body as string)).toEqual({ pregunta: '¿Qué tengo pendiente?', idioma: 'es', pagina: { tipo: 'ASISTENTE' } })
  })

  it('respuesta oculta por permisos revocados y error del proveedor traducido', async () => {
    const { montaje, usuario } = entrar(USAR, {
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, [pregunta, { ...respuestaMsg, contenido: null, referencias: [], oculto: true }]),
      [FLUJO]: () => respuesta(504, { codigo: 'LLM_TIEMPO_AGOTADO', mensaje: 'x' }),
    })
    await montaje
    expect(await screen.findByText('Esta respuesta usó información que usted ya no tiene permiso para ver.')).toBeInTheDocument()
    expect(screen.queryByText(/sigue abierto/)).not.toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Su pregunta'), 'otra')
    await usuario.click(screen.getByRole('button', { name: 'Enviar' }))
    expect(await screen.findByText('El modelo tardó demasiado en responder. Intente con una pregunta más concreta.')).toBeInTheDocument()
  })

  it('flotante: sin IA_USAR no existe; en /asistente no se duplica', async () => {
    const sinIa = entrar(['INCIDENTES_LEER'], {}, '/')
    await sinIa.montaje
    await screen.findByRole('heading', { name: /Hola/ })
    expect(screen.queryByRole('button', { name: 'Abrir Nexo' })).not.toBeInTheDocument()
    expect(sinIa.api.llamadas.some((l) => l.url.pathname.startsWith('/api/ia'))).toBe(false)
  })

  it('flotante: Nexo con ayuda visible, foco en el campo y Escape devuelve el foco al boton', async () => {
    const { montaje, usuario } = entrar(USAR, {}, '/')
    await montaje
    const boton = await screen.findByRole('button', { name: 'Abrir Nexo' })
    expect(boton).toHaveAttribute('aria-expanded', 'false')
    expect(screen.getByRole('tooltip')).toHaveTextContent('Pregúntale a Nexo')
    expect(boton).toHaveAccessibleDescription('Pregúntale a Nexo')
    await usuario.click(boton)
    const panel = await screen.findByRole('dialog', { name: 'Nexo' })
    expect(within(panel).getByText('Asistente de IA de IncideSec')).toBeInTheDocument()
    expect(within(panel).getByLabelText('Su pregunta')).toHaveFocus()
    expect(within(panel).getByText('Haga una pregunta para empezar.')).toBeInTheDocument()
    expect(within(panel).getByRole('link', { name: 'Abrir en la pantalla de Nexo' })).toHaveAttribute('href', '/asistente')
    await usuario.keyboard('{Escape}')
    expect(screen.queryByRole('dialog', { name: 'Nexo' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Abrir Nexo' })).toHaveFocus()
  })

  it('flotante: sin modelo lo indica y no crea nada', async () => {
    const { api, montaje, usuario } = entrar(USAR, { 'GET /api/ia/chat/estado': () => respuesta(200, { ...estadoOk, habilitado: false, modelo: null }) }, '/')
    await montaje
    await usuario.click(await screen.findByRole('button', { name: 'Abrir Nexo' }))
    const panel = await screen.findByRole('dialog', { name: 'Nexo' })
    expect(within(panel).getByText('Asistente de IA no activo')).toBeInTheDocument()
    expect(within(panel).getByText(/no hay un modelo de lenguaje configurado/)).toBeInTheDocument()
    expect(api.cuenta('POST /api/ia/conversaciones')).toBe(0)
  })

  it('flotante: la conversacion se crea solo al enviar la primera pregunta, se conserva al cerrar y reabrir y lleva la pantalla actual', async () => {
    let n = 0
    const { api, montaje, usuario } = entrar(USAR, {
      'POST /api/ia/conversaciones': () => { n++; return respuesta(201, { ...conv, id: `c-n${n}` }) },
      'GET /api/ia/conversaciones/c-n1/mensajes': () => respuesta(200, [pregunta, respuestaMsg]),
      'POST /api/ia/conversaciones/c-n1/mensajes/flujo': () => ndjson({ tipo: 'fragmento', texto: 'Hechos ' },
        { tipo: 'fin', respuesta: { pregunta, respuesta: respuestaMsg, generado: true, modelo: 'qwen2.5:7b-instruct', advertencias: [] } }),
    }, '/incidentes?estado=ABIERTO&pagina=1')
    await montaje
    await usuario.click(await screen.findByRole('button', { name: 'Abrir Nexo' }))
    let panel = await screen.findByRole('dialog', { name: 'Nexo' })
    await usuario.click(within(panel).getByRole('button', { name: 'Cerrar Nexo' }))
    expect(api.cuenta('POST /api/ia/conversaciones')).toBe(0) // abrir y cerrar no deja conversaciones vacias
    await usuario.click(screen.getByRole('button', { name: 'Abrir Nexo' }))
    panel = await screen.findByRole('dialog', { name: 'Nexo' })
    await usuario.type(within(panel).getByLabelText('Su pregunta'), '¿Qué ocurre en esta página?{Enter}')
    expect(await within(panel).findByText(/sigue abierto/)).toBeInTheDocument()
    expect(api.cuenta('POST /api/ia/conversaciones')).toBe(1)
    const flujo = api.llamadas.find((l) => l.clave === 'POST /api/ia/conversaciones/c-n1/mensajes/flujo')!
    expect(JSON.parse(flujo.init.body as string).pagina).toEqual({ tipo: 'INCIDENTES', filtro: 'ABIERTO', pagina: 1 })
    expect(within(panel).getByRole('link', { name: 'Abrir en la pantalla de Nexo' })).toHaveAttribute('href', '/asistente?c=c-n1')
    // cerrar y reabrir conserva la conversacion; "Nueva conversacion" empieza otra vacia
    await usuario.click(within(panel).getByRole('button', { name: 'Cerrar Nexo' }))
    await usuario.click(screen.getByRole('button', { name: 'Abrir Nexo' }))
    panel = await screen.findByRole('dialog', { name: 'Nexo' })
    expect(within(panel).getByText(/sigue abierto/)).toBeInTheDocument()
    await usuario.click(within(panel).getByRole('button', { name: 'Nueva conversación' }))
    panel = await screen.findByRole('dialog', { name: 'Nexo' })
    expect(within(panel).queryByText(/sigue abierto/)).not.toBeInTheDocument()
    expect(within(panel).getByText('Haga una pregunta para empezar.')).toBeInTheDocument()
  })

  it('una sugerencia de Inicio abre el flotante y envia la pregunta UNA sola vez, sin navegar a /asistente', async () => {
    const { api, montaje } = entrar(USAR, {
      'POST /api/ia/conversaciones': () => respuesta(201, { ...conv, id: 'c-s1' }),
      'GET /api/ia/conversaciones/c-s1/mensajes': () => respuesta(200, [pregunta, respuestaMsg]),
      'POST /api/ia/conversaciones/c-s1/mensajes/flujo': () => ndjson({ tipo: 'fin', respuesta: { pregunta, respuesta: respuestaMsg, generado: true, modelo: 'qwen2.5:7b-instruct', advertencias: [] } }),
    }, '/incidentes')
    const { router } = await montaje
    await screen.findByRole('button', { name: 'Abrir Nexo' })
    act(() => preguntarANexo('¿Qué incidentes tengo pendientes?'))
    const panel = await screen.findByRole('dialog', { name: 'Nexo' })
    expect(await within(panel).findByText(/sigue abierto/)).toBeInTheDocument()
    expect(api.cuenta('POST /api/ia/conversaciones')).toBe(1)
    expect(api.cuenta('POST /api/ia/conversaciones/c-s1/mensajes/flujo')).toBe(1)
    expect(router.state.location.pathname).toBe('/incidentes')
  })

  it('regresion: scrollIntoView que devuelve una Promise (Chrome) no rompe el hilo al cambiar de conversacion ni al desmontar', async () => {
    // Antes: useEffect(() => fin.scrollIntoView(...)) devolvia ese valor; React lo trataba como limpieza -> "destroy is not a function".
    const original = Element.prototype.scrollIntoView
    Element.prototype.scrollIntoView = vi.fn(() => Promise.resolve()) as unknown as typeof original
    const errores = vi.spyOn(console, 'error')
    try {
      const otra = { ...conv, id: 'c-2', titulo: 'Otra' }
      const { montaje, usuario } = entrar(USAR, {
        'GET /api/ia/conversaciones': () => respuesta(200, [conv, otra]),
        'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, [pregunta, respuestaMsg]),
        'GET /api/ia/conversaciones/c-2/mensajes': () => respuesta(200, []),
      })
      const { router } = await montaje
      expect(await screen.findByText(/sigue abierto/)).toBeInTheDocument()
      await usuario.click(screen.getByRole('button', { name: /Otra/ }))
      expect(await screen.findByText('Haga una pregunta para empezar.')).toBeInTheDocument()
      await router.navigate('/')
      expect(await screen.findByRole('heading', { name: /Hola/ })).toBeInTheDocument()
      expect(screen.queryByText(/Algo salió mal/)).not.toBeInTheDocument()
      expect(errores.mock.calls.flat().join(' ')).not.toMatch(/must not return anything besides a function|destroy is not a function/)
    } finally {
      Element.prototype.scrollIntoView = original
      errores.mockRestore()
    }
  })

  it('conversacion cerrada: no ofrece el formulario', async () => {
    const { montaje } = entrar(USAR, { 'GET /api/ia/conversaciones': () => respuesta(200, [{ ...conv, estado: 'CERRADA' }]),
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, [pregunta]) })
    await montaje
    expect(await screen.findByText('Esta conversación está cerrada. Abra una nueva para seguir preguntando.')).toBeInTheDocument()
    expect(screen.queryByLabelText('Su pregunta')).not.toBeInTheDocument()
  })

  it('en vivo: muestra el texto mientras llega, permite Detener y no deja nada guardado', async () => {
    let flujo: ReturnType<typeof flujoManual> | undefined
    const { montaje, usuario } = entrar(USAR, {
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, []),
      [FLUJO]: ({ init }) => { flujo = flujoManual(init); return flujo.respuesta },
    })
    await montaje
    await usuario.type(screen.getByLabelText('Su pregunta'), '¿Qué tengo pendiente?')
    await usuario.click(screen.getByRole('button', { name: 'Enviar' }))
    await vi.waitFor(() => expect(flujo).toBeDefined())
    flujo!.emitir({ tipo: 'fragmento', texto: 'Primera parte de la respuesta ' })
    expect(await screen.findByText(/Primera parte de la respuesta/)).toBeInTheDocument()
    expect(screen.getByText(/Asistente de IA de IncideSec · escribiendo/)).toBeInTheDocument()
    flujo!.emitir({ tipo: 'fragmento', texto: 'y la segunda.' })
    expect(await screen.findByText(/Primera parte de la respuesta y la segunda\./)).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Detener' }))
    expect(await screen.findByText('Respuesta detenida: no se guardó nada en la conversación.')).toBeInTheDocument()
    expect(screen.queryByText(/Primera parte/)).not.toBeInTheDocument()
    expect(screen.getByLabelText('Su pregunta')).toHaveValue('¿Qué tengo pendiente?') // el texto escrito se conserva
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
  })

  it('en vivo: un error a mitad del flujo se traduce y lo provisional desaparece', async () => {
    const { montaje, usuario } = entrar(USAR, {
      'GET /api/ia/conversaciones/c-1/mensajes': () => respuesta(200, []),
      [FLUJO]: () => ndjson({ tipo: 'fragmento', texto: 'Texto provisional que no se guarda ' }, { tipo: 'error', codigo: 'CHAT_INTERRUMPIDO', mensaje: 'x' }),
    })
    await montaje
    await usuario.type(screen.getByLabelText('Su pregunta'), 'hola')
    await usuario.click(screen.getByRole('button', { name: 'Enviar' }))
    expect(await screen.findByText(/Su sesión o sus permisos cambiaron mientras el asistente respondía/)).toBeInTheDocument()
    expect(screen.queryByText(/Texto provisional/)).not.toBeInTheDocument()
  })

  it('pantalla actual: solo ruta, id y filtros validos de la URL; nunca datos de la pagina', async () => {
    const { paginaDe } = await import('./hooks/usePaginaActual')
    const id = '0b1c2d3e-4f50-4a6b-8c7d-9e0f1a2b3c4d'
    expect(paginaDe('/incidentes', new URLSearchParams('estado=CERRADO&pagina=2'))).toEqual({ tipo: 'INCIDENTES', filtro: 'CERRADO', pagina: 2 })
    expect(paginaDe(`/incidentes/${id}`, new URLSearchParams())).toEqual({ tipo: 'INCIDENTE', id })
    expect(paginaDe('/incidentes/no-es-uuid', new URLSearchParams())).toBeUndefined()
    expect(paginaDe('/riesgos', new URLSearchParams('nivel=<script>'))).toEqual({ tipo: 'RIESGOS', filtro: undefined, pagina: 0 })
    expect(paginaDe('/ruta-inventada', new URLSearchParams())).toBeUndefined()
    expect(paginaDe('/asistente', new URLSearchParams('c=x'))).toEqual({ tipo: 'ASISTENTE' })
    expect(paginaDe('/notificaciones', new URLSearchParams())).toEqual({ tipo: 'NOTIFICACIONES' })
    // Señales: viajan los filtros de la URL (acotados); un parametro ajeno a la bandeja no viaja
    expect(paginaDe('/senales', new URLSearchParams())).toEqual({ tipo: 'SENALES', pagina: 0 })
    expect(paginaDe('/senales', new URLSearchParams(`estado=PENDIENTE&origen=WAZUH&sevMin=40&pagina=3&token=x&q=${'a'.repeat(150)}`)))
      .toEqual({ tipo: 'SENALES', pagina: 3, filtros: { q: 'a'.repeat(100), origen: 'WAZUH', estado: 'PENDIENTE', sevMin: '40' } })
    expect(paginaDe(`/senales/${id}`, new URLSearchParams())).toEqual({ tipo: 'SENAL', id })
  })
})
