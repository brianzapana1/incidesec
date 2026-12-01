import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'
import type { Evidencia } from './types'

// Mocks de fetch con el contrato real de EvidenciaController: NO son pruebas contra Spring Boot.
const LEER = ['INCIDENTES_LEER', 'EVIDENCIAS_LEER']
const GESTIONAR = [...LEER, 'EVIDENCIAS_GESTIONAR']

const incidente = (estado = 'NUEVO') => ({
  id: 'i-1', codigo: 'INC-000001', titulo: 'Phishing a contabilidad', descripcion: 'Correo sospechoso', categoriaId: null,
  activoPrincipalId: null, responsableId: null, creadoPor: 'u-1', estado, abiertoAt: '2026-11-08T15:00:00Z', cerradoAt: null,
})
const SHA = 'a'.repeat(64)
const ev = (extra: Partial<Evidencia> = {}): Evidencia => ({
  id: 'e-1', incidenteId: 'i-1', nombreOriginal: 'captura.pdf', mime: 'application/pdf', tamanoBytes: 2048, sha256: SHA, estado: 'VIGENTE',
  subidaPor: 'u-1', subidaPorNombre: 'Ana Pérez', creadaAt: '2026-11-08T16:00:00Z', retencionHasta: null, ...extra,
})
const base = {
  'GET /api/incidentes/i-1': () => respuesta(200, incidente()),
  'GET /api/incidentes/i-1/acciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 100, total: 0 }),
}

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:evidencia')
  URL.revokeObjectURL = vi.fn()
})

async function entrar(permisos: string[], extra: Rutas, ruta = '/incidentes/i-1') {
  const api = simularApi({
    'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
    'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)),
    ...base,
    ...extra,
  })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate(ruta)
  await screen.findByRole('heading', { name: 'Phishing a contabilidad' })
  return { api, usuario, ...vista }
}

const archivo = (nombre = 'captura.pdf', tipo = 'application/pdf', contenido: BlobPart = '%PDF-1.7') => new File([contenido], nombre, { type: tipo })
const panel = () => screen.getByRole('region', { name: /Evidencias/ })

