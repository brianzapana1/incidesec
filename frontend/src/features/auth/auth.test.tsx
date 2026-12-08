import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi } from '@/test/helpers'

async function completarLogin(usuario: ReturnType<typeof userEvent.setup>, clave = 'Secreta-123') {
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), clave)
}

describe('login', () => {
  it('inicia sesion con el contrato real, carga el perfil con cookies (sin Authorization) y entra a la aplicacion', async () => {
    const api = simularApi({
      'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe(['INCIDENTES_LEER'])),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Hola, Ana Pérez' })).toBeInTheDocument()
    const login = api.llamadas.find((l) => l.clave === 'POST /api/auth/login')!
    expect(JSON.parse(login.init.body as string)).toEqual({ dominio: 'lab.example', correo: 'ana@lab.example', password: 'Secreta-123' })
    expect(login.init.credentials).toBe('include')
    const me = api.llamadas.filter((l) => l.clave === 'GET /api/auth/me').at(-1)!
    expect(me.init.credentials).toBe('include')
    for (const l of api.llamadas) expect((l.init.headers as Record<string, string>).Authorization).toBeUndefined()
  })

  it('no guarda token ni contrasena en localStorage ni sessionStorage', async () => {
    simularApi({
      'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe([])),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    await screen.findByRole('heading', { name: /Hola/ })
    const todo = JSON.stringify({ ...localStorage }) + JSON.stringify({ ...sessionStorage })
    expect(todo).not.toContain('accessToken')
    expect(todo).not.toContain('Secreta-123')
  })

  it('muestra un mensaje comprensible ante credenciales incorrectas (401) y permanece en el login', async () => {
    simularApi({ 'POST /api/auth/login': () => respuesta(401, { codigo: 'CREDENCIALES_INVALIDAS', mensaje: 'x', correlacion: 'c-123' }) })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    const alerta = await screen.findByRole('alert')
    expect(alerta).toHaveTextContent('Organización, correo o contraseña incorrectos.')
    expect(alerta).toHaveTextContent('c-123')
    expect(screen.getByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
  })

  it.each([
    [400, { codigo: 'VALIDACION_FALLIDA', mensaje: 'x' }, 'Los datos enviados no son válidos'],
    [403, { codigo: 'ACCESO_DENEGADO', mensaje: 'x' }, 'No tiene permiso'],
    [500, { codigo: 'ERROR_INTERNO', mensaje: 'x' }, 'problema'],
  ])('traduce el error HTTP %i', async (estado, cuerpo, texto) => {
    simularApi({ 'POST /api/auth/login': () => respuesta(estado, cuerpo) })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(texto)
  })

  it('informa el tiempo de espera cuando el backend limita los intentos (429 + Retry-After)', async () => {
    simularApi({ 'POST /api/auth/login': () => respuesta(429, { codigo: 'DEMASIADOS_INTENTOS', mensaje: 'x' }, { 'Retry-After': '42' }) })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Espere 42 s')
    expect(screen.getByRole('button', { name: 'Iniciar sesión' })).toBeDisabled()
  })

  it('muestra minutos y segundos reales cuando la espera es larga (el servidor manda 872 s)', async () => {
    simularApi({ 'POST /api/auth/login': () => respuesta(429, { codigo: 'DEMASIADOS_INTENTOS', mensaje: 'x' }, { 'Retry-After': '872' }) })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(/Espere 14 min (31|32) s/)
  })

  it('informa un error de conexion cuando no hay respuesta del servidor', async () => {
    simularApi({ 'POST /api/auth/login': () => Promise.reject(new TypeError('Failed to fetch')) as never })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo conectar con el servidor')
  })

  it('valida el formulario antes de llamar al backend', async () => {
    const api = simularApi({})
    const usuario = userEvent.setup()
    await montar('/login')
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findAllByText('Este campo es obligatorio.')).toHaveLength(3)
    await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
    await usuario.type(screen.getByLabelText('Correo electrónico'), 'no-es-correo')
    await usuario.type(screen.getByLabelText('Contraseña'), 'x')
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByText('Ingrese un correo válido.')).toBeInTheDocument()
    expect(api.llamadas.map((l) => l.clave)).toEqual(['GET /api/auth/me']) // solo la restauracion de sesion; nada se envia sin validar
  })

  it('si el login responde mfaRequerido muestra el segundo factor y verifica con el desafio', async () => {
    const api = simularApi({
      'POST /api/auth/login': () => respuesta(200, { accessToken: null, tokenType: null, expiresIn: 0, mfaRequerido: true, desafioId: 'd-1', metodoMfa: 'CORREO' }),
      'POST /api/auth/mfa/verificar': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe([])),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Verificación en dos pasos' })).toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Código de verificación'), '123456')
    await usuario.click(screen.getByRole('button', { name: 'Verificar' }))
    expect(await screen.findByRole('heading', { name: /Hola/ })).toBeInTheDocument()
    expect(JSON.parse(api.llamadas.find((l) => l.clave === 'POST /api/auth/mfa/verificar')!.init.body as string)).toEqual({ desafioId: 'd-1', codigo: '123456' })
  })

  it('reenviar el codigo (202 sin cuerpo) se informa como correcto y no como error', async () => {
    simularApi({
      'POST /api/auth/login': () => respuesta(200, { accessToken: null, tokenType: null, expiresIn: 0, mfaRequerido: true, desafioId: 'd-1', metodoMfa: 'CORREO' }),
      'POST /api/auth/mfa/reenviar': () => new Response(null, { status: 202 }),
    })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    await usuario.click(await screen.findByRole('button', { name: 'Reenviar código' }))
    expect(await screen.findByText('Si el desafío sigue vigente, se reenviará el código.')).toBeInTheDocument()
    expect(screen.queryByText('Ocurrió un error inesperado.')).not.toBeInTheDocument()
  })

  it('se puede completar el formulario solo con teclado', async () => {
    simularApi({})
    const usuario = userEvent.setup()
    await montar('/login')
    await usuario.tab() // menu de idioma
    await usuario.tab() // menu de tema
    await usuario.tab()
    expect(screen.getByLabelText('Dominio de la organización')).toHaveFocus()
    await usuario.keyboard('lab.example{Tab}ana@lab.example{Tab}clave')
    expect(screen.getByLabelText('Contraseña')).toHaveValue('clave')
    await usuario.tab() // boton mostrar contrasena
    expect(screen.getByRole('button', { name: 'Mostrar contraseña' })).toHaveFocus()
    await usuario.keyboard('{Enter}')
    expect(screen.getByLabelText('Contraseña')).toHaveAttribute('type', 'text')
  })
})

