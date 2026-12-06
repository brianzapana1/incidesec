import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

const TODOS = ['INCIDENTES_LEER', 'INCIDENTES_CREAR', 'INCIDENTES_CAMBIAR_ESTADO', 'INCIDENTES_SEGUIMIENTO']

const incidente = (estado = 'NUEVO') => ({
  id: 'i-1', codigo: 'INC-000001', titulo: 'Phishing a contabilidad', descripcion: 'Correo sospechoso', categoriaId: null,
  activoPrincipalId: null, responsableId: null, creadoPor: 'u-1', estado, abiertoAt: '2026-11-08T15:00:00Z', cerradoAt: null,
})
const resumen = { id: 'i-1', codigo: 'INC-000001', titulo: 'Phishing a contabilidad', estado: 'NUEVO', responsableId: null, abiertoAt: '2026-11-08T15:00:00Z' }

async function entrar(permisos: string[], extra: Rutas, ruta: string) {
  const api = simularApi({
    'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
    'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)),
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

describe('encabezado estable', () => {
  it('el boton de cerrar sesion y los selectores conservan clases de ancho fijo y orden al cambiar ES <-> EN', async () => {
    const { usuario } = await entrar(TODOS, {}, '/')
    const cabecera = () => screen.getAllByRole('banner')[0]
    const firma = () => {
      const salir = within(cabecera()).getByRole('button', { name: /Cerrar sesión|Sign out/ })
      const idioma = within(cabecera()).getByRole('button', { name: /^(Idioma|Language):/ })
      const tema = within(cabecera()).getByRole('button', { name: /^(Tema|Theme):/ })
      const orden = Array.from(cabecera().querySelectorAll('button')).map((b) => b === salir ? 's' : b === idioma ? 'i' : b === tema ? 't' : 'x')
      return { salir: salir.className, idioma: idioma.className, tema: tema.className, orden: orden.join('') }
    }
    const es = firma()
    expect(es.salir).toContain('sm:w-[9.5rem]!')
    expect(es.idioma).toContain('w-[8.5rem]')
    expect(es.tema).toContain('w-[8rem]')
    await usuario.click(within(cabecera()).getByRole('button', { name: /^Idioma:/ }))
    await usuario.click(screen.getByRole('menuitemradio', { name: 'English' }))
    expect(firma()).toEqual(es) // mismas clases de ancho y mismo orden en ingles
    expect(within(cabecera()).getByRole('button', { name: 'Sign out' })).toBeInTheDocument()
  })

  it('"Volver" del detalle regresa al listado', async () => {
    const { usuario, router } = await entrar(TODOS, {
      'GET /api/incidentes': () => respuesta(200, { contenido: [resumen], pagina: 0, tamano: 20, total: 1 }),
      'GET /api/incidentes/i-1': () => respuesta(200, incidente()),
      'GET /api/incidentes/i-1/acciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    }, '/incidentes')
    await usuario.click(await screen.findByRole('link', { name: 'INC-000001' }))
    await usuario.click(await screen.findByRole('button', { name: 'Volver a incidentes' }))
    expect(router.state.location.pathname).toBe('/incidentes')
  })
})

describe('incidentes: listado', () => {
  it('muestra los incidentes reales devueltos por la API, con estado en texto', async () => {
    await entrar(TODOS, { 'GET /api/incidentes': () => respuesta(200, { contenido: [resumen], pagina: 0, tamano: 20, total: 1 }) }, '/incidentes')
    const fila = (await screen.findByRole('link', { name: 'INC-000001' })).closest('tr')!
    expect(within(fila).getByText('Phishing a contabilidad')).toBeInTheDocument()
    expect(within(fila).getByText('Nuevo')).toBeInTheDocument()
    expect(screen.getByText('1 incidente')).toBeInTheDocument()
  })

  it('muestra un estado vacio sin datos inventados', async () => {
    await entrar(TODOS, { 'GET /api/incidentes': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }) }, '/incidentes')
    expect(await screen.findByText('Aún no hay incidentes')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('envia el filtro de estado a la API y permite reintentar tras un error', async () => {
    const falla = true // GET sin filtro falla; con filtro responde bien
    const { api, usuario } = await entrar(TODOS, {
      'GET /api/incidentes': ({ url }) =>
        falla && !url.searchParams.get('estado') ? respuesta(500, { codigo: 'ERROR_INTERNO', mensaje: 'x', correlacion: 'ref-9' })
          : respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    }, '/incidentes')
    expect(await screen.findByText(/No se pudieron cargar los incidentes/, {}, { timeout: 4000 })).toBeInTheDocument() // espera el reintento automatico
    await usuario.selectOptions(screen.getByLabelText('Estado'), 'EN_REVISION')
    await waitFor(() => expect(api.llamadas.some((l) => l.url.searchParams.get('estado') === 'EN_REVISION')).toBe(true))
    expect(await screen.findByText('Ningún incidente coincide con la búsqueda o el estado.')).toBeInTheDocument()
  })

  it('busca en tiempo real (debounce) sobre todos los incidentes y pagina de 7 en 7', async () => {
    const filas = Array.from({ length: 7 }, (_, n) => ({ ...resumen, id: `i-${n}`, codigo: `INC-00000${n + 1}` }))
    const { api, usuario } = await entrar(TODOS, {
      'GET /api/incidentes': ({ url }) => respuesta(200, { contenido: url.searchParams.get('q') ? [] : filas, pagina: 0, tamano: 7, total: url.searchParams.get('q') ? 0 : 15 }),
    }, '/incidentes')
    expect(await screen.findByText('INC-000007')).toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname === '/api/incidentes' && l.url.searchParams.get('tamano') === '7')).toBe(true)
    expect(screen.getByText(/Página 1 de 3/)).toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Buscar por código o título'), 'fuga')
    await waitFor(() => expect(api.llamadas.some((l) => l.url.searchParams.get('q') === 'fuga')).toBe(true), { timeout: 3000 })
    // el debounce evita una solicitud por tecla
    expect(api.llamadas.filter((l) => l.url.pathname === '/api/incidentes' && (l.url.searchParams.get('q') ?? '') !== '' && l.url.searchParams.get('q') !== 'fuga')).toHaveLength(0)
    expect(await screen.findByText('Ningún incidente coincide con la búsqueda o el estado.')).toBeInTheDocument()
  })

  it('oculta "Registrar incidente" sin el permiso INCIDENTES_CREAR', async () => {
    await entrar(['INCIDENTES_LEER'], { 'GET /api/incidentes': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }) }, '/incidentes')
    await screen.findByText('Aún no hay incidentes')
    expect(screen.queryByRole('link', { name: 'Registrar incidente' })).not.toBeInTheDocument()
  })
})

describe('incidentes: registro', () => {
  it('valida, envia titulo y descripcion y abre el detalle del incidente creado', async () => {
    const { api, usuario } = await entrar(TODOS, {
      'POST /api/incidentes': () => respuesta(201, incidente()),
      'GET /api/incidentes/i-1': () => respuesta(200, incidente()),
      'GET /api/incidentes/i-1/acciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 100, total: 0 }),
    }, '/incidentes/nuevo')
    await usuario.click(await screen.findByRole('button', { name: 'Registrar incidente' }))
    expect(await screen.findAllByText('Este campo es obligatorio.')).toHaveLength(2)
    expect(api.cuenta('POST /api/incidentes')).toBe(0)
    await usuario.type(screen.getByLabelText('Título'), 'Phishing a contabilidad')
    await usuario.type(screen.getByLabelText('Descripción'), 'Correo sospechoso')
    await usuario.click(screen.getByRole('button', { name: 'Registrar incidente' }))
    expect(await screen.findByRole('heading', { name: 'Phishing a contabilidad' })).toBeInTheDocument()
    expect(screen.getByText('Incidente INC-000001 registrado.')).toBeInTheDocument()
    expect(JSON.parse(api.llamadas.find((l) => l.clave === 'POST /api/incidentes')!.init.body as string)).toEqual({
      titulo: 'Phishing a contabilidad', descripcion: 'Correo sospechoso',
    })
  })

  it('sin permiso INCIDENTES_CREAR la ruta muestra 403', async () => {
    await entrar(['INCIDENTES_LEER'], {}, '/incidentes/nuevo')
    expect(await screen.findByRole('heading', { name: 'No tiene acceso a esta sección' })).toBeInTheDocument()
  })
})

describe('incidentes: detalle, estado e historial', () => {
  const acciones = (extra: object[] = []) => respuesta(200, {
    contenido: [{ id: 'a-1', actorId: 'u-1', accion: 'CREACION', detalle: 'Incidente registrado: INC-000001', estadoAnterior: null, estadoNuevo: 'NUEVO', creadaAt: '2026-11-08T15:00:00Z' }, ...extra],
    pagina: 0, tamano: 100, total: 1 + extra.length,
  })

  it('muestra el historial real y cambia de estado refrescando los datos', async () => {
    let estado = 'NUEVO'
    const { api, usuario } = await entrar(TODOS, {
      'GET /api/incidentes/i-1': () => respuesta(200, incidente(estado)),
      'GET /api/incidentes/i-1/acciones': () => acciones(),
      'PATCH /api/incidentes/i-1/estado': () => { estado = 'EN_REVISION'; return respuesta(200, incidente(estado)) },
    }, '/incidentes/i-1')
    expect(await screen.findByText('Incidente registrado: INC-000001')).toBeInTheDocument()
    expect(screen.getByLabelText('Nuevo estado')).toHaveValue('EN_REVISION') // solo transiciones validas desde NUEVO
    await usuario.click(screen.getByRole('button', { name: 'Aplicar cambio' }))
    expect(await screen.findByText('Estado actualizado.')).toBeInTheDocument()
    expect(JSON.parse(api.llamadas.find((l) => l.clave === 'PATCH /api/incidentes/i-1/estado')!.init.body as string).estado).toBe('EN_REVISION')
    await waitFor(() => expect(api.cuenta('GET /api/incidentes/i-1')).toBeGreaterThan(1)) // se volvio a consultar
  })

  it('exige un motivo para cerrar y traduce el rechazo 409 del servidor', async () => {
    const { usuario } = await entrar(TODOS, {
      'GET /api/incidentes/i-1': () => respuesta(200, incidente('EN_TRATAMIENTO')),
      'GET /api/incidentes/i-1/acciones': () => acciones(),
      'PATCH /api/incidentes/i-1/estado': () => respuesta(409, { codigo: 'TRANSICION_INVALIDA', mensaje: 'x' }),
    }, '/incidentes/i-1')
    await screen.findByLabelText('Nuevo estado')
    await usuario.selectOptions(screen.getByLabelText('Nuevo estado'), 'CERRADO')
    await usuario.click(screen.getByRole('button', { name: 'Aplicar cambio' }))
    expect(await screen.findByText('Indique el motivo para cerrar el incidente.')).toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Motivo o detalle'), 'Resuelto')
    await usuario.click(screen.getByRole('button', { name: 'Aplicar cambio' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Ese cambio de estado no está permitido')
  })

  it('registra una accion de seguimiento y vacia el campo', async () => {
    const { api, usuario } = await entrar(TODOS, {
      'GET /api/incidentes/i-1': () => respuesta(200, incidente()),
      'GET /api/incidentes/i-1/acciones': () => acciones(),
      'POST /api/incidentes/i-1/acciones': () => respuesta(201, { id: 'a-2', actorId: 'u-1', accion: 'SEGUIMIENTO', detalle: 'Se aislo el equipo', estadoAnterior: null, estadoNuevo: null, creadaAt: '2026-11-08T16:00:00Z' }),
    }, '/incidentes/i-1')
    await usuario.type(await screen.findByLabelText('Detalle de la acción'), 'Se aisló el equipo')
    await usuario.click(screen.getByRole('button', { name: 'Agregar al historial' }))
    expect(await screen.findByText('Acción registrada.')).toBeInTheDocument()
    expect(screen.getByLabelText('Detalle de la acción')).toHaveValue('')
    expect(JSON.parse(api.llamadas.find((l) => l.clave === 'POST /api/incidentes/i-1/acciones')!.init.body as string)).toEqual({ detalle: 'Se aisló el equipo' })
  })

  it('codifica el id de la URL para que no altere la ruta de la peticion', async () => {
    const api = simularApi({
      'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
      'GET /api/auth/me': () => respuesta(200, perfilDe(TODOS)),
    })
    const usuario = userEvent.setup()
    const vista = await montar('/login')
    await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
    await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
    await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    await screen.findByRole('heading', { name: /Hola/ })
    await vista.router.navigate('/incidentes/..%2F..%2Fadmin')
    await screen.findByText(/No se pudo cargar el incidente/)
    expect(api.llamadas.some((l) => l.url.pathname.startsWith('/api/incidentes/..%2F..%2Fadmin'))).toBe(true)
    expect(api.llamadas.some((l) => l.url.pathname === '/api/admin')).toBe(false)
  })

  it('avisa cuando el historial tiene mas acciones de las mostradas', async () => {
    await entrar(TODOS, {
      'GET /api/incidentes/i-1': () => respuesta(200, incidente()),
      'GET /api/incidentes/i-1/acciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 100, total: 130 }),
    }, '/incidentes/i-1')
    expect(await screen.findByText('Mostrando 0 de 130 acciones.')).toBeInTheDocument()
  })

  it('sin permisos de edicion no ofrece cambiar estado ni registrar acciones', async () => {
    await entrar(['INCIDENTES_LEER'], {
      'GET /api/incidentes/i-1': () => respuesta(200, incidente()),
      'GET /api/incidentes/i-1/acciones': () => acciones(),
    }, '/incidentes/i-1')
    await screen.findByRole('heading', { name: 'Phishing a contabilidad' })
    expect(screen.queryByRole('button', { name: 'Aplicar cambio' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Agregar al historial' })).not.toBeInTheDocument()
  })

  it('un incidente de otra organizacion (404) muestra un error comprensible', async () => {
    await entrar(TODOS, { 'GET /api/incidentes/i-1': () => respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }), 'GET /api/incidentes/i-1/acciones': () => respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }) }, '/incidentes/i-1')
    expect(await screen.findByText(/No se pudo cargar el incidente/)).toBeInTheDocument()
  })

  it('las fechas siguen el idioma activo sin recargar', async () => {
    const { usuario } = await entrar(TODOS, {
      'GET /api/incidentes/i-1': () => respuesta(200, incidente()),
      'GET /api/incidentes/i-1/acciones': () => acciones(),
    }, '/incidentes/i-1')
    await screen.findByRole('heading', { name: 'Phishing a contabilidad' })
    expect(screen.getAllByText(/nov/i).length).toBeGreaterThan(0)
    // El layout tiene dos selectores (escritorio y movil, uno oculto por CSS): se usa el primero.
    await usuario.click(screen.getAllByRole('button', { name: /^Idioma:/ })[0])
    await usuario.click(screen.getByRole('menuitemradio', { name: 'English' }))
    expect(screen.getByText('Details')).toBeInTheDocument()
    expect(screen.getAllByText(/Nov 8, 2026/).length).toBeGreaterThan(0)
  })
})
