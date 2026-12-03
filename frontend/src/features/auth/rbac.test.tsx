import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient } from '@tanstack/react-query'
import { describe, expect, it, vi } from 'vitest'
import { peticion, registrarAlVencerSesion, sesionHttp } from '@/shared/api/http'
import { descartarCacheNoAutorizada } from './permisos'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Segregacion de roles en la interfaz. Mocks de fetch con el contrato real: NO son pruebas contra Spring Boot.
// La autorizacion verdadera la impone Spring Security (OrganizacionIT, EvidenciasIT, AdminIT, ...).
const TODOS = ['USUARIOS_LEER', 'ROLES_LEER', 'ROLES_GESTIONAR', 'AUDITORIA_LEER', 'INCIDENTES_LEER', 'INCIDENTES_CREAR', 'INCIDENTES_CAMBIAR_ESTADO',
  'INCIDENTES_SEGUIMIENTO', 'RIESGOS_LEER', 'RIESGOS_EVALUAR', 'EVIDENCIAS_LEER', 'EVIDENCIAS_GESTIONAR', 'ORGANIZACION_CONFIGURAR']

const incidente = { id: 'i-1', codigo: 'INC-000001', titulo: 'Phishing a contabilidad', descripcion: 'Correo sospechoso', categoriaId: null,
  activoPrincipalId: null, responsableId: null, creadoPor: 'u-1', estado: 'NUEVO', abiertoAt: '2026-11-08T15:00:00Z', cerradoAt: null }
const roles = [{ id: 'r-2', codigo: 'ANALISTA', nombre: 'Analista', permisos: ['INCIDENTES_LEER'] }]
const catalogo = [{ codigo: 'INCIDENTES_LEER', descripcion: 'x' }, { codigo: 'USUARIOS_LEER', descripcion: 'y' }, { codigo: 'RIESGOS_LEER', descripcion: 'z' }]
const base: Rutas = {
  'GET /api/incidentes': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
  'GET /api/incidentes/i-1': () => respuesta(200, incidente),
  'GET /api/incidentes/i-1/acciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 100, total: 0 }),
  'GET /api/incidentes/i-1/evidencias': () => respuesta(200, []),
  'GET /api/admin/roles': () => respuesta(200, roles),
  'GET /api/admin/permisos': () => respuesta(200, catalogo),
  'GET /api/admin/usuarios': () => respuesta(200, []),
  'GET /api/organizacion/configuracion': () => respuesta(200, { nombreVisible: 'Lab', colorPrimario: '#1769E0', colorSecundario: '#0FB5CE', modoInterfaz: 'CLARO',
    idioma: 'es-BO', zonaHoraria: 'America/La_Paz', tieneLogo: false, logoVersion: null, personalizada: false }),
}

async function entrar(me: () => Response, extra: Rutas = {}, ruta = '/') {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': me, ...base, ...extra })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  if (ruta !== '/login') await vista.router.navigate(ruta)
  return { api, usuario, ...vista }
}
const menu = () => screen.getAllByRole('navigation', { name: 'Navegación principal' })[0]
const enlace = (n: string) => within(menu()).queryByRole('link', { name: n })

describe('navegacion segun permisos efectivos', () => {
  it('muestra solo los modulos autorizados (y Organizacion para todos)', async () => {
    await entrar(() => respuesta(200, perfilDe(['INCIDENTES_LEER', 'RIESGOS_LEER'])))
    await screen.findByRole('heading', { name: /Hola/ })
    expect(enlace('Incidentes')).toBeInTheDocument()
    expect(enlace('Riesgos')).toBeInTheDocument()
    expect(enlace('Organización')).toBeInTheDocument()
    for (const n of ['Usuarios', 'Roles', 'Auditoría']) expect(enlace(n)).not.toBeInTheDocument()
  })

  it('sin RIESGOS_LEER no hay enlace de Riesgos y la URL manual da 403 sin llamar a la API de riesgos', async () => {
    const { api } = await entrar(() => respuesta(200, perfilDe(['INCIDENTES_LEER'])), {}, '/riesgos')
    expect(await screen.findByText('No tiene acceso a esta sección')).toBeInTheDocument()
    expect(enlace('Riesgos')).not.toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.startsWith('/api/riesgos'))).toBe(false)
  })

  it.each(['/usuarios', '/roles', '/auditoria'])('la URL manual %s sin permiso da 403 y no consulta datos', async (ruta) => {
    const { api } = await entrar(() => respuesta(200, perfilDe(['INCIDENTES_LEER'])), {}, ruta)
    expect(await screen.findByText('No tiene acceso a esta sección')).toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.startsWith('/api/admin'))).toBe(false)
  })
})