describe('destino posterior al login', () => {
  it.each(['https://evil.example/x', '//evil.example', '/\\evil.example', 'javascript:alert(1)', '/login'])('ignora el destino no interno %s', async (malo) => {
    simularApi({
      'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe([])),
    })
    const usuario = userEvent.setup()
    const { router } = await montar('/login')
    await router.navigate('/login', { state: { desde: malo } })
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    await screen.findByRole('heading', { name: /Hola/ })
    expect(router.state.location.pathname).toBe('/')
  })

  it('un 404 en el login se muestra como error generico sin romper el formulario', async () => {
    simularApi({ 'POST /api/auth/login': () => respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }) })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('No se encontró lo que busca.')
    expect(screen.getByLabelText('Contraseña')).toBeEnabled()
  })

  it('deshabilita el boton mientras se envia (evita el doble clic)', async () => {
    let liberar: (r: Response) => void = () => {}
    simularApi({ 'POST /api/auth/login': () => new Promise<Response>((r) => { liberar = r }) })
    const usuario = userEvent.setup()
    await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('button', { name: 'Verificando…' })).toBeDisabled()
    liberar(respuesta(401, { codigo: 'CREDENCIALES_INVALIDAS', mensaje: 'x' }))
    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })
})

describe('sesion y rutas protegidas', () => {
  const autenticar = async (permisos: string[], ruta = '/') => {
    const api = simularApi({
      'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)),
      'POST /api/auth/logout': () => respuesta(204),
      'GET /api/incidentes': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    })
    const usuario = userEvent.setup()
    const vista = await montar('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    await screen.findByRole('heading', { name: /Hola/ })
    if (ruta !== '/') await vista.router.navigate(ruta)
    return { api, usuario, ...vista }
  }

  it('redirige al login cuando no hay sesion y recuerda el destino interno', async () => {
    simularApi({
      'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe(['INCIDENTES_LEER'])),
      'GET /api/incidentes': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    })
    const usuario = userEvent.setup()
    const { router } = await montar('/incidentes')
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Incidentes' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/incidentes')
  })

  it('el menu solo muestra los modulos permitidos por los permisos del backend', async () => {
    await autenticar(['INCIDENTES_LEER'])
    const nav = screen.getAllByRole('navigation', { name: 'Navegación principal' })[0]
    expect(within(nav).getByRole('link', { name: 'Incidentes' })).toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Usuarios' })).not.toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Auditoría' })).not.toBeInTheDocument()
  })

  it('el menu movil se abre con el boton, expone aria-expanded y se cierra con Escape', async () => {
    const { usuario } = await autenticar(['INCIDENTES_LEER'])
    const boton = screen.getByRole('button', { name: 'Abrir menú' })
    expect(boton).toHaveAttribute('aria-expanded', 'false')
    await usuario.click(boton)
    expect(boton).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getAllByRole('navigation', { name: 'Navegación principal' })).toHaveLength(2) // escritorio + cajon
    await usuario.keyboard('{Escape}')
    expect(screen.getAllByRole('navigation', { name: 'Navegación principal' })).toHaveLength(1)
  })

  it('una ruta sin permiso muestra 403 y una inexistente muestra 404', async () => {
    const { router } = await autenticar([])
    await router.navigate('/incidentes')
    expect(await screen.findByRole('heading', { name: 'No tiene acceso a esta sección' })).toBeInTheDocument()
    await router.navigate('/no-existe')
    expect(await screen.findByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument()
  })

  it('/riesgos ya no es un modulo en desarrollo: renderiza la pantalla real (cubierta por riesgos.test.tsx)', async () => {
    const { router } = await autenticar(['RIESGOS_LEER'])
    await router.navigate('/riesgos')
    expect(screen.queryByText('Módulo en desarrollo')).not.toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Riesgos' })).toBeInTheDocument()
  })

  it('el logout llama al backend, limpia la sesion y vuelve al login', async () => {
    const { api, usuario } = await autenticar(['INCIDENTES_LEER'])
    await usuario.click(screen.getByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/logout')).toBe(1)
    const salida = api.llamadas.find((l) => l.clave === 'POST /api/auth/logout')!
    expect((salida.init.headers as Record<string, string>).Authorization).toBeUndefined()
    expect(screen.queryByText('Ana Pérez')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Contraseña')).toHaveValue('') // sin datos privados en el formulario
  })

  it('tras cerrar sesion desde otra pagina, un login nuevo entra a la pagina principal (no a la ultima ruta)', async () => {
    const { router, usuario } = await autenticar(['INCIDENTES_LEER'])
    simularApi({
      'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe(['INCIDENTES_LEER'])),
      'POST /api/auth/logout': () => respuesta(204, null),
      'GET /api/incidentes': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    })
    await router.navigate('/incidentes')
    await usuario.click(screen.getByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    await completarLogin(usuario)
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/'))
    expect(router.state.location.pathname).toBe('/')
  })

  it('cierra la sesion localmente aunque el logout falle', async () => {
    const { usuario } = await autenticar([])
    simularApi({ 'POST /api/auth/logout': () => Promise.reject(new TypeError('offline')) as never })
    await usuario.click(screen.getByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
  })

  it('una respuesta 401 en una peticion autenticada cierra la sesion y avisa que vencio', async () => {
    const { router } = await autenticar(['INCIDENTES_LEER'])
    simularApi({ 'GET /api/incidentes': () => respuesta(401, { codigo: 'NO_AUTENTICADO', mensaje: 'x' }) })
    await router.navigate('/incidentes')
    expect(await screen.findByText('Su sesión venció o fue cerrada. Inicie sesión de nuevo.')).toBeInTheDocument()
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
  })
})
