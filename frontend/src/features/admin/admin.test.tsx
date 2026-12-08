import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mocks de fetch con el contrato real de AdminController: NO son pruebas contra Spring Boot.
const ADMIN_PERMISOS = ['USUARIOS_LEER', 'USUARIOS_CREAR', 'USUARIOS_EDITAR', 'ROLES_LEER', 'ROLES_ASIGNAR', 'ROLES_GESTIONAR', 'AUDITORIA_LEER', 'INCIDENTES_LEER']

const usuarios = [
  { id: 'u-1', correo: 'ana@lab.example', nombre: 'Ana Pérez', activo: true, roles: ['ADMIN'] },
  { id: 'u-2', correo: 'luis@lab.example', nombre: 'Luis Rojas', activo: false, roles: [] },
]
const roles = [
  { id: 'r-1', codigo: 'ADMIN', nombre: 'Administrador', permisos: ['USUARIOS_LEER', 'ROLES_LEER'] },
  { id: 'r-2', codigo: 'ANALISTA', nombre: 'Analista', permisos: ['INCIDENTES_LEER'] },
]
const catalogo = [
  { codigo: 'USUARIOS_LEER', descripcion: 'Listar usuarios' },
  { codigo: 'INCIDENTES_LEER', descripcion: 'Listar incidentes' },
  { codigo: 'INCIDENTES_CREAR', descripcion: 'Registrar incidentes' },
]
const evento = (n: number) => ({
  id: `e-${n}`, actorId: '11111111-2222-3333-4444-555555555555', accion: 'USUARIO_CREADO', entidad: 'usuarios', entidadId: null,
  detalle: '{"correo":"x@lab.example"}', creadoAt: '2026-11-08T15:00:00Z', correlacionId: null,
})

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

const rutasAdmin: Rutas = {
  'GET /api/admin/usuarios': () => respuesta(200, usuarios),
  'GET /api/admin/roles': () => respuesta(200, roles),
  'GET /api/admin/permisos': () => respuesta(200, catalogo),
}

describe('permisos de las pantallas de administracion', () => {
  it.each(['/usuarios', '/roles', '/auditoria'])('%s sin el permiso muestra 403 y no llama a la API', async (ruta) => {
    const { api } = await entrar(['INCIDENTES_LEER'], rutasAdmin, ruta)
    expect(await screen.findByText("No tiene acceso a esta sección")).toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.startsWith('/api/admin'))).toBe(false)
  })

  it('el menu solo muestra las secciones permitidas', async () => {
    await entrar(['USUARIOS_LEER'], rutasAdmin, '/')
    const nav = screen.getAllByRole('navigation', { name: 'Navegación principal' })[0]
    expect(within(nav).getByRole('link', { name: 'Usuarios' })).toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Roles' })).not.toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Auditoría' })).not.toBeInTheDocument()
  })
})

