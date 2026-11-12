import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { mensajeDeError } from '@/shared/lib/errores'
import { ApiError, peticion, sesionHttp } from '@/shared/api/http'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi } from '@/test/helpers'

// Mocks de fetch con el contrato de sesiones por cookie HttpOnly + CSRF: NO son pruebas contra Spring Boot ni en un navegador real.
const cabeceras = (init: RequestInit) => init.headers as Record<string, string>
const MFA = { accessToken: null, tokenType: null, expiresIn: 0, mfaRequerido: true, desafioId: 'd-1' }

async function iniciar(usuario: ReturnType<typeof userEvent.setup>) {
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
}

describe('restauracion de sesion con GET /api/auth/me', () => {
  it('con cookie vigente (200) entra a la aplicacion sin mostrar el login', async () => {
    const api = simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe(['INCIDENTES_LEER'])) }, { conSesion: true })
    await montar('/')
    expect(await screen.findByRole('heading', { name: 'Hola, Ana Pérez' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Iniciar sesión' })).not.toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/login')).toBe(0)
  })

  it('sin sesion (401) muestra el login sin aviso de sesion vencida', async () => {
    simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe([])) })
    await montar('/incidentes')
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(screen.queryByText(/venció/)).not.toBeInTheDocument()
  })

  it('mientras se restaura muestra un estado de carga y no el login', async () => {
    let liberar: (r: Response) => void = () => {}
    simularApi({ 'GET /api/auth/me': () => new Promise<Response>((r) => { liberar = r }) }, { conSesion: true })
    await montar('/', false)
    expect(screen.getByRole('status')).toHaveTextContent('Cargando…')
    expect(screen.queryByLabelText('Contraseña')).not.toBeInTheDocument()
    liberar(respuesta(200, perfilDe([])))
    expect(await screen.findByRole('heading', { name: /Hola/ })).toBeInTheDocument()
  })
})

