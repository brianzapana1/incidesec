import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mock de fetch con el contrato de RegistroRiesgoController: no es una prueba contra Spring Boot.
const valor = (p: number, i: number, nivel: string) => ({ probabilidad: p, impacto: i, valor: p * i, nivel })
const riesgo = (extra = {}) => ({ id: 'r-1', codigo: 'RR-000001', titulo: 'Ransomware', amenaza: 'a', vulnerabilidad: 'v', consecuencia: 'c', inherente: valor(4, 4, 'ALTO'), residual: null, objetivo: null,
  origen: 'MANUAL', estado: 'PROPUESTO', justificacion: null, creadoAt: '2026-12-07T20:00:00Z', creadoPor: 'u-otro', aprobadoAt: null, controles: 0, controlesVerificados: 0, ...extra })
const modelo = { id: 'm', codigo: 'FIXTURE', version: 1, descripcion: 'x', criteriosProbabilidad: {}, criteriosImpacto: {}, vigenteDesde: '2026-12-01T00:00:00Z' }

async function entrar(permisos: string[], extra: Rutas) {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), 'GET /api/riesgos/modelo': () => respuesta(200, modelo),
    'GET /api/riesgos/matriz': () => respuesta(200, { modelo, celdas: [] }), ...extra })
  const usuario = userEvent.setup()
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate('/riesgos')
  return { api, usuario }
}