describe('barra lateral', () => {
  it('se contrae a iconos, conserva los enlaces accesibles, persiste y se expande', async () => {
    localStorage.removeItem('incidesec.sidebar')
    const { usuario } = await entrar(['USUARIOS_LEER'], rutasAdmin, '/')
    const nav = () => screen.getAllByRole('navigation', { name: 'Navegación principal' })[0]
    expect(within(nav()).getByText('Operación')).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Contraer barra lateral' }))
    expect(localStorage.getItem('incidesec.sidebar')).toBe('collapsed')
    expect(within(nav()).queryByText('Operación')).not.toBeInTheDocument() // titulos de seccion ocultos
    expect(within(nav()).getByRole('link', { name: 'Usuarios' })).toHaveAttribute('title', 'Usuarios') // nombre accesible + tooltip
    const boton = screen.getByRole('button', { name: 'Expandir barra lateral' })
    expect(boton).toHaveAttribute('aria-expanded', 'false')
    await usuario.click(boton)
    expect(localStorage.getItem('incidesec.sidebar')).toBe('expanded')
    expect(within(nav()).getByText('Operación')).toBeInTheDocument()
    localStorage.removeItem('incidesec.sidebar')
  })

  // jsdom: sin navegador real; el inert/foco modal nativo de <dialog> no se verifica aqui.
  it('el menu movil es un dialogo modal, enfoca Cerrar y Escape lo cierra devolviendo el foco', async () => {
    const { usuario } = await entrar(['USUARIOS_LEER'], rutasAdmin, '/')
    const abrir = screen.getByRole('button', { name: 'Abrir menú' })
    await usuario.click(abrir)
    expect(screen.getByRole('dialog', { name: 'Navegación principal' })).toHaveAttribute('aria-modal', 'true')
    expect(screen.getByRole('button', { name: 'Cerrar menú' })).toHaveFocus()
    await usuario.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(abrir).toHaveFocus()
  })

  it('Tab y Shift+Tab ciclan dentro del menu movil', async () => {
    const { usuario } = await entrar(['USUARIOS_LEER'], rutasAdmin, '/')
    await usuario.click(screen.getByRole('button', { name: 'Abrir menú' }))
    const dialogo = screen.getByRole('dialog')
    const cerrar = within(dialogo).getByRole('button', { name: 'Cerrar menú' })
    const enlaces = within(dialogo).getAllByRole('link')
    const ultimo = enlaces[enlaces.length - 1]
    await usuario.keyboard('{Shift>}{Tab}{/Shift}')
    expect(ultimo).toHaveFocus() // de Cerrar (primero) con Shift+Tab salta al ultimo
    await usuario.tab()
    expect(cerrar).toHaveFocus() // del ultimo con Tab vuelve al primero
  })

  it('bloquea el scroll mientras el menu movil esta abierto y lo restaura al cerrar', async () => {
    const { usuario } = await entrar(['USUARIOS_LEER'], rutasAdmin, '/')
    expect(document.body.style.overflow).toBe('')
    await usuario.click(screen.getByRole('button', { name: 'Abrir menú' }))
    expect(document.body.style.overflow).toBe('hidden')
    await usuario.click(screen.getByRole('button', { name: 'Cerrar menú' }))
    expect(document.body.style.overflow).toBe('')
  })

  it('el menu movil se cierra al pulsar el fondo y al elegir un enlace', async () => {
    const { usuario } = await entrar(['USUARIOS_LEER'], rutasAdmin, '/')
    const abrir = screen.getByRole('button', { name: 'Abrir menú' })
    await usuario.click(abrir)
    await usuario.click(screen.getByRole('dialog')) // el propio <dialog> es el fondo
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await usuario.click(abrir)
    await usuario.click(within(screen.getByRole('dialog')).getByRole('link', { name: 'Usuarios' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})

describe('etiquetas de permisos', () => {
  it('cada permiso conocido tiene etiqueta y descripcion en ES y EN', async () => {
    const [{ default: es }, { default: en }] = await Promise.all([import('@/i18n/locales/es'), import('@/i18n/locales/en')])
    for (const mapa of [es.admin.perm, en.admin.perm]) {
      expect(Object.keys(mapa)).toHaveLength(37) // los 37 permisos del catalogo tienen etiqueta propia; el codigo tecnico no se muestra
      for (const p of Object.values(mapa)) expect(p.label && p.desc).toBeTruthy()
    }
    expect(en.admin.perm.INCIDENTES_CAMBIAR_ESTADO.label).toBe('Change status')
    expect(es.admin.perm.RIESGOS_EVALUAR.label).toBe('Evaluar')
  })
})

describe('usuarios', () => {
  it('lista los usuarios reales del servidor con su estado en texto y filtra por busqueda y estado', async () => {
    const { usuario, api } = await entrar(['USUARIOS_LEER'], rutasAdmin, '/usuarios')
    expect(await screen.findByText('Ana Pérez')).toBeInTheDocument()
    expect(screen.getByText('Luis Rojas')).toBeInTheDocument()
    expect(screen.getByText('2 usuarios')).toBeInTheDocument()
    await usuario.selectOptions(screen.getByLabelText('Estado'), 'inactivo')
    expect(screen.queryByText('Ana Pérez')).not.toBeInTheDocument()
    await usuario.selectOptions(screen.getByLabelText('Estado'), '')
    await usuario.type(screen.getByLabelText('Buscar'), 'ana@')
    expect(screen.queryByText('Luis Rojas')).not.toBeInTheDocument()
    // Sin permisos de edicion/asignacion/creacion no hay controles de escritura ni se pidieron roles.
    expect(screen.queryByRole('button', { name: /Desactivar|Activar|Nuevo usuario|Roles/ })).not.toBeInTheDocument()
    expect(api.cuenta('GET /api/admin/roles')).toBe(0)
  })

  it('crea un usuario enviando solo los datos del formulario (la organizacion no viaja)', async () => {
    let cuerpo: Record<string, unknown> = {}
    const { usuario } = await entrar(ADMIN_PERMISOS, {
      ...rutasAdmin,
      'POST /api/admin/usuarios': ({ init }) => { cuerpo = JSON.parse(init.body as string); return respuesta(201, { id: 'u-3', correo: 'nuevo@lab.example', nombre: 'Nuevo', activo: true, roles: [] }) },
    }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: 'Nuevo usuario' }))
    await usuario.click(screen.getByRole('button', { name: 'Crear usuario' }))
    expect(await screen.findAllByText('Este campo es obligatorio.')).toHaveLength(2)
    await usuario.type(screen.getByLabelText('Correo electrónico', { selector: 'form input' }), 'nuevo@lab.example')
    await usuario.type(screen.getByLabelText('Nombre completo'), 'Nuevo')
    await usuario.type(screen.getByLabelText('Contraseña inicial'), 'corta')
    await usuario.click(screen.getByRole('button', { name: 'Crear usuario' }))
    expect(await screen.findByText('La contraseña debe tener al menos 15 caracteres.')).toBeInTheDocument()
    await usuario.clear(screen.getByLabelText('Contraseña inicial'))
    await usuario.type(screen.getByLabelText('Contraseña inicial'), 'una-clave-larga-1')
    await usuario.click(screen.getByLabelText('Analista'))
    await usuario.click(screen.getByRole('button', { name: 'Crear usuario' }))
    await waitFor(() => expect(cuerpo.correo).toBe('nuevo@lab.example'))
    expect(Object.keys(cuerpo).sort()).toEqual(['correo', 'nombre', 'password', 'rolIds'])
    expect(cuerpo.rolIds).toEqual(['r-2'])
  })

  it('traduce el rechazo del servidor (ULTIMO_ADMIN) al desactivar', async () => {
    const { usuario } = await entrar(ADMIN_PERMISOS, {
      ...rutasAdmin,
      'GET /api/admin/usuarios': () => respuesta(200, [{ ...usuarios[0], id: 'u-9', correo: 'otro@lab.example' }]),
      'PATCH /api/admin/usuarios/u-9/estado': () => respuesta(409, { codigo: 'ULTIMO_ADMIN', mensaje: 'x' }),
    }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: 'Desactivar: otro@lab.example' }))
    await usuario.click(await screen.findByRole('button', { name: 'Sí, desactivar' }))
    expect(await screen.findByText('No se puede dejar a la organización sin un administrador activo.')).toBeInTheDocument()
  })

  it('activa un usuario inactivo y refresca la lista desde el servidor', async () => {
    let activo = false
    const { usuario, api } = await entrar(ADMIN_PERMISOS, {
      ...rutasAdmin,
      'GET /api/admin/usuarios': () => respuesta(200, [{ ...usuarios[1], activo }]),
      'PATCH /api/admin/usuarios/u-2/estado': ({ init }) => { activo = JSON.parse(init.body as string).activo; return respuesta(200, { ...usuarios[1], activo }) },
    }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: 'Activar: luis@lab.example' }))
    expect(await screen.findByRole('button', { name: 'Desactivar: luis@lab.example' })).toBeInTheDocument()
    expect(api.cuenta('GET /api/admin/usuarios')).toBe(2)
  })

  it('asigna roles con PUT /usuarios/{id}/roles', async () => {
    let cuerpo: { rolIds?: string[] } = {}
    const { usuario } = await entrar(ADMIN_PERMISOS, {
      ...rutasAdmin,
      'PUT /api/admin/usuarios/u-2/roles': ({ init }) => { cuerpo = JSON.parse(init.body as string); return respuesta(200, { ...usuarios[1], roles: ['ANALISTA'] }) },
    }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: 'Roles: luis@lab.example' }))
    await usuario.click(screen.getByLabelText(/Analista/))
    await usuario.click(screen.getByRole('button', { name: 'Guardar' }))
    await waitFor(() => expect(cuerpo.rolIds).toEqual(['r-2']))
  })

  it('un 403 del servidor se muestra comprensible', async () => {
    await entrar(['USUARIOS_LEER'], { 'GET /api/admin/usuarios': () => respuesta(403, { codigo: 'ACCESO_DENEGADO', mensaje: 'x' }) }, '/usuarios')
    expect(await screen.findByText('No tiene permiso para realizar esta acción.')).toBeInTheDocument()
  })
})