describe('evidencias en el detalle del incidente', () => {
  it('sin permiso de lectura no muestra el panel ni consulta la API', async () => {
    const { api } = await entrar(['INCIDENTES_LEER'], {})
    expect(screen.queryByRole('region', { name: /Evidencias/ })).not.toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.includes('/evidencias'))).toBe(false)
  })

  it('con lectura muestra solo las evidencias reales de la API, sin acciones de gestion', async () => {
    await entrar(LEER, { 'GET /api/incidentes/i-1/evidencias': () => respuesta(200, [ev(), ev({ id: 'e-2', nombreOriginal: 'auth.log', mime: 'text/plain', estado: 'RETENIDA', retencionHasta: '2027-01-01T00:00:00Z', subidaPorNombre: null })]) })
    const p = await screen.findByRole('region', { name: /Evidencias \(2\)/ })
    expect(within(p).getByText('captura.pdf')).toBeInTheDocument()
    expect(within(p).getByText('auth.log')).toBeInTheDocument()
    expect(within(p).getAllByText(SHA)).toHaveLength(2)
    expect(within(p).getAllByText('2 KB')).toHaveLength(2)
    expect(within(p).getByText(/Subida por Ana Pérez/)).toBeInTheDocument()
    expect(within(p).getByText(/Subida por usuario no disponible/)).toBeInTheDocument()
    expect(within(p).getByText(/Retenida/)).toBeInTheDocument()
    expect(within(p).queryByRole('button', { name: 'Agregar evidencia' })).not.toBeInTheDocument()
    expect(within(p).queryByLabelText('Estado de conservación')).not.toBeInTheDocument()
    expect(p.textContent).not.toMatch(/ruta|\.dat/i)
  })

  it('sin evidencias muestra un estado vacio; un error de la API se muestra traducido con reintento', async () => {
    let n = 0
    const { usuario } = await entrar(LEER, { 'GET /api/incidentes/i-1/evidencias': () => (n++ === 0 ? respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }) : respuesta(200, [])) })
    expect(await screen.findByText('No se encontró lo que busca.')).toBeInTheDocument()
    await usuario.click(within(panel()).getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByText('Este incidente aún no tiene evidencias.')).toBeInTheDocument()
  })

  it('sube un archivo como multipart, confirma y vuelve a leer la lista sin recargar', async () => {
    let lista: Evidencia[] = []
    let cuerpo: FormData | null = null
    const { usuario, api } = await entrar(GESTIONAR, {
      'GET /api/incidentes/i-1/evidencias': () => respuesta(200, lista),
      'POST /api/incidentes/i-1/evidencias': ({ init }) => { cuerpo = init.body as FormData; lista = [ev()]; return respuesta(201, ev()) },
    })
    await screen.findByText('Este incidente aún no tiene evidencias.')
    await usuario.upload(screen.getByTestId('evid-input'), archivo())
    expect(await screen.findByText('Evidencia registrada.')).toBeInTheDocument()
    expect(await screen.findByRole('region', { name: /Evidencias \(1\)/ })).toBeInTheDocument()
    expect((cuerpo as unknown as FormData).get('archivo')).toBeInstanceOf(File)
    const llamada = api.llamadas.find((l) => l.clave === 'POST /api/incidentes/i-1/evidencias')!
    expect((llamada.init.headers as Record<string, string>)['Content-Type']).toBeUndefined()
    expect(api.cuenta('POST /api/auth/login')).toBe(1)
  })

  it('rechaza en el cliente archivos vacios o mayores de 10 MB y no llama al servidor', async () => {
    const { usuario, api } = await entrar(GESTIONAR, { 'GET /api/incidentes/i-1/evidencias': () => respuesta(200, []) })
    await screen.findByText('Este incidente aún no tiene evidencias.')
    await usuario.upload(screen.getByTestId('evid-input'), archivo('vacio.txt', 'text/plain', ''))
    expect(await screen.findByText('El archivo está vacío.')).toBeInTheDocument()
    const grande = new File(['x'], 'grande.pdf', { type: 'application/pdf' })
    Object.defineProperty(grande, 'size', { value: 11 * 1024 * 1024 })
    await usuario.upload(screen.getByTestId('evid-input'), grande)
    expect(await screen.findByText('El archivo supera los 10 MB.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/incidentes/i-1/evidencias')).toBe(0)
  })

  it.each([
    [415, 'TIPO_NO_PERMITIDO', 'Formato no permitido. Use PDF, PNG, JPG, WebP, pcap o texto (txt, log, csv, json, eml); no se aceptan ejecutables ni scripts.'],
    [413, 'ARCHIVO_DEMASIADO_GRANDE', 'El archivo supera los 10 MB.'],
    [400, 'ARCHIVO_INVALIDO', 'El archivo está vacío o no es válido.'],
    [500, 'ALMACENAMIENTO_FALLIDO', 'No se pudo guardar la evidencia. Intente de nuevo.'],
    [503, 'ALMACENAMIENTO_NO_CONFIGURADO', 'El almacenamiento de archivos no está configurado en el servidor. Contacte al administrador del sistema.'],
    [403, 'ACCESO_DENEGADO', 'No tiene permiso para realizar esta acción.'],
    [404, 'NO_ENCONTRADO', 'No se encontró lo que busca.'],
    [409, 'INCIDENTE_CERRADO', 'El incidente está cerrado: reábralo para modificarlo.'],
  ])('traduce el error %i al subir', async (estado, codigo, texto) => {
    const { usuario } = await entrar(GESTIONAR, {
      'GET /api/incidentes/i-1/evidencias': () => respuesta(200, []),
      'POST /api/incidentes/i-1/evidencias': () => respuesta(estado, { codigo, mensaje: 'x' }),
    })
    await screen.findByText('Este incidente aún no tiene evidencias.')
    await usuario.upload(screen.getByTestId('evid-input'), archivo())
    expect(await screen.findByText(texto)).toBeInTheDocument()
  })

  it('en un incidente cerrado no ofrece agregar evidencias pero sigue mostrando las existentes', async () => {
    await entrar(GESTIONAR, {
      'GET /api/incidentes/i-1': () => respuesta(200, incidente('CERRADO')),
      'GET /api/incidentes/i-1/evidencias': () => respuesta(200, [ev()]),
    })
    const p = await screen.findByRole('region', { name: /Evidencias \(1\)/ })
    expect(within(p).queryByRole('button', { name: 'Agregar evidencia' })).not.toBeInTheDocument()
    expect(within(p).getByText(/reábralo para agregar evidencias/)).toBeInTheDocument()
    expect(within(p).getByText('captura.pdf')).toBeInTheDocument()
  })

  it('descarga con cookies (sin Authorization), verifica el SHA-256 localmente y avisa si no coincide', async () => {
    const contenido = 'contenido de la evidencia'
    const real = Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(contenido))), (b) => b.toString(16).padStart(2, '0')).join('')
    let sha = real
    const { usuario, api } = await entrar(LEER, {
      'GET /api/incidentes/i-1/evidencias': () => respuesta(200, [ev({ sha256: sha })]),
      'GET /api/incidentes/i-1/evidencias/e-1/archivo': () => new Response(contenido, { status: 200, headers: { 'Content-Type': 'application/octet-stream' } }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Descargar captura.pdf' }))
    expect(await screen.findByText(/La huella SHA-256 coincide/)).toBeInTheDocument()
    const llamada = api.llamadas.find((l) => l.clave === 'GET /api/incidentes/i-1/evidencias/e-1/archivo')!
    expect((llamada.init.headers as Record<string, string>).Authorization).toBeUndefined()
    expect(llamada.init.credentials).toBe('include')
    sha = 'b'.repeat(64) // el registro ya no coincide con el archivo
    api.mock.mockClear()
  })

  it('advierte cuando la huella descargada NO coincide con la registrada', async () => {
    const { usuario } = await entrar(LEER, {
      'GET /api/incidentes/i-1/evidencias': () => respuesta(200, [ev({ sha256: 'c'.repeat(64) })]),
      'GET /api/incidentes/i-1/evidencias/e-1/archivo': () => new Response('otro contenido', { status: 200 }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Descargar captura.pdf' }))
    expect(await screen.findByText(/NO coincide con la registrada/)).toBeInTheDocument()
  })

  it('traduce el fallo de integridad (500 EVIDENCIA_NO_DISPONIBLE) al descargar', async () => {
    const { usuario } = await entrar(LEER, {
      'GET /api/incidentes/i-1/evidencias': () => respuesta(200, [ev()]),
      'GET /api/incidentes/i-1/evidencias/e-1/archivo': () => respuesta(500, { codigo: 'EVIDENCIA_NO_DISPONIBLE', mensaje: 'x' }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Descargar captura.pdf' }))
    expect(await screen.findByText(/integridad no pudo verificarse/)).toBeInTheDocument()
  })

  it('cambia el estado de conservacion: retener con fecha futura y archivar', async () => {
    const cuerpos: Record<string, unknown>[] = []
    const { usuario } = await entrar(GESTIONAR, {
      'GET /api/incidentes/i-1/evidencias': () => respuesta(200, [ev()]),
      'PATCH /api/incidentes/i-1/evidencias/e-1/estado': ({ init }) => { const c = JSON.parse(init.body as string); cuerpos.push(c); return respuesta(200, ev({ estado: c.estado })) },
    })
    const sel = await screen.findByLabelText('Estado de conservación')
    const aplicar = screen.getByRole('button', { name: 'Aplicar' })
    expect(aplicar).toBeDisabled() // sin cambios
    await usuario.selectOptions(sel, 'RETENIDA')
    await usuario.type(screen.getByLabelText(/Retener hasta/), '2099-01-31')
    await usuario.click(aplicar)
    expect(await screen.findByText('Estado actualizado.')).toBeInTheDocument()
    expect(cuerpos[0].estado).toBe('RETENIDA')
    expect(new Date(String(cuerpos[0].retencionHasta)).getFullYear()).toBeGreaterThanOrEqual(2099)
    await usuario.selectOptions(screen.getByLabelText('Estado de conservación'), 'ARCHIVADA')
    await usuario.click(screen.getByRole('button', { name: 'Aplicar' }))
    await waitFor(() => expect(cuerpos).toHaveLength(2))
    expect(cuerpos[1].estado).toBe('ARCHIVADA')
    expect(cuerpos[1].retencionHasta).toBeUndefined()
  })

  it('cambia de idioma sin recargar y conserva las evidencias', async () => {
    const { usuario } = await entrar(GESTIONAR, { 'GET /api/incidentes/i-1/evidencias': () => respuesta(200, [ev()]) })
    await screen.findByRole('region', { name: /Evidencias \(1\)/ })
    await usuario.click(screen.getAllByRole('button', { name: /^Idioma:/ })[0])
    await usuario.click(screen.getByRole('menuitemradio', { name: 'English' }))
    const p = await screen.findByRole('region', { name: /Evidence \(1\)/ })
    expect(within(p).getByRole('button', { name: 'Add evidence' })).toBeInTheDocument()
    expect(within(p).getByText('captura.pdf')).toBeInTheDocument()
    expect(within(p).getAllByText('Current').length).toBeGreaterThan(0)
  })
})