describe('login y segundo factor', () => {
  it('login sin MFA: carga el perfil, no envia Authorization y no guarda nada en el navegador', async () => {
    const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe([])) })
    const usuario = userEvent.setup()
    await montar('/login')
    await iniciar(usuario)
    await screen.findByRole('heading', { name: /Hola/ })
    for (const l of api.llamadas) expect(cabeceras(l.init).Authorization).toBeUndefined()
    expect(localStorage.length + sessionStorage.length).toBe(0)
  })

  it('MFA TOTP: campo de 6 digitos con autocompletado de codigo unico y verificacion con el desafio', async () => {
    const api = simularApi({
      'POST /api/auth/login': () => respuesta(200, { ...MFA, metodoMfa: 'TOTP' }),
      'POST /api/auth/mfa/verificar': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe([])),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await iniciar(usuario)
    const campo = await screen.findByLabelText('Código de verificación')
    expect(campo).toHaveAttribute('inputmode', 'numeric')
    expect(campo).toHaveAttribute('autocomplete', 'one-time-code')
    expect(campo).toHaveFocus()
    expect(screen.getByText(/aplicación autenticadora/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Reenviar código' })).not.toBeInTheDocument() // el reenvio es solo de CORREO
    await usuario.type(campo, '12345')
    await usuario.click(screen.getByRole('button', { name: 'Verificar' }))
    expect(await screen.findByText('El código tiene 6 dígitos.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/mfa/verificar')).toBe(0)
    await usuario.type(campo, '6')
    await usuario.click(screen.getByRole('button', { name: 'Verificar' }))
    expect(await screen.findByRole('heading', { name: /Hola/ })).toBeInTheDocument()
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/auth/mfa/verificar')!.init.body))).toEqual({ desafioId: 'd-1', codigo: '123456' })
  })

  it('MFA TOTP con codigo de recuperacion XXXXX-XXXXX', async () => {
    const api = simularApi({
      'POST /api/auth/login': () => respuesta(200, { ...MFA, metodoMfa: 'TOTP' }),
      'POST /api/auth/mfa/verificar': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe([])),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await iniciar(usuario)
    await usuario.click(await screen.findByRole('button', { name: 'Usar un código de recuperación' }))
    const campo = screen.getByLabelText('Código de recuperación')
    expect(campo).toHaveAttribute('placeholder', 'XXXXX-XXXXX')
    await usuario.type(campo, 'ABC')
    await usuario.click(screen.getByRole('button', { name: 'Verificar' }))
    expect(await screen.findByText('El código de recuperación tiene el formato XXXXX-XXXXX.')).toBeInTheDocument()
    await usuario.clear(campo)
    await usuario.type(campo, 'ABCDE-12345')
    await usuario.click(screen.getByRole('button', { name: 'Verificar' }))
    expect(await screen.findByRole('heading', { name: /Hola/ })).toBeInTheDocument()
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/auth/mfa/verificar')!.init.body)).codigo).toBe('ABCDE-12345')
  })

  it('MFA invalido (401 MFA_INVALIDO) y limite (429) se informan sin salir del paso', async () => {
    let n = 0
    simularApi({
      'POST /api/auth/login': () => respuesta(200, { ...MFA, metodoMfa: 'TOTP' }),
      'POST /api/auth/mfa/verificar': () => (n++ === 0 ? respuesta(401, { codigo: 'MFA_INVALIDO', mensaje: 'x' }) : respuesta(429, { codigo: 'DEMASIADOS_INTENTOS', mensaje: 'x' }, { 'Retry-After': '30' })),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await iniciar(usuario)
    await usuario.type(await screen.findByLabelText('Código de verificación'), '111111')
    await usuario.click(screen.getByRole('button', { name: 'Verificar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('El código es incorrecto o venció')
    await usuario.click(screen.getByRole('button', { name: 'Verificar' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Espere 30 s'))
  })

  it('MFA por CORREO: ofrece reenviar (202) y no el codigo de recuperacion', async () => {
    const api = simularApi({
      'POST /api/auth/login': () => respuesta(200, { ...MFA, metodoMfa: 'CORREO' }),
      'POST /api/auth/mfa/reenviar': () => new Response(null, { status: 202 }),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await iniciar(usuario)
    // Honesto: el SMTP ACEPTO el mensaje; no se afirma que llego al buzon. Sin captura local, ningun aviso de Mailpit.
    expect(await screen.findByText(/El servidor de correo aceptó el mensaje/)).toBeInTheDocument()
    expect(screen.queryByText(/Mailpit/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Usar un código de recuperación' })).not.toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Reenviar código' }))
    expect(await screen.findByText('Si el desafío sigue vigente, se reenviará el código.')).toBeInTheDocument()
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/auth/mfa/reenviar')!.init.body))).toEqual({ desafioId: 'd-1' })
  })

  it('MFA por CORREO con Mailpit de laboratorio: avisa que el codigo no llegara a un buzon externo', async () => {
    simularApi({ 'POST /api/auth/login': () => respuesta(200, { ...MFA, metodoMfa: 'CORREO', correoLocal: true }) })
    const usuario = userEvent.setup()
    await montar('/login')
    await iniciar(usuario)
    expect(await screen.findByText(/NO llegará a su correo externo/)).toBeInTheDocument()
  })
})

describe('transporte: cookies y CSRF', () => {
  it('envia X-XSRF-TOKEN (leido de la cookie en cada peticion) en POST/PUT/PATCH/DELETE y no en GET', async () => {
    const api = simularApi({ 'GET /x': () => respuesta(200, {}), 'POST /x': () => respuesta(204), 'PUT /x': () => respuesta(204), 'PATCH /x': () => respuesta(204), 'DELETE /x': () => respuesta(204) })
    document.cookie = 'XSRF-TOKEN=tok%2Funo; path=/'
    await peticion('/x')
    await peticion('/x', { metodo: 'POST', cuerpo: {} })
    document.cookie = 'XSRF-TOKEN=tok-dos; path=/' // el servidor lo rota: nunca se cachea
    await peticion('/x', { metodo: 'PUT', cuerpo: {} })
    await peticion('/x', { metodo: 'PATCH', cuerpo: {} })
    await peticion('/x', { metodo: 'DELETE' })
    const [get, post, put, patch, del] = api.llamadas.map((l) => cabeceras(l.init))
    expect(get['X-XSRF-TOKEN']).toBeUndefined()
    expect(post['X-XSRF-TOKEN']).toBe('tok/uno')
    expect([put, patch, del].map((h) => h['X-XSRF-TOKEN'])).toEqual(['tok-dos', 'tok-dos', 'tok-dos'])
    for (const l of api.llamadas) {
      expect(l.init.credentials).toBe('include')
      expect(cabeceras(l.init).Authorization).toBeUndefined()
    }
  })

  it('un 401 en una peticion autenticada cierra la sesion; un 403 CSRF_INVALIDO u ORIGEN_NO_PERMITIDO no', async () => {
    simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe([])) }, { conSesion: true })
    await montar('/')
    await screen.findByRole('heading', { name: /Hola/ })
    for (const codigo of ['CSRF_INVALIDO', 'ORIGEN_NO_PERMITIDO']) {
      simularApi({ 'POST /api/x': () => respuesta(403, { codigo, mensaje: 'x' }) })
      const e = (await peticion('/api/x', { metodo: 'POST', cuerpo: {} }).catch((x: unknown) => x)) as ApiError
      expect(e).toBeInstanceOf(ApiError)
      expect(e.codigo).toBe(codigo)
    }
    expect(sesionHttp.activa()).toBe(true)
    expect(screen.getByRole('heading', { name: /Hola/ })).toBeInTheDocument()

    simularApi({ 'GET /api/y': () => respuesta(401, { codigo: 'NO_AUTENTICADO', mensaje: 'x' }) })
    await peticion('/api/y').catch(() => undefined)
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(screen.getByText('Su sesión venció o fue cerrada. Inicie sesión de nuevo.')).toBeInTheDocument()
    expect(sesionHttp.activa()).toBe(false)
  })

  it('el CSRF_INVALIDO se traduce con un mensaje que invita a recargar', async () => {
    simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe(['USUARIOS_LEER'])), 'GET /api/admin/usuarios': () => respuesta(200, []) }, { conSesion: true })
    await montar('/')
    await screen.findByRole('heading', { name: /Hola/ })
    const e = new ApiError(403, 'CSRF_INVALIDO', 'x')
    expect(mensajeDeError(e, i18n.t.bind(i18n)).texto).toMatch(/Recargue la página/)
  })

  it('el logout hace POST, limpia la sesion y la cache sin dejar datos en el navegador', async () => {
    const api = simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe([])), 'POST /api/auth/logout': () => respuesta(204) }, { conSesion: true })
    const usuario = userEvent.setup()
    await montar('/')
    await usuario.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/logout')).toBe(1)
    expect(localStorage.length + sessionStorage.length).toBe(0)
  })
})