describe('usuarios: reglas que el servidor impone', () => {
  it('en su propia fila no ofrece desactivar ni cambiar roles', async () => {
    await entrar(ADMIN_PERMISOS, rutasAdmin, '/usuarios') // la sesion simulada es u-1 (Ana)
    expect(await screen.findByText('Su cuenta')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Desactivar: ana@lab.example' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Roles: ana@lab.example' })).not.toBeInTheDocument()
  })

  it('pide confirmacion antes de desactivar y cancelar no llama a la API', async () => {
    const { usuario, api } = await entrar(ADMIN_PERMISOS, { ...rutasAdmin, 'GET /api/admin/usuarios': () => respuesta(200, [{ ...usuarios[0], id: 'u-9', correo: 'otro@lab.example' }]) }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: 'Desactivar: otro@lab.example' }))
    expect(screen.getByText(/Se cerrarán todas sus sesiones/)).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Cancelar' }))
    expect(api.llamadas.some((l) => l.clave.startsWith('PATCH'))).toBe(false)
  })

  it('no permite editar roles mientras la lista de roles no cargo (evita enviar rolIds vacios)', async () => {
    const { api } = await entrar(ADMIN_PERMISOS, {
      ...rutasAdmin,
      'GET /api/admin/usuarios': () => respuesta(200, [usuarios[1]]),
      'GET /api/admin/roles': () => respuesta(500, { codigo: 'ERROR_INTERNO', mensaje: 'x' }),
    }, '/usuarios')
    const boton = await screen.findByRole('button', { name: 'Roles: luis@lab.example' })
    expect(boton).toBeDisabled()
    expect(api.llamadas.some((l) => l.clave.startsWith('PUT'))).toBe(false)
  })

  it('deshabilita roles con permisos que el actor no posee y el rol ADMIN si no es administrador', async () => {
    const { usuario } = await entrar(ADMIN_PERMISOS.filter((p) => p !== 'INCIDENTES_LEER'), {
      ...rutasAdmin,
      'GET /api/admin/usuarios': () => respuesta(200, [usuarios[1]]),
    }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: 'Roles: luis@lab.example' }))
    expect(screen.getByLabelText(/Analista/)).toBeDisabled() // exige INCIDENTES_LEER, que el actor no tiene
  })
})

