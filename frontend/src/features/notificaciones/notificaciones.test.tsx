import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

/** Pruebas de interfaz con la API SIMULADA (datos sinteticos): no validan el backend real ni el navegador. */
const aviso = (extra = {}) => ({
  id: 'n-1', tipo: 'OTRA', subtipo: 'SENAL_RELEVANTE', prioridad: 'ALTA', titulo: 'Alerta SINTETICA de malware', equipo: 'PC-SINT-01',
  enlace: '/senales/0b1c2d3e-4f50-4a6b-8c7d-9e0f1a2b3c4d', leida: false, creadaAt: '2026-11-14T15:00:00Z', leidaAt: null, ...extra,
})
const pagina = (contenido: unknown[]) => ({ contenido, pagina: 0, tamano: 20, total: contenido.length })

async function entrar(extra: Rutas, ruta: string) {
  const api = simularApi({
    'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
    'GET /api/auth/me': () => respuesta(200, perfilDe(['SENALES_LEER'])),
    ...extra,
  })
  const usuario = userEvent.setup()
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate(ruta)
  return { api, usuario, ...vista }
}

describe('notificaciones', () => {
  it('la campana muestra las no leidas que informa el servidor y lleva a la lista', async () => {
    await entrar({ 'GET /api/notificaciones/conteo': () => respuesta(200, { noLeidas: 3 }), 'GET /api/notificaciones': () => respuesta(200, pagina([aviso()])) }, '/')
    const campana = await screen.findByRole('link', { name: 'Notificaciones: 3 sin leer' })
    expect(campana).toHaveAttribute('href', '/notificaciones')
  })

  it('si el conteo falla, la campana sigue disponible sin numero', async () => {
    await entrar({}, '/')
    expect(await screen.findByRole('link', { name: 'Notificaciones' })).toBeInTheDocument()
  })

  it('lista los avisos propios y marcar como leida llama al servidor sin enviar usuario ni organizacion', async () => {
    let leida = false
    const { api, usuario } = await entrar({
      'GET /api/notificaciones/conteo': () => respuesta(200, { noLeidas: leida ? 0 : 1 }),
      'GET /api/notificaciones': () => respuesta(200, pagina([aviso(leida ? { leida: true, leidaAt: '2026-11-14T15:05:00Z' } : {})])),
      'POST /api/notificaciones/n-1/leer': () => { leida = true; return respuesta(204) },
    }, '/notificaciones')
    expect(await screen.findByRole('link', { name: 'Alerta SINTETICA de malware' })).toHaveAttribute('href', '/senales/0b1c2d3e-4f50-4a6b-8c7d-9e0f1a2b3c4d')
    expect(screen.getByText(/Señal técnica relevante · Prioridad de revisión: Alta · Equipo: PC-SINT-01/)).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Marcar como leída' }))
    expect(await screen.findByText('Leída')).toBeInTheDocument()
    await waitFor(() => expect(api.cuenta('POST /api/notificaciones/n-1/leer')).toBe(1))
    const post = api.llamadas.find((l) => l.clave === 'POST /api/notificaciones/n-1/leer')!
    expect(post.init.body ?? null).toBeNull()
  })

  it('sin avisos muestra el estado vacio real y no inventa notificaciones', async () => {
    await entrar({ 'GET /api/notificaciones': () => respuesta(200, pagina([])) }, '/notificaciones')
    expect(await screen.findByText('No tienes notificaciones')).toBeInTheDocument()
  })

  it('un enlace que no es una ruta interna se muestra como texto, no como vinculo', async () => {
    await entrar({ 'GET /api/notificaciones': () => respuesta(200, pagina([aviso({ enlace: '//sitio-externo.example/x' })])) }, '/notificaciones')
    expect(await screen.findByText('Alerta SINTETICA de malware')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Alerta SINTETICA de malware' })).not.toBeInTheDocument()
  })
})