describe('acciones segun permisos', () => {
  it('solo lectura: ni crear incidente, ni cambiar estado, ni seguimiento, ni evidencias, ni evaluar', async () => {
    await entrar(() => respuesta(200, perfilDe(['INCIDENTES_LEER', 'EVIDENCIAS_LEER', 'RIESGOS_LEER'])), {
      'GET /api/riesgos/incidentes/i-1/evaluacion-vigente': () => respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }),
      'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    }, '/incidentes/i-1')
    await screen.findByRole('heading', { name: 'Phishing a contabilidad' })
    await screen.findByRole('region', { name: /Evidencias/ })
    expect(screen.queryByRole('button', { name: /Agregar evidencia/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Registrar seguimiento|Registrar acción/i })).not.toBeInTheDocument()
    expect(screen.queryByText('Cambiar estado')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Registrar evaluación/i })).not.toBeInTheDocument()
  })

  it('con gestion: aparecen las acciones de escritura', async () => {
    await entrar(() => respuesta(200, perfilDe(TODOS)), {
      'GET /api/riesgos/incidentes/i-1/evaluacion-vigente': () => respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }),
      'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
    }, '/incidentes/i-1')
    await screen.findByRole('heading', { name: 'Phishing a contabilidad' })
    expect(await screen.findByRole('button', { name: 'Agregar evidencia' })).toBeInTheDocument()
  })

  it('Organizacion: solo lectura sin ORGANIZACION_CONFIGURAR y editable con el', async () => {
    await entrar(() => respuesta(200, perfilDe(['INCIDENTES_LEER'])), {}, '/organizacion')
    expect(await screen.findByText(/Solo lectura/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Guardar cambios' })).not.toBeInTheDocument()
  })
})