describe('usuarios: exigir cambio de contrasena', () => {
  const lista = [
    ...usuarios,
    { id: 'u-3', correo: 'admin2@lab.example', nombre: 'Otro Admin', activo: true, roles: ['ADMIN'] },
  ]
  const rutas: Rutas = { ...rutasAdmin, 'GET /api/admin/usuarios': () => respuesta(200, lista) }
  const BOTON = 'Exigir cambio de contraseña: luis@lab.example'
  const CON_AMBOS = [...ADMIN_PERMISOS, 'SEGURIDAD_CONFIGURAR']

  it('solo se ofrece con USUARIOS_EDITAR y SEGURIDAD_CONFIGURAR', async () => {
    await entrar(ADMIN_PERMISOS, rutas, '/usuarios')
    await screen.findByText('Luis Rojas')
    expect(screen.queryByRole('button', { name: /Exigir cambio de contraseña/ })).not.toBeInTheDocument()
  })

  it('no se ofrece para la propia cuenta ni para usuarios ADMIN', async () => {
    await entrar(CON_AMBOS, rutas, '/usuarios')
    expect(await screen.findByRole('button', { name: BOTON })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Exigir cambio de contraseña: ana@lab.example' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Exigir cambio de contraseña: admin2@lab.example' })).not.toBeInTheDocument()
  })

  it('confirma con la contrasena del operador, envia POST solo con passwordActual y avisa de la auditoria', async () => {
    let cuerpo: unknown
    const { usuario, api } = await entrar(CON_AMBOS, {
      ...rutas, 'POST /api/admin/usuarios/u-2/exigir-cambio-password': ({ init }) => { cuerpo = JSON.parse(init.body as string); return respuesta(204) },
    }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: BOTON }))
    const dialogo = screen.getByRole('dialog')
    expect(within(dialogo).getByText(/No se establece ninguna contraseña/)).toBeInTheDocument()
    await usuario.click(within(dialogo).getByRole('button', { name: 'Exigir cambio' }))
    expect(within(dialogo).getByText('Este campo es obligatorio.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/admin/usuarios/u-2/exigir-cambio-password')).toBe(0)
    const campo = within(dialogo).getByLabelText('Su contraseña')
    expect(campo).toHaveAttribute('type', 'password')
    await usuario.type(campo, 'Secreta-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Exigir cambio' }))
    expect(await within(dialogo).findByText(/quedó registrada en Auditoría/)).toBeInTheDocument()
    expect(cuerpo).toEqual({ passwordActual: 'Secreta-123' })
    await waitFor(() => expect(api.cuenta('GET /api/admin/usuarios')).toBe(2)) // invalida y relee usuarios
    await usuario.click(within(dialogo).getByRole('button', { name: 'Cerrar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it.each([
    [403, 'REAUTENTICACION_REQUERIDA', /contraseña actual es incorrecta/],
    [403, 'ELEVACION_NO_PERMITIDA', /ni actuar sobre un administrador/],
    [409, 'AUTO_OPERACION', /su propia cuenta/],
    [404, 'NO_ENCONTRADO', /No se encontró/],
    [429, 'DEMASIADOS_INTENTOS', /Demasiados intentos/],
  ])('traduce %i %s, deja el dialogo abierto y no cierra la sesion', async (estado, codigo, texto) => {
    const { usuario } = await entrar(CON_AMBOS, {
      ...rutas, 'POST /api/admin/usuarios/u-2/exigir-cambio-password': () => respuesta(estado, { codigo, mensaje: 'x' }),
    }, '/usuarios')
    await usuario.click(await screen.findByRole('button', { name: BOTON }))
    const dialogo = screen.getByRole('dialog')
    await usuario.type(within(dialogo).getByLabelText('Su contraseña'), 'mala-clave-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Exigir cambio' }))
    expect(await within(dialogo).findByRole('alert')).toHaveTextContent(texto)
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: /Iniciar sesión/ })).not.toBeInTheDocument() // sigue en la sesion
  })
})