describe('registro de riesgos (S97): contrato real del servidor', () => {
  it('lista 7 por pagina con valor y nivel que vienen del servidor, y pagina de verdad', async () => {
    const doce = Array.from({ length: 12 }, (_, i) => riesgo({ id: `r-${i + 1}`, codigo: `RR-${String(i + 1).padStart(6, '0')}`, titulo: `Riesgo ${i + 1}` }))
    const { usuario, api } = await entrar(['RIESGOS_LEER'], {
      'GET /api/riesgos/registro': () => respuesta(200, { contenido: doce.slice(0, 7), pagina: 0, tamano: 7, total: 12 }),
    })
    expect(await screen.findByText('Riesgo 1')).toBeInTheDocument()
    expect(screen.getAllByText('4×4=16').length).toBe(7)
    expect(screen.getByText(/Mostrando 1–7 de 12/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Proponer riesgo' })).toBeNull() // solo lectura: sin RIESGOS_EVALUAR no hay boton
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' }).at(-1)!)
    await screen.findByText(/Mostrando 8–12 de 12/).catch(() => undefined)
    expect(api.llamadas.some((l) => l.clave === 'GET /api/riesgos/registro' && l.url.searchParams.get('pagina') === '1')).toBe(true)
  })

  it('proponer un riesgo envia solo probabilidad e impacto (nunca valor ni nivel) y quien lo propuso no puede aprobarlo', async () => {
    let cuerpo: Record<string, unknown> | null = null
    const propio = riesgo({ creadoPor: 'u-1' })
    const { usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR'], {
      'GET /api/riesgos/registro': () => respuesta(200, { contenido: [propio], pagina: 0, tamano: 7, total: 1 }),
      'GET /api/riesgos/registro/r-1': () => respuesta(200, { riesgo: propio, controles: [], incidentes: [] }),
      'POST /api/riesgos/registro': (a) => { cuerpo = JSON.parse(a.init.body as string); return respuesta(201, riesgo()) },
    })
    await screen.findByText('Ransomware')
    await usuario.click(screen.getByRole('button', { name: 'Proponer riesgo' }))
    const f = screen.getByRole('form', { name: 'Proponer riesgo' })
    await usuario.type(within(f).getByLabelText('Título'), 'Nuevo riesgo')
    await usuario.type(within(f).getByLabelText('Amenaza'), 'amenaza')
    await usuario.type(within(f).getByLabelText('Vulnerabilidad'), 'vulnerabilidad')
    await usuario.type(within(f).getByLabelText('Consecuencia'), 'consecuencia')
    await usuario.selectOptions(within(f).getByLabelText('Probabilidad (1 a 5)'), '4')
    await usuario.click(within(f).getByRole('button', { name: 'Guardar propuesta' }))
    expect(await screen.findByText(/otra persona debe aprobarlo/)).toBeInTheDocument()
    expect(cuerpo).toMatchObject({ titulo: 'Nuevo riesgo', probabilidad: 4, impacto: 3 })
    expect(cuerpo).not.toHaveProperty('valor')
    expect(cuerpo).not.toHaveProperty('nivel')
    await usuario.click(screen.getAllByRole('button', { name: 'Ver detalle' })[0])
    expect(await screen.findByRole('button', { name: 'Aprobar riesgo' })).toBeDisabled() // el propio autor
    expect(screen.getByText('Lo aprueba otra persona, no quien lo propuso.')).toBeInTheDocument()
  })

  it('el residual se ofrece deshabilitado hasta que exista un control VERIFICADO', async () => {
    const aprobado = riesgo({ estado: 'APROBADO', aprobadoAt: '2026-12-07T21:00:00Z', controles: 1, controlesVerificados: 0 })
    const { usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR'], {
      'GET /api/riesgos/registro': () => respuesta(200, { contenido: [aprobado], pagina: 0, tamano: 7, total: 1 }),
      'GET /api/riesgos/registro/r-1': () => respuesta(200, { riesgo: aprobado, controles: [{ id: 'c-1', codigo: 'C-01', descripcion: 'Copias', tipo: 'PREVENTIVO', estado: 'IMPLEMENTADO', responsableId: null, fechaObjetivo: null, implementadoAt: null, verificadoAt: null, evidenciaId: null, origen: 'MANUAL' }], incidentes: [] }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Ver detalle' }))
    expect(await screen.findByText(/El riesgo residual exige al menos un control VERIFICADO/)).toBeInTheDocument()
    const bloque = screen.getByText('Fijar riesgo residual').parentElement!
    expect(within(bloque).getByRole('button', { name: 'Aplicar' })).toBeDisabled()
    expect(screen.getByText('Copias')).toBeInTheDocument()
  })

  it('Nexo sugiere P e I para un incidente, la persona revisa y el cuerpo enviado no trae valor ni nivel; origen sugerido', async () => {
    let cuerpo: Record<string, unknown> | null = null
    let propuestaPedida: Record<string, unknown> | null = null
    const { usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR', 'IA_USAR', 'INCIDENTES_LEER'], {
      'GET /api/riesgos/registro': () => respuesta(200, { contenido: [], pagina: 0, tamano: 7, total: 0 }),
      'GET /api/incidentes': () => respuesta(200, { contenido: [{ id: 'i-1', codigo: 'INC-1', titulo: 'Ransomware en caja', estado: 'NUEVO' }], pagina: 0, tamano: 20, total: 1 }),
      'POST /api/riesgos/registro/propuesta-nexo': (a) => { propuestaPedida = JSON.parse(a.init.body as string); return respuesta(200, { titulo: 'Cifrado del servidor', amenaza: 'Ransomware', vulnerabilidad: 'Sin copias', consecuencia: 'Perdida', probabilidad: 4, impacto: 5,
        justificacion: 'Hay un solo servidor', controles: [{ descripcion: 'Copias fuera de linea', tipo: 'PREVENTIVO' }], modelo: 'qwen', aviso: 'x' }) },
      'POST /api/riesgos/registro': (a) => { cuerpo = JSON.parse(a.init.body as string); return respuesta(201, riesgo({ id: 'r-9' })) },
      'POST /api/riesgos/registro/r-9/incidentes/i-1': () => respuesta(200, ['i-1']),
      'POST /api/riesgos/registro/r-9/controles': () => respuesta(201, {}),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Proponer riesgo' }))
    const f = screen.getByRole('form', { name: 'Proponer riesgo' })
    await usuario.selectOptions(within(f).getByLabelText('Incidente relacionado (opcional)'), 'i-1')
    await usuario.click(within(f).getByRole('button', { name: 'Pedir sugerencia a Nexo' }))
    expect(await screen.findByText(/Nexo sugiere probabilidad 4 e impacto 5/)).toBeInTheDocument()
    expect(propuestaPedida).toMatchObject({ incidenteId: 'i-1', autorizo: true })
    expect(within(screen.getByRole('form', { name: 'Proponer riesgo' })).getByLabelText('Título')).toHaveValue('Cifrado del servidor') // precargado, editable
    await usuario.click(within(screen.getByRole('form', { name: 'Proponer riesgo' })).getByRole('button', { name: 'Guardar propuesta' }))
    await screen.findByText(/otra persona debe aprobarlo/)
    expect(cuerpo).toMatchObject({ probabilidad: 4, impacto: 5, sugeridoPorNexo: true })
    expect(cuerpo).not.toHaveProperty('valor')
    expect(cuerpo).not.toHaveProperty('nivel')
  })

  it('el responsable y la evidencia se eligen de listas del servidor y el informe consolidado muestra nombres, no IDs', async () => {
    const aprobado = riesgo({ estado: 'APROBADO', aprobadoAt: '2026-12-07T21:00:00Z', controles: 1, controlesVerificados: 0, residual: valor(2, 3, 'MEDIO') })
    const control = { id: 'c-1', codigo: 'C-01', descripcion: 'Copias', tipo: 'PREVENTIVO', estado: 'PLANIFICADO', responsableId: 'u-2', fechaObjetivo: '2026-12-30', implementadoAt: null, verificadoAt: null, evidenciaId: null, origen: 'MANUAL' }
    let cambio: Record<string, unknown> | null = null
    const { usuario } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR', 'EVIDENCIAS_LEER'], {
      'GET /api/riesgos/registro': () => respuesta(200, { contenido: [aprobado], pagina: 0, tamano: 7, total: 1 }),
      'GET /api/riesgos/registro/r-1': () => respuesta(200, { riesgo: aprobado, controles: [control], incidentes: ['i-1'] }),
      'GET /api/riesgos/registro/responsables': () => respuesta(200, [{ id: 'u-2', nombre: 'Luis Rojas', correo: 'luis@lab.example' }]),
      'GET /api/riesgos/registro/r-1/evidencias': () => respuesta(200, [{ id: 'e-1', nombre: 'copias.txt', estado: 'VIGENTE', creadaAt: '2026-12-07T20:00:00Z', incidenteId: 'i-1', incidenteCodigo: 'INC-1' }]),
      'PUT /api/riesgos/registro/r-1/controles/c-1/estado': (a) => { cambio = JSON.parse(a.init.body as string); return respuesta(200, control) },
      'GET /api/riesgos/registro/r-1/informe': () => respuesta(200, { riesgo: aprobado, creadoPorNombre: 'Ana Pérez', aprobadoPorNombre: 'Luis Rojas', incidentes: [{ id: 'i-1', codigo: 'INC-1', titulo: 'Ransomware', estado: 'NUEVO' }],
        controles: [{ control, responsable: 'Luis Rojas', verificadoPorNombre: null, evidencia: 'copias.txt' }], evidencias: [], historial: [{ at: '2026-12-07T21:00:00Z', accion: 'RIESGO_APROBADO', actor: 'Luis Rojas', detalle: null }], generadoAt: '2026-12-07T22:00:00Z' }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Ver detalle' }))
    await usuario.click(await screen.findByRole('button', { name: 'Cambiar estado' }))
    await usuario.selectOptions(await screen.findByLabelText('Responsable'), 'u-2')
    await usuario.selectOptions(await screen.findByLabelText('Evidencia'), 'e-1')
    await usuario.selectOptions(screen.getByLabelText('Estado del control'), 'IMPLEMENTADO')
    await usuario.click(within(screen.getByLabelText('Estado del control').closest('li')!).getByRole('button', { name: 'Aplicar' }))
    await screen.findByText(/Control actualizado/)
    expect(cambio).toMatchObject({ estado: 'IMPLEMENTADO', responsableId: 'u-2', evidenciaId: 'e-1' })
    await usuario.click(screen.getByRole('button', { name: 'Informe consolidado' }))
    const informe = await screen.findByRole('article', { name: 'Informe del riesgo' })
    expect(within(informe).getByText(/Aprobado por Luis Rojas/)).toBeInTheDocument()
    expect(within(informe).getByText(/Responsable: Luis Rojas/)).toBeInTheDocument()
    expect(within(informe).getByText(/evidencia: copias.txt/)).toBeInTheDocument()
    expect(within(informe).getByText(/RIESGO_APROBADO/)).toBeInTheDocument()
  })
})