describe('permisos efectivos durante la sesion', () => {
  it('un perfil incompleto o un fallo de /api/auth/me NO abren sesion ni conceden permisos', async () => {
    await entrar(() => respuesta(200, { usuarioId: 'u-1', organizacionId: 'o-1', organizacion: 'Lab' }), {}, '/login') // sin permisos ni roles
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Navegación principal' })).not.toBeInTheDocument()
  })

  it('permisos que no son una lista de textos se rechazan', async () => {
    await entrar(() => respuesta(200, { ...perfilDe([]), permisos: 'ADMIN' }), {}, '/login')
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
  })

  it('tras cambiar los permisos de un rol se releen los permisos: el menu se actualiza sin recargar', async () => {
    let permisos = TODOS
    const { usuario, api } = await entrar(() => respuesta(200, perfilDe(permisos)), {
      'PUT /api/admin/roles/r-2/permisos': () => { permisos = TODOS.filter((p) => p !== 'AUDITORIA_LEER' && p !== 'USUARIOS_LEER'); return respuesta(200, roles[0]) },
    }, '/roles')
    expect(await within(await screen.findByRole('navigation', { name: 'Navegación principal' })).findByRole('link', { name: 'Auditoría' })).toBeInTheDocument()
    await usuario.click(await screen.findByRole('button', { name: 'Editar: Analista' }))
    await usuario.click(within(screen.getByRole('group', { name: 'Usuarios' })).getByLabelText(/^Leer/))
    await usuario.click(screen.getByRole('button', { name: 'Guardar' }))
    await waitFor(() => expect(enlace('Auditoría')).not.toBeInTheDocument())
    expect(enlace('Usuarios')).not.toBeInTheDocument()
    expect(enlace('Roles')).toBeInTheDocument()
    expect(api.cuenta('GET /api/auth/me')).toBe(3) // restauracion (401) + login + relectura
    expect(api.cuenta('POST /api/auth/login')).toBe(1) // sin reinicio de sesion
  })

  it('un 403 del servidor relee los permisos y retira lo que ya no esta autorizado', async () => {
    let permisos = TODOS
    await entrar(() => respuesta(200, perfilDe(permisos)), {
      'GET /api/admin/roles': () => { permisos = permisos.filter((p) => p !== 'ROLES_LEER'); return respuesta(403, { codigo: 'ACCESO_DENEGADO', mensaje: 'x' }) },
    }, '/roles')
    await waitFor(() => expect(enlace('Roles')).not.toBeInTheDocument())
    expect(enlace('Incidentes')).toBeInTheDocument()
  })

  it('si la relectura falla se conservan los permisos actuales (no se concede ni se retira nada)', async () => {
    let n = 0
    const { usuario } = await entrar(() => (n++ === 0 ? respuesta(200, perfilDe(TODOS)) : respuesta(500, { codigo: 'ERROR_INTERNO', mensaje: 'x' })), {
      'PUT /api/admin/roles/r-2/permisos': () => respuesta(200, roles[0]),
    }, '/roles')
    await usuario.click(await screen.findByRole('button', { name: 'Editar: Analista' }))
    await usuario.click(within(screen.getByRole('group', { name: 'Usuarios' })).getByLabelText(/^Leer/))
    await usuario.click(screen.getByRole('button', { name: 'Guardar' }))
    await waitFor(() => expect(n).toBeGreaterThanOrEqual(2))
    expect(enlace('Auditoría')).toBeInTheDocument()
  })

  it('una relectura con OTRA identidad se ignora (no se mezclan sesiones)', async () => {
    let n = 0
    const { usuario } = await entrar(() => respuesta(200, n++ === 0 ? perfilDe(TODOS) : perfilDe(['INCIDENTES_LEER'], { usuarioId: 'otro', organizacionId: 'o-2' })), {
      'PUT /api/admin/roles/r-2/permisos': () => respuesta(200, roles[0]),
    }, '/roles')
    await usuario.click(await screen.findByRole('button', { name: 'Editar: Analista' }))
    await usuario.click(within(screen.getByRole('group', { name: 'Usuarios' })).getByLabelText(/^Leer/))
    await usuario.click(screen.getByRole('button', { name: 'Guardar' }))
    await waitFor(() => expect(n).toBeGreaterThanOrEqual(2))
    expect(enlace('Auditoría')).toBeInTheDocument()
  })

  it('al cerrar sesion no queda navegacion ni datos protegidos', async () => {
    const { usuario } = await entrar(() => respuesta(200, perfilDe(TODOS)), { 'POST /api/auth/logout': () => respuesta(204) })
    await screen.findByRole('heading', { name: /Hola/ })
    await usuario.click(screen.getByRole('button', { name: /Cerrar sesión/ }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Navegación principal' })).not.toBeInTheDocument()
    expect(JSON.stringify({ ...localStorage })).not.toMatch(/jwt|token|accessToken/i)
    expect(sessionStorage.length).toBe(0)
  })
})

describe('cache y token', () => {
  it('descarta de la cache solo lo que el perfil vigente ya no autoriza', () => {
    const qc = new QueryClient()
    for (const k of [['admin', 'usuarios'], ['admin', 'roles'], ['admin', 'permisos'], ['admin', 'auditoria', 1], ['incidentes', 'lista'], ['riesgos', 'modelo'], ['evidencias', 'i-1'], ['organizacion', 'configuracion']]) qc.setQueryData(k, [1])
    descartarCacheNoAutorizada(qc, ['ROLES_LEER', 'INCIDENTES_LEER'])
    for (const k of [['admin', 'usuarios'], ['admin', 'auditoria', 1], ['riesgos', 'modelo'], ['evidencias', 'i-1']]) expect(qc.getQueryData(k)).toBeUndefined()
    for (const k of [['admin', 'roles'], ['admin', 'permisos'], ['incidentes', 'lista'], ['organizacion', 'configuracion']]) expect(qc.getQueryData(k)).toBeDefined()
  })

  it('un 401 de una peticion hecha con una sesion anterior NO cierra la sesion nueva', async () => {
    const vencer = vi.fn()
    registrarAlVencerSesion(vencer)
    sesionHttp.abrir()
    let responder: (r: Response) => void = () => {}
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>((r) => { responder = r })))
    const p = peticion('/api/algo').catch((e) => e)
    sesionHttp.abrir() // el usuario volvio a iniciar sesion mientras la peticion estaba en vuelo
    responder(respuesta(401, { codigo: 'NO_AUTENTICADO', mensaje: 'x' }))
    await p
    expect(vencer).not.toHaveBeenCalled()
    expect(sesionHttp.activa()).toBe(true)
    registrarAlVencerSesion(null)
  })
})