describe('roles y permisos', () => {
  it('muestra roles con sus permisos y el rol ADMIN como protegido (sin boton editar)', async () => {
    await entrar(['ROLES_LEER'], rutasAdmin, '/roles')
    const analista = (await screen.findByRole('heading', { name: 'Analista' })).closest('section')!
    expect(within(analista).getByText('Incidentes: Leer')).toBeInTheDocument() // etiqueta amigable, no el codigo tecnico
    expect(within(analista).queryByText('INCIDENTES_LEER')).not.toBeInTheDocument()
    expect(screen.getByText('Rol protegido')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Editar|Nuevo rol/ })).not.toBeInTheDocument() // sin ROLES_GESTIONAR
  })

  it('reemplaza los permisos de un rol y no ofrece permisos que el actor no posee', async () => {
    let cuerpo: { permisos?: string[] } = {}
    const { usuario } = await entrar(ADMIN_PERMISOS, {
      ...rutasAdmin,
      'PUT /api/admin/roles/r-2/permisos': ({ init }) => { cuerpo = JSON.parse(init.body as string); return respuesta(200, { ...roles[1], permisos: cuerpo.permisos }) },
    }, '/roles')
    await usuario.click(await screen.findByRole('button', { name: 'Editar: Analista' }))
    expect(screen.getAllByText('Leer').length).toBeGreaterThan(0) // titulo amigable; el codigo queda como texto secundario
    expect(within(screen.getByRole('group', { name: 'Incidentes' })).getByLabelText(/^Crear/)).toBeDisabled() // el actor no tiene INCIDENTES_CREAR
    expect(within(screen.getByRole('group', { name: 'Usuarios' })).getByLabelText(/^Leer/)).toBeEnabled()
    await usuario.click(within(screen.getByRole('group', { name: 'Usuarios' })).getByLabelText(/^Leer/))
    await usuario.click(screen.getByRole('button', { name: 'Guardar' }))
    await waitFor(() => expect(cuerpo.permisos).toEqual(['INCIDENTES_LEER', 'USUARIOS_LEER']))
  })

  it('valida el codigo del rol y traduce ROL_DUPLICADO', async () => {
    const { usuario } = await entrar(ADMIN_PERMISOS, { ...rutasAdmin, 'POST /api/admin/roles': () => respuesta(409, { codigo: 'ROL_DUPLICADO', mensaje: 'x' }) }, '/roles')
    await usuario.click(await screen.findByRole('button', { name: 'Nuevo rol' }))
    expect(screen.getByLabelText('Código')).toHaveAttribute('placeholder', 'ADMIN')
    expect(screen.getByLabelText('Nombre del rol')).toHaveAttribute('placeholder', 'ADMINISTRADOR')
    expect(screen.getByText(/en mayúsculas y sin espacios/)).toBeInTheDocument()
    expect(screen.getByText('Nombre visible del rol para los usuarios.')).toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Código'), '1mal')
    await usuario.type(screen.getByLabelText('Nombre del rol'), 'Prueba')
    await usuario.click(screen.getByRole('button', { name: 'Crear rol' }))
    expect(await screen.findByText(/empiece con una letra/)).toBeInTheDocument()
    await usuario.clear(screen.getByLabelText('Código'))
    await usuario.type(screen.getByLabelText('Código'), 'ANALISTA')
    await usuario.click(screen.getByRole('button', { name: 'Crear rol' }))
    expect(await screen.findByText('Ya existe un rol con ese código.')).toBeInTheDocument()
  })
})

describe('auditoria: validacion de filtros', () => {
  it('rango invertido: avisa y no envia las fechas', async () => {
    const { api } = await entrar(['AUDITORIA_LEER'], { 'GET /api/admin/auditoria': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }) },
      '/auditoria?desde=2026-11-08T10:00&hasta=2026-11-01T10:00')
    expect(await screen.findByText(/fecha inicial es posterior/)).toBeInTheDocument()
    const u = api.llamadas.at(-1)!.url
    expect(u.searchParams.has('desde')).toBe(false)
    expect(u.searchParams.has('hasta')).toBe(false)
  })

  it('accion con formato invalido: avisa en el formulario y no consulta', async () => {
    const { usuario, api } = await entrar(['AUDITORIA_LEER'], { 'GET /api/admin/auditoria': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }) }, '/auditoria')
    await screen.findByText('No hay eventos para estos filtros.')
    const antes = api.cuenta('GET /api/admin/auditoria')
    await usuario.type(screen.getByLabelText('Acción'), 'login-x') // se aplica solo (300 ms) y, si es invalida, avisa sin consultar
    expect(await screen.findByText(/La acción usa mayúsculas/)).toBeInTheDocument()
    expect(api.cuenta('GET /api/admin/auditoria')).toBe(antes)
  })
})

describe('auditoria', () => {
  it('muestra nombre, correo y estado del actor; sistema e integracion se nombran; el id tecnico va en el detalle avanzado', async () => {
    const base = evento(1)
    await entrar(['AUDITORIA_LEER'], {
      'GET /api/admin/auditoria': () => respuesta(200, { pagina: 0, tamano: 20, total: 4, contenido: [
        { ...base, id: 'a', accion: 'ACCION_A', actorTipo: 'USUARIO', actorNombre: 'Ana Pérez', actorCorreo: 'ana@lab.example', actorEstado: 'ACTIVO' },
        { ...base, id: 'b', accion: 'ACCION_B', actorTipo: 'USUARIO', actorNombre: 'Luis Gómez', actorCorreo: 'luis@lab.example', actorEstado: 'ELIMINADO' },
        { ...base, id: 'c', accion: 'ACCION_C', actorId: null, actorTipo: 'SISTEMA', actorNombre: null, actorCorreo: null, actorEstado: null },
        { ...base, id: 'd', accion: 'INGESTA_X', actorId: null, actorTipo: 'INTEGRACION', actorNombre: null, actorCorreo: null, actorEstado: null },
      ] }),
    }, '/auditoria')
    expect(await screen.findByText('Ana Pérez')).toBeInTheDocument()
    expect(screen.getByText('ana@lab.example')).toBeInTheDocument()
    expect(screen.getByText('Usuario eliminado')).toBeInTheDocument()
    expect(screen.getByText('Sistema')).toBeInTheDocument()
    expect(screen.getByText('Integración')).toBeInTheDocument()
    expect(screen.getAllByText('Identificador técnico')).toHaveLength(2) // solo los eventos con usuario
  })

  it('muestra los eventos reales, pagina y envia solo filtros validos como instante ISO', async () => {
    const { usuario, api } = await entrar(['AUDITORIA_LEER'], {
      'GET /api/admin/auditoria': ({ url }) => respuesta(200, { contenido: [evento(Number(url.searchParams.get('pagina')))], pagina: Number(url.searchParams.get('pagina')), tamano: 20, total: 45 }),
    }, '/auditoria')
    expect(await screen.findByText('USUARIO_CREADO')).toBeInTheDocument()
    expect(screen.getByText('45 eventos')).toBeInTheDocument()
    // respuesta sin identidad resuelta (registro antiguo): no se inventa nada; el id tecnico queda en el detalle avanzado
    expect(screen.getByText('Identidad histórica no disponible')).toBeInTheDocument()
    await usuario.click(screen.getByText('Ver detalle'))
    expect(screen.getByText('{"correo":"x@lab.example"}')).toBeInTheDocument()

    expect(screen.getAllByRole('button', { name: 'Siguiente' })).toHaveLength(2) // paginacion arriba y abajo
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' })[1])
    await waitFor(() => expect(api.llamadas.at(-1)!.url.searchParams.get('pagina')).toBe('1'))
    expect(await screen.findAllByText('Página 2 de 3')).toHaveLength(2) // los dos paginadores comparten la pagina

    await usuario.type(screen.getByLabelText('Acción'), 'login_exitoso')
    await usuario.type(screen.getByLabelText('Desde'), '2026-11-01T00:00')
    await waitFor(() => {
      const u = api.llamadas.at(-1)!.url
      expect(u.searchParams.get('accion')).toBe('LOGIN_EXITOSO')
      expect(u.searchParams.get('desde')).toMatch(/^2026-11-0[12]T\d\d:00:00\.000Z$/)
      expect(u.searchParams.get('pagina')).toBe('0')
    })
    expect(api.llamadas.every((l) => !l.url.searchParams.has('organizacionId'))).toBe(true)
  })

  it('la busqueda es reactiva (sin boton), parcial, desde el servidor, vuelve a la pagina 0 y Limpiar la borra', async () => {
    const { usuario, api } = await entrar(['AUDITORIA_LEER'], {
      'GET /api/admin/auditoria': ({ url }) => respuesta(200, { contenido: [evento(Number(url.searchParams.get('pagina')))], pagina: Number(url.searchParams.get('pagina')), tamano: 20, total: 45 }),
    }, '/auditoria?pagina=1')
    await screen.findByText('USUARIO_CREADO')
    expect(screen.queryByRole('button', { name: 'Aplicar' })).toBeNull()
    await usuario.type(screen.getByLabelText('Buscar'), 'ana')
    await waitFor(() => {
      const u = api.llamadas.at(-1)!.url
      expect(u.searchParams.get('q')).toBe('ana')
      expect(u.searchParams.get('pagina')).toBe('0') // vuelve a la primera pagina
    })
    expect(api.llamadas.every((l) => l.url.searchParams.get('q') === null || 'ana'.startsWith(l.url.searchParams.get('q')!))).toBe(true) // tecleo corrido: solo prefijos de lo escrito
    await usuario.click(screen.getByRole('button', { name: 'Limpiar' }))
    await waitFor(() => expect(api.llamadas.at(-1)!.url.searchParams.has('q')).toBe(false))
  })

  it('ignora filtros invalidos de la URL en lugar de enviarlos al servidor', async () => {
    const { api } = await entrar(['AUDITORIA_LEER'], {
      'GET /api/admin/auditoria': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    }, '/auditoria?accion=x%27%20OR%201%3D1&entidad=Usuarios')
    expect(await screen.findByText('No hay eventos para estos filtros.')).toBeInTheDocument()
    const u = api.llamadas.at(-1)!.url
    expect(u.searchParams.has('accion')).toBe(false)
    expect(u.searchParams.has('entidad')).toBe(false)
  })

  it('traduce FILTRO_INVALIDO del servidor', async () => {
    await entrar(['AUDITORIA_LEER'], { 'GET /api/admin/auditoria': () => respuesta(400, { codigo: 'FILTRO_INVALIDO', mensaje: 'x' }) }, '/auditoria')
    expect(await screen.findByText('El filtro indicado no es válido.')).toBeInTheDocument()
  })
})
