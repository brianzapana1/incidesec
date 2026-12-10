import { cleanup, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { reiniciarSugerenciasNexo } from './utils/sugerenciasNexo'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'
import { limpiarBorrador } from './pages/InformeGerencial'

// Mocks de fetch con el contrato real de RiesgoController: NO son pruebas contra Spring Boot.
const LEER = ['INCIDENTES_LEER', 'RIESGOS_LEER']
const EVALUAR = [...LEER, 'RIESGOS_EVALUAR']

const nivelDe = (v: number) => (v >= 15 ? 'CRITICO' : v >= 8 ? 'ALTO' : v >= 4 ? 'MEDIO' : 'BAJO')
const modelo = {
  id: 'm-1', codigo: 'MOD-PRUEBA', version: 2, descripcion: 'Modelo de laboratorio',
  criteriosProbabilidad: { 1: 'Muy baja', 2: 'Baja', 3: 'Media', 4: 'Alta', 5: 'Muy alta' },
  criteriosImpacto: ['Insignificante', 'Menor', 'Moderado', 'Mayor', 'Catastrófico'],
  vigenteDesde: '2026-11-01T00:00:00Z',
}
const celdas = [1, 2, 3, 4, 5].flatMap((p) => [1, 2, 3, 4, 5].map((i) => ({ probabilidad: p, impacto: i, valor: p * i, nivel: nivelDe(p * i), prioridad: p * i })))
const evaluacion = (extra = {}) => ({
  id: 'ev-1', incidenteId: 'i-1', modeloId: 'm-1', modeloCodigo: 'MOD-PRUEBA', versionModelo: 2, evaluadorId: 'abcdef12-0000-0000-0000-000000000000',
  probabilidad: 3, impacto: 3, valor: 9, nivel: 'ALTO', justificacion: 'Afecta al servidor de correo', evaluadaAt: '2026-11-08T16:00:00Z', ...extra,
})
const incidente = {
  id: 'i-1', codigo: 'INC-000001', titulo: 'Phishing a contabilidad', descripcion: 'Correo sospechoso', categoriaId: null,
  activoPrincipalId: null, responsableId: null, creadoPor: 'u-1', estado: 'NUEVO', abiertoAt: '2026-11-08T15:00:00Z', cerradoAt: null,
}
const pagina = <T,>(contenido: T[], total = contenido.length, n = 0) => ({ contenido, pagina: n, tamano: 20, total })
const resumen = (n: number) => ({
  incidenteId: `i-${n}`, codigo: `INC-0000${n}`, titulo: `Incidente ${n}`, estado: 'NUEVO', probabilidad: 5, impacto: 4, valor: 20, nivel: 'CRITICO', evaluadaAt: '2026-11-08T16:00:00Z',
})
const base: Rutas = {
  'GET /api/riesgos/modelo': () => respuesta(200, modelo),
  'GET /api/riesgos/matriz': () => respuesta(200, { modelo, celdas }),
  'GET /api/riesgos/incidentes': () => respuesta(200, pagina([resumen(7)])),
  'GET /api/incidentes/i-1': () => respuesta(200, incidente),
  'GET /api/incidentes/i-1/acciones': () => respuesta(200, pagina([], 0)),
}

async function entrar(permisos: string[], extra: Rutas, ruta: string, titulo: string | RegExp) {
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
  await screen.findByRole('heading', { name: titulo })
  return { api, usuario, ...vista }
}

const aEnglish = async (usuario: ReturnType<typeof userEvent.setup>) => {
  await usuario.click(screen.getAllByRole('button', { name: /^Idioma:/ })[0])
  await usuario.click(screen.getByRole('menuitemradio', { name: 'English' }))
}

describe('pantalla de riesgos', () => {
  it('sin RIESGOS_LEER no hay enlace de menu, la ruta da 403 y no se llama a la API de riesgos', async () => {
    const { api } = await entrar(['INCIDENTES_LEER'], {}, '/riesgos', 'No tiene acceso a esta sección')
    expect(screen.queryByRole('link', { name: 'Riesgos' })).not.toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.startsWith('/api/riesgos'))).toBe(false)
  })

  it('con lectura muestra el modelo, la matriz 5x5 con nivel en texto y la nota oficial', async () => {
    const { api } = await entrar(LEER, {}, '/riesgos', 'Riesgos')
    expect(screen.getAllByRole('link', { name: 'Riesgos' }).length).toBeGreaterThan(0)
    const info = await screen.findByRole('region', { name: 'Criterios de probabilidad e impacto' })
    expect(within(info).queryByText('MOD-PRUEBA')).toBeNull() // el codigo tecnico del modelo ya no se muestra en la pantalla principal
    expect(within(info).getByText('1: Muy baja')).toBeInTheDocument()
    expect(within(info).getByText('5: Catastrófico')).toBeInTheDocument()
    const tabla = await screen.findByRole('table', { name: /Valor \(probabilidad/ })
    expect(within(tabla).getAllByRole('columnheader')).toHaveLength(6)
    expect(within(tabla).getAllByRole('rowheader')).toHaveLength(5)
    const celda25 = within(tabla).getByRole('cell', { name: /25.*Crítico/ })
    expect(celda25).toBeInTheDocument()
    expect(within(tabla).getAllByRole('cell')).toHaveLength(25)
    const met = screen.getByRole('region', { name: 'Metodología de valoración' })
    expect(within(met).getByText(/Riesgo = probabilidad \(1 a 5\) × impacto \(1 a 5\)/)).toBeInTheDocument()
    expect(within(met).getByText(/matriz determinista, no una inteligencia artificial/)).toBeInTheDocument()
    expect(screen.queryByText(/aprobación académica|ningún modelo se presenta/)).toBeNull()
    expect(screen.queryByText(/MOD-PRUEBA/)).toBeNull()
    // La lista exige `nivel`: por defecto el mas urgente.
    await screen.findByRole('link', { name: 'INC-00007' })
    expect(api.llamadas.find((l) => l.clave === 'GET /api/riesgos/incidentes')!.url.searchParams.get('nivel')).toBe('CRITICO')
  })

  it('MODELO_NO_CONFIGURADO muestra un estado vacio claro en espanol e ingles, sin error generico', async () => {
    const sin = () => respuesta(409, { codigo: 'MODELO_NO_CONFIGURADO', mensaje: 'x' })
    const { usuario, api } = await entrar(LEER, { 'GET /api/riesgos/modelo': sin, 'GET /api/riesgos/matriz': sin }, '/riesgos', 'Riesgos')
    expect(await screen.findByText('No hay un modelo de riesgo configurado para esta organización')).toBeInTheDocument()
    expect(screen.getByText(/administrador del sistema/)).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
    expect(api.llamadas.some((l) => l.clave === 'GET /api/riesgos/incidentes')).toBe(false)
    await aEnglish(usuario)
    expect(await screen.findByText('There is no risk model configured for this organization')).toBeInTheDocument()
  })

  it('filtra por nivel y pagina con el estado en la URL', async () => {
    const { usuario, router, api } = await entrar(LEER, {
      'GET /api/riesgos/incidentes': ({ url }) => {
        const n = Number(url.searchParams.get('pagina') ?? 0)
        return respuesta(200, pagina([resumen(10 + n)], 45, n))
      },
    }, '/riesgos', 'Riesgos')
    await screen.findByRole('link', { name: 'INC-000010' })
    await usuario.selectOptions(screen.getByLabelText('Nivel'), 'ALTO')
    await waitFor(() => expect(router.state.location.search).toBe('?nivel=ALTO'))
    await waitFor(() => expect(api.llamadas.some((l) => l.url.searchParams.get('nivel') === 'ALTO')).toBe(true))
    await usuario.click(await screen.findByRole('button', { name: 'Siguiente' }))
    await waitFor(() => expect(router.state.location.search).toBe('?nivel=ALTO&pagina=1'))
    expect(await screen.findByRole('link', { name: 'INC-000011' })).toHaveAttribute('href', '/incidentes/i-11')
    expect(api.llamadas.some((l) => l.url.searchParams.get('nivel') === 'ALTO' && l.url.searchParams.get('pagina') === '1')).toBe(true)
  })

  it('un error de la lista se explica y ofrece reintentar', async () => {
    let falla = true
    const { usuario } = await entrar(LEER, {
      'GET /api/riesgos/incidentes': () => (falla ? respuesta(500, { codigo: 'ERROR_INTERNO', mensaje: 'x', correlacion: 'ref-5' }) : respuesta(200, pagina([resumen(7)]))),
    }, '/riesgos', 'Riesgos')
    expect(await screen.findByText(/No se pudo cargar la información de riesgos/, {}, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByText(/ref-5/)).toBeInTheDocument()
    falla = false
    await usuario.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('link', { name: 'INC-00007' })).toBeInTheDocument()
  })
})

describe('riesgo en el detalle del incidente', () => {
  beforeEach(() => { reiniciarSugerenciasNexo(); localStorage.removeItem('incidesec.nexo.riesgo.auto') })
  const vigente = (e = evaluacion()) => ({
    'GET /api/riesgos/incidentes/i-1/evaluacion-vigente': () => respuesta(200, e),
    'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, pagina([e, evaluacion({ id: 'ev-0', nivel: 'MEDIO', valor: 6, impacto: 2, justificacion: 'Primera valoración' })])),
  })
  const ir = (permisos: string[], extra: Rutas) => entrar(permisos, extra, '/incidentes/i-1', 'Phishing a contabilidad')
  const panel = () => screen.getByRole('region', { name: 'Evaluación de riesgo' })

  it('sin RIESGOS_LEER no hay panel ni llamadas a riesgos', async () => {
    const { api } = await ir(['INCIDENTES_LEER'], {})
    expect(screen.queryByRole('region', { name: 'Evaluación de riesgo' })).not.toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.startsWith('/api/riesgos'))).toBe(false)
  })

  it('solo lectura: muestra evaluacion vigente e historial, sin formulario', async () => {
    await ir(LEER, vigente())
    const vig = await screen.findByRole('article', { name: 'Evaluación vigente' })
    expect(within(vig).getByText('Alto')).toBeInTheDocument()
    expect(within(vig).getByText('Probabilidad 3 × Impacto 3 = 9')).toBeInTheDocument()
    expect(within(vig).getByText(/MOD-PRUEBA v2.*Evaluó abcdef12/)).toBeInTheDocument()
    expect(within(vig).getByText('Afecta al servidor de correo')).toBeInTheDocument()
    expect(await within(panel()).findByText('Primera valoración')).toBeInTheDocument()
    expect(within(panel()).getByText('Medio')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: 'Registrar evaluación' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Registrar evaluación' })).not.toBeInTheDocument()
  })

  it('sin evaluacion (404 NO_EVALUADO) muestra "Sin evaluación todavía", no un error', async () => {
    await ir(LEER, {
      'GET /api/riesgos/incidentes/i-1/evaluacion-vigente': () => respuesta(404, { codigo: 'NO_EVALUADO', mensaje: 'x' }),
      'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, pagina([], 0)),
    })
    expect(await screen.findByText('Sin evaluación todavía')).toBeInTheDocument()
    expect(within(panel()).queryByRole('alert')).not.toBeInTheDocument()
  })

  it('con RIESGOS_EVALUAR valida, envia solo {probabilidad, impacto, justificacion} y refresca sin recargar', async () => {
    const cuerpos: Record<string, unknown>[] = []
    let actual = evaluacion()
    const { api, usuario } = await ir(EVALUAR, {
      'GET /api/riesgos/incidentes/i-1/evaluacion-vigente': () => respuesta(200, actual),
      'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, pagina([actual])),
      'POST /api/riesgos/incidentes/i-1/evaluaciones': ({ init }) => {
        cuerpos.push(JSON.parse(init.body as string))
        actual = evaluacion({ id: 'ev-2', probabilidad: 4, impacto: 5, valor: 20, nivel: 'CRITICO', justificacion: 'Escalado' })
        return respuesta(201, actual)
      },
    })
    await screen.findByRole('article', { name: 'Evaluación vigente' })
    const form = await screen.findByRole('form', { name: 'Registrar evaluación' })
    // Los criterios del modelo acompañan a cada opcion.
    await within(form).findByRole('option', { name: '3 — Media' })
    expect(within(form).getByRole('option', { name: '4 — Mayor' })).toBeInTheDocument()
    await usuario.click(within(form).getByRole('button', { name: 'Registrar evaluación' }))
    expect(await within(form).findAllByText('Este campo es obligatorio.')).toHaveLength(3)
    expect(cuerpos).toHaveLength(0)
    await usuario.selectOptions(within(form).getByLabelText('Probabilidad'), '4')
    await usuario.selectOptions(within(form).getByLabelText('Impacto'), '5')
    await usuario.type(within(form).getByLabelText('Justificación'), 'Escalado')
    expect(within(form).getByText('8 / 4000')).toBeInTheDocument()
    await usuario.click(within(form).getByRole('button', { name: 'Registrar evaluación' }))
    expect(await screen.findByText('Evaluación registrada.')).toBeInTheDocument()
    expect(cuerpos).toEqual([{ probabilidad: 4, impacto: 5, justificacion: 'Escalado' }])
    expect(JSON.stringify(cuerpos[0])).not.toContain('organizacionId')
    const vig = await screen.findByRole('article', { name: 'Evaluación vigente' })
    await waitFor(() => expect(within(vig).getByText('Crítico')).toBeInTheDocument())
    expect(api.cuenta('GET /api/riesgos/incidentes/i-1/evaluacion-vigente')).toBe(2)
  })

  it.each([
    [409, 'MODELO_NO_CONFIGURADO', /No hay un modelo de riesgo configurado/],
    [404, 'NO_ENCONTRADO', /No se encontró lo que busca/],
    [403, 'ACCESO_DENEGADO', /No tiene permiso/],
    [400, 'VALIDACION_FALLIDA', /Los datos enviados no son válidos/],
  ])('traduce el error %i %s al evaluar', async (estado, codigo, texto) => {
    const { usuario } = await ir(EVALUAR, {
      ...vigente(),
      'POST /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(estado, { codigo, mensaje: 'texto del servidor' }),
    })
    const form = await screen.findByRole('form', { name: 'Registrar evaluación' })
    await usuario.selectOptions(within(form).getByLabelText('Probabilidad'), '2')
    await usuario.selectOptions(within(form).getByLabelText('Impacto'), '2')
    await usuario.type(within(form).getByLabelText('Justificación'), 'x')
    await usuario.click(within(form).getByRole('button', { name: 'Registrar evaluación' }))
    expect(await within(form).findByRole('alert')).toHaveTextContent(texto)
    expect(screen.queryByText('texto del servidor')).not.toBeInTheDocument()
  })

  const PERFIL_OK = { disponible: true, exigido: true, finalizado: true, versionVigente: 1, versionBancoVigente: 'b', finalizadoAt: '2026-12-01T00:00:00Z', hayBorrador: false, versionBorrador: null,
    versionBancoActual: 'b', bancoDesactualizado: false, versionConsentimientoActual: 'c' }
  const SIN_EVALUACION = {
    'GET /api/riesgos/incidentes/i-1/evaluacion-vigente': () => respuesta(404, { codigo: 'NO_EVALUADO', mensaje: 'x' }),
    'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, PERFIL_OK),
  }

  it('Nexo propone la evaluacion AUTOMATICAMENTE (una sola solicitud): rellena P, I y justificacion editables, vista previa con la matriz y NO guarda hasta registrar', async () => {
    localStorage.setItem('incidesec.nexo.riesgo.auto', '1')
    const cuerpos: Record<string, unknown>[] = []
    const { api, usuario } = await ir([...EVALUAR, 'IA_USAR'], {
      ...vigente(),
      ...SIN_EVALUACION,
      'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, pagina([])),
      'POST /api/riesgos/registro/evaluacion-nexo': () => respuesta(200, { probabilidad: 4, impacto: 5,
        justificacion: 'Hechos del incidente y del cuestionario', faltantes: [], modelo: 'qwen2.5:7b-instruct', aviso: 'x' }),
      'POST /api/riesgos/incidentes/i-1/evaluaciones': ({ init }) => { cuerpos.push(JSON.parse(init.body as string)); return respuesta(201, evaluacion()) },
    })
    const form = await screen.findByRole('form', { name: 'Registrar evaluación' })
    expect(within(form).queryByRole('button', { name: 'Sugerir evaluación con Nexo' })).not.toBeInTheDocument() // ya no hay boton de sugerencia inicial
    expect(await within(form).findByText('Sugerencia de IA pendiente de registrar')).toBeInTheDocument()
    expect(within(form).getByLabelText('Probabilidad')).toHaveValue('4')
    expect(within(form).getByLabelText('Impacto')).toHaveValue('5')
    expect(within(form).getByLabelText('Justificación')).toHaveValue('Hechos del incidente y del cuestionario')
    expect(within(form).getByText(/Vista previa con la matriz vigente: P 4 × I 5 = 20/)).toBeInTheDocument()
    expect(api.llamadas.filter((l) => l.clave === 'POST /api/riesgos/registro/evaluacion-nexo')).toHaveLength(1)
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/riesgos/registro/evaluacion-nexo')!.init.body))).toMatchObject({ incidenteId: 'i-1', autorizo: true })
    expect(cuerpos).toHaveLength(0) // la sugerencia no persiste nada
    await usuario.selectOptions(within(form).getByLabelText('Impacto'), '4') // la persona la modifica antes de registrar
    await usuario.click(within(form).getByRole('button', { name: 'Registrar evaluación' }))
    await waitFor(() => expect(cuerpos).toEqual([{ probabilidad: 4, impacto: 4, justificacion: 'Hechos del incidente y del cuestionario' }]))
  })

  it('sin autorizacion previa pide el consentimiento UNA vez y no consulta a Nexo; con una evaluacion existente no genera nada', async () => {
    localStorage.removeItem('incidesec.nexo.riesgo.auto')
    const a = await ir([...EVALUAR, 'IA_USAR'], { ...vigente(), ...SIN_EVALUACION, 'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, pagina([])) })
    expect(await screen.findByText(/Nexo propondrá automáticamente/)).toBeInTheDocument()
    expect(a.api.llamadas.filter((l) => l.clave === 'POST /api/riesgos/registro/evaluacion-nexo')).toHaveLength(0)
  })

  it('sin cuestionario finalizado no se ofrece evaluar: mensaje y enlace al cuestionario, sin formulario', async () => {
    await ir([...EVALUAR, 'IA_USAR'], {
      ...vigente(),
      'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, { disponible: true, exigido: true, finalizado: false, versionVigente: null, versionBancoVigente: null, finalizadoAt: null,
        hayBorrador: false, versionBorrador: null, versionBancoActual: 'b', bancoDesactualizado: false, versionConsentimientoActual: 'c' }),
    })
    expect(await screen.findByText(/primero debe completarse el cuestionario organizacional/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Registrar evaluación' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Sugerir evaluación con Nexo' })).not.toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Evaluación de riesgo' })).toBeInTheDocument() // el historial y la evaluacion vigente siguen visibles
  })

  it('datos insuficientes: Nexo no rellena valores, lista lo que falta y la persona decide', async () => {
    localStorage.setItem('incidesec.nexo.riesgo.auto', '1')
    await ir([...EVALUAR, 'IA_USAR'], {
      ...vigente(),
      ...SIN_EVALUACION,
      'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, pagina([])),
      'POST /api/riesgos/registro/evaluacion-nexo': () => respuesta(200, { probabilidad: null, impacto: 3, justificacion: 'Falta la exposicion.', faltantes: ['Se desconoce si el equipo esta expuesto a internet'],
        modelo: 'qwen', aviso: 'x' }),
    })
    const form = await screen.findByRole('form', { name: 'Registrar evaluación' })
    expect(await within(form).findByText('Se desconoce si el equipo esta expuesto a internet')).toBeInTheDocument()
    expect(within(form).getByLabelText('Probabilidad')).toHaveValue('')
    expect(within(form).getByLabelText('Impacto')).toHaveValue('3')
  })

  it('si la generacion automatica falla se ofrece reintentar', async () => {
    localStorage.setItem('incidesec.nexo.riesgo.auto', '1')
    let n = 0
    await ir([...EVALUAR, 'IA_USAR'], {
      ...vigente(),
      ...SIN_EVALUACION,
      'GET /api/riesgos/incidentes/i-1/evaluaciones': () => respuesta(200, pagina([])),
      'POST /api/riesgos/registro/evaluacion-nexo': () => (++n === 1 ? respuesta(503, { codigo: 'LLM_NO_DISPONIBLE', mensaje: 'x' }) : respuesta(200, { probabilidad: 2, impacto: 2, justificacion: 'ok', faltantes: [], modelo: 'q', aviso: 'x' })),
    })
    const form = await screen.findByRole('form', { name: 'Registrar evaluación' })
    const reintento = await within(form).findByRole('button', { name: 'Reintentar sugerencia de Nexo' })
    await userEvent.click(reintento)
    expect(await within(form).findByText('Sugerencia de IA pendiente de registrar')).toBeInTheDocument()
  })

  it('revisar la justificacion con Nexo: muestra el veredicto, no cambia P, I ni el texto salvo que la persona acepte la redaccion', async () => {
    const { api, usuario } = await ir([...EVALUAR, 'IA_USAR'], {
      ...vigente(),
      'POST /api/riesgos/registro/revision-justificacion-nexo': () => respuesta(200, { veredicto: 'INSUFICIENTE', faltantes: ['Hechos del incidente'], contradicciones: [], propuesta: 'Redaccion alternativa basada en los datos.',
        modelo: 'qwen', aviso: 'x' }),
    })
    const form = await screen.findByRole('form', { name: 'Registrar evaluación' })
    const revisar = within(form).getByRole('button', { name: 'Revisar justificación con Nexo' })
    expect(revisar).toBeDisabled() // sin P, I y texto no hay nada que revisar
    await usuario.selectOptions(within(form).getByLabelText('Probabilidad'), '3')
    await usuario.selectOptions(within(form).getByLabelText('Impacto'), '2')
    await usuario.type(within(form).getByLabelText('Justificación'), 'das')
    await usuario.click(revisar)
    expect(await within(form).findByText('La justificación es insuficiente.')).toBeInTheDocument()
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/riesgos/registro/revision-justificacion-nexo')!.init.body))).toMatchObject({ incidenteId: 'i-1', probabilidad: 3, impacto: 2, justificacion: 'das' })
    expect(within(form).getByLabelText('Justificación')).toHaveValue('das') // el texto de la persona no se toca
    await usuario.click(within(form).getByRole('button', { name: 'Usar esta redacción' }))
    expect(within(form).getByLabelText('Justificación')).toHaveValue('Redaccion alternativa basada en los datos.')
    expect(within(form).getByLabelText('Probabilidad')).toHaveValue('3')
  })

  it('sin IA_USAR no se ofrece la sugerencia de Nexo', async () => {
    await ir(EVALUAR, vigente())
    const form = await screen.findByRole('form', { name: 'Registrar evaluación' })
    expect(within(form).queryByRole('button', { name: 'Sugerir evaluación con Nexo' })).not.toBeInTheDocument()
  })

  it('cambia de idioma sin recargar y conserva los datos', async () => {
    const { usuario } = await ir(EVALUAR, vigente())
    await screen.findByRole('article', { name: 'Evaluación vigente' })
    const form = screen.getByRole('form', { name: 'Registrar evaluación' })
    await usuario.type(within(form).getByLabelText('Justificación'), 'borrador')
    await aEnglish(usuario)
    const p = await screen.findByRole('region', { name: 'Risk assessment' })
    expect(within(p).getAllByText('High').length).toBeGreaterThan(0)
    expect(within(p).getAllByText('Probability 3 × Impact 3 = 9').length).toBeGreaterThan(0)
    expect(within(p).getAllByText('Afecta al servidor de correo').length).toBeGreaterThan(0)
    expect(within(p).getByLabelText('Justification')).toHaveValue('borrador')
  })
})

describe('evaluacion consolidada e informe', () => {
  beforeEach(() => { localStorage.removeItem('incidesec.nexo.informe.auto') })
  beforeEach(() => limpiarBorrador())
  // Cuatro incidentes: INC-1 e INC-2 comparten celda (P5 x I4), INC-3 en P3 x I3 y INC-4 en P1 x I2. Mock del contrato real, no Spring Boot.
  const filas = [
    { n: 1, p: 5, i: 4 }, { n: 2, p: 5, i: 4 }, { n: 3, p: 3, i: 3 }, { n: 4, p: 1, i: 2 },
  ].map(({ n, p, i }) => ({ ...resumen(n), codigo: `INC-00000${n}`, probabilidad: p, impacto: i, valor: p * i, nivel: nivelDe(p * i) }))
  const rutas: Rutas = {
    'GET /api/riesgos/incidentes': ({ url }) => respuesta(200, pagina(filas.filter((f) => f.nivel === url.searchParams.get('nivel')))),
    'GET /api/organizacion/configuracion': () => respuesta(200, { nombreVisible: 'Mayecy Demo', colorPrimario: '#000000', colorSecundario: '#000000', modoInterfaz: 'SISTEMA', idioma: 'es-BO', zonaHoraria: 'America/La_Paz', tieneLogo: false, logoVersion: null, personalizada: true }),
    ...Object.fromEntries(filas.map((f) => [`GET /api/riesgos/incidentes/i-${f.codigo.slice(-1)}/evaluacion-vigente`, () => respuesta(200, evaluacion({ incidenteId: `i-${f.codigo.slice(-1)}`, probabilidad: f.probabilidad, impacto: f.impacto, valor: f.valor, nivel: f.nivel, justificacion: `Motivo ${f.codigo}` }))])),
  }

  it('lista cada riesgo con su codigo, ubica a los coincidentes en la misma celda sin sumar y deja imprimir', async () => {
    const { usuario } = await entrar(LEER, rutas, '/riesgos/consolidado', 'Evaluación consolidada e informe')
    for (const n of [1, 2, 3, 4]) await usuario.click(await screen.findByRole('checkbox', { name: new RegExp(`INC-00000${n}`) }))
    const informe = await screen.findByRole('article', { name: 'Informe de riesgos de incidentes' })
    await within(informe).findByText('Motivo INC-000004')
    expect(within(informe).getAllByText('Mayecy Demo').length).toBeGreaterThan(0)
    expect(informe).toHaveTextContent('Modelo de riesgo: MOD-PRUEBA v2.')
    const celda = informe.querySelector('[data-celda="5-4"]') as HTMLElement
    expect(within(celda).getByText('INC-000001')).toBeInTheDocument()
    expect(within(celda).getByText('INC-000002')).toBeInTheDocument()
    expect((informe.querySelector('[data-celda="3-3"]') as HTMLElement).textContent).toContain('INC-000003')
    expect(informe).toHaveTextContent('no se muestran valores inventados')
  })

  it('informe automatico: cabecera generada, Nexo redacta todo el borrador seccion por seccion sin pisar el texto manual y no modifica datos oficiales', async () => {
    let n = 0
    const { api, usuario } = await entrar(LEER, { ...rutas, 'POST /api/riesgos/registro/redaccion-nexo': () => respuesta(200, { texto: `Texto redactado por Nexo numero ${++n} para el informe.`, modelo: 'qwen2.5:7b-instruct', aviso: 'Propuesta de Nexo.' }) }, '/riesgos/consolidado', 'Evaluación consolidada e informe')
    await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
    const informe = await screen.findByRole('article', { name: 'Informe de riesgos de incidentes' })
    expect(informe).toHaveTextContent(/INF-\d{8}-[0-9A-F]{6}/) // referencia automatica
    expect(informe).toHaveTextContent('Informe de evaluación de riesgos de incidentes — Mayecy Demo') // titulo automatico
    expect(screen.queryByLabelText('Destinatario')).toBeNull() // campos eliminados
    expect(screen.queryByLabelText('Resumen ejecutivo')).toBeNull()
    expect(screen.queryByText('Anexos')).toBeNull()
    expect(within(informe).queryByText('Antecedentes')).toBeNull() // sin redactar no se imprime
    await usuario.type(screen.getByLabelText(/^Alcance/), 'Alcance escrito por la persona')
    await usuario.click(screen.getByRole('button', { name: 'Completar secciones vacías con Nexo' }))
    expect(await within(informe).findByText(/1\. Antecedentes/)).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('6 de 6 secciones'))
    expect(within(informe).getByText('Alcance escrito por la persona')).toBeInTheDocument() // no se pisa el texto manual
    expect(within(informe).getByText(/3\. Objetivo/)).toBeInTheDocument()
    expect(within(informe).getByText(/7\. Recomendaciones/)).toBeInTheDocument()
    expect(within(informe).getByText('4. Desarrollo por incidente y solución propuesta')).toBeInTheDocument()
    const llamadasNexo = api.llamadas.filter((l) => l.clave === 'POST /api/riesgos/registro/redaccion-nexo')
    expect(llamadasNexo).toHaveLength(5) // 6 secciones - alcance ya escrito
    // editar el informe no escribe nada en el servidor salvo las propuestas de Nexo
    expect(api.llamadas.filter((l) => !l.clave.startsWith('GET ') && l.clave !== 'POST /api/auth/login' && l.clave !== 'POST /api/riesgos/registro/redaccion-nexo').map((l) => l.clave)).toEqual([])
  })

  it('borrador AUTOMATICO: al elegir los incidentes Nexo redacta las seis secciones una vez, con tiempos; cada apartado se regenera, se acepta o se rechaza sin pisar texto ni guardar nada', async () => {
    localStorage.setItem('incidesec.nexo.informe.auto', '1')
    const { api, usuario } = await entrar(LEER, { ...rutas, 'POST /api/riesgos/registro/redaccion-nexo': () => respuesta(200, { texto: 'Texto propuesto por Nexo para el apartado del informe.', modelo: 'q', aviso: 'Propuesta de Nexo: revise.' }) },
      '/riesgos/consolidado', 'Evaluación consolidada e informe')
    await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
    const informe = await screen.findByRole('article', { name: 'Informe de riesgos de incidentes' })
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('6 de 6 secciones'))
    expect(api.llamadas.filter((l) => l.clave === 'POST /api/riesgos/registro/redaccion-nexo')).toHaveLength(6) // una sola ronda, sin duplicados
    expect(screen.queryByRole('button', { name: 'Proponer con Nexo' })).toBeNull() // ya no hay propuesta inicial individual
    expect(within(informe).getAllByText(/Texto propuesto por Nexo/).length).toBeGreaterThan(0)
    // regenerar un apartado ya redactado: nunca sobrescribe a ciegas (rechazar descarta; aceptar ofrece AÑADIR o REEMPLAZAR)
    await usuario.click((await screen.findAllByRole('button', { name: 'Regenerar con Nexo' }))[0])
    const prop = await screen.findByRole('group', { name: 'Propuesta de Nexo' })
    expect(within(prop).getByRole('button', { name: 'Añadir al texto' })).toBeInTheDocument()
    expect(within(prop).getByRole('button', { name: 'Reemplazar mi texto' })).toBeInTheDocument()
    await usuario.click(within(prop).getByRole('button', { name: 'Rechazar' }))
    expect(screen.queryByRole('group', { name: 'Propuesta de Nexo' })).toBeNull()
    expect(api.llamadas.filter((l) => !l.clave.startsWith('GET ') && l.clave !== 'POST /api/auth/login' && l.clave !== 'POST /api/riesgos/registro/redaccion-nexo')).toEqual([])
  })

  it('sin autorizacion previa el informe pide el consentimiento una vez y no llama a Nexo', async () => {
    const { api, usuario } = await entrar(LEER, rutas, '/riesgos/consolidado', 'Evaluación consolidada e informe')
    await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
    expect(await screen.findByText(/Nexo redactará automáticamente el borrador/)).toBeInTheDocument()
    expect(api.llamadas.filter((l) => l.clave === 'POST /api/riesgos/registro/redaccion-nexo')).toHaveLength(0)
  })

  describe('ciclo de vida del borrador (S115)', () => {
    const NEXO = 'POST /api/riesgos/registro/redaccion-nexo'
    const texto = { texto: 'Texto redactado por Nexo para este apartado del informe.', modelo: 'q', aviso: 'x' }
    const nexoLlamadas = (api: { llamadas: { clave: string }[] }) => api.llamadas.filter((l) => l.clave === NEXO).length

    it('Borrar vacia las seis secciones, conserva la seleccion, no regenera solo y Regenerar vuelve a completarlas', async () => {
      localStorage.setItem('incidesec.nexo.informe.auto', '1')
      const { api, usuario } = await entrar(LEER, { ...rutas, [NEXO]: () => respuesta(200, texto) }, '/riesgos/consolidado', 'Evaluación consolidada e informe')
      await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
      await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('6 de 6 secciones'))
      expect(nexoLlamadas(api)).toBe(6)
      await usuario.click(screen.getByRole('button', { name: 'Borrar borrador' }))
      await waitFor(() => expect((screen.getByLabelText(/^Alcance/) as HTMLTextAreaElement).value).toBe(''))
      expect((screen.getByLabelText(/^Antecedentes/) as HTMLTextAreaElement).value).toBe('')
      expect(screen.getByRole('checkbox', { name: /INC-000001/ })).toBeChecked() // la seleccion se conserva
      await new Promise((r) => setTimeout(r, 150))
      expect(nexoLlamadas(api)).toBe(6) // borrar no dispara una regeneracion involuntaria
      await usuario.click(screen.getByRole('button', { name: 'Regenerar borrador con Nexo' }))
      await waitFor(() => expect(nexoLlamadas(api)).toBe(12))
      await waitFor(() => expect((screen.getByLabelText(/^Alcance/) as HTMLTextAreaElement).value).toContain('Texto redactado por Nexo'))
    })

    it('las modificaciones manuales no se pierden sin confirmacion al borrar', async () => {
      localStorage.setItem('incidesec.nexo.informe.auto', '1')
      const confirmar = vi.spyOn(window, 'confirm').mockReturnValue(false)
      const { api, usuario } = await entrar(LEER, { ...rutas, [NEXO]: () => respuesta(200, texto) }, '/riesgos/consolidado', 'Evaluación consolidada e informe')
      await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
      await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('6 de 6 secciones'))
      await usuario.type(screen.getByLabelText(/^Alcance/), ' EDITADO POR LA PERSONA')
      await usuario.click(screen.getByRole('button', { name: 'Borrar borrador' }))
      expect(confirmar).toHaveBeenCalledTimes(1)
      expect((screen.getByLabelText(/^Alcance/) as HTMLTextAreaElement).value).toContain('EDITADO POR LA PERSONA') // cancelado: nada se pierde
      confirmar.mockReturnValue(true)
      await usuario.click(screen.getByRole('button', { name: 'Borrar borrador' }))
      await waitFor(() => expect((screen.getByLabelText(/^Alcance/) as HTMLTextAreaElement).value).toBe(''))
      expect(nexoLlamadas(api)).toBe(6)
      confirmar.mockRestore()
    })

    it('una respuesta tardia no restaura un borrador descartado', async () => {
      localStorage.setItem('incidesec.nexo.informe.auto', '1')
      let liberar: () => void = () => undefined
      const puerta = new Promise<void>((r) => { liberar = r })
      const { api, usuario } = await entrar(LEER, { ...rutas, [NEXO]: async () => { await puerta; return respuesta(200, texto) } }, '/riesgos/consolidado', 'Evaluación consolidada e informe')
      await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
      await waitFor(() => expect(nexoLlamadas(api)).toBe(1)) // la primera seccion queda en vuelo
      await usuario.click(screen.getByRole('button', { name: 'Borrar borrador' }))
      liberar()
      await new Promise((r) => setTimeout(r, 200))
      expect((screen.getByLabelText(/^Alcance/) as HTMLTextAreaElement).value).toBe('')
      expect((screen.getByLabelText(/^Antecedentes/) as HTMLTextAreaElement).value).toBe('')
      expect(nexoLlamadas(api)).toBe(1) // y no se siguieron enviando las demas secciones de la ronda descartada
    })

    it('cambiar la seleccion descarta el borrador y elabora uno nuevo solo con los incidentes elegidos', async () => {
      localStorage.setItem('incidesec.nexo.informe.auto', '1')
      const { api, usuario } = await entrar(LEER, { ...rutas, [NEXO]: () => respuesta(200, texto) }, '/riesgos/consolidado', 'Evaluación consolidada e informe')
      await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
      await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('6 de 6 secciones'))
      await usuario.click(screen.getByRole('checkbox', { name: /INC-000002/ }))
      await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('8 de 8 secciones')) // 4 apartados + 2 por incidente
      const cuerpos = api.llamadas.filter((l) => l.clave === NEXO).map((l) => JSON.parse(String(l.init.body)) as { incidenteIds: string[] })
      expect(cuerpos.slice(0, 6).every((c) => c.incidenteIds.length === 1 && c.incidenteIds[0] === 'i-1')).toBe(true) // la ronda anterior solo vio i-1
      expect(cuerpos.slice(6).some((c) => c.incidenteIds.length === 2)).toBe(true) // la nueva ronda ve ambos
      await usuario.click(screen.getByRole('checkbox', { name: /INC-000001/ }))
      await usuario.click(screen.getByRole('checkbox', { name: /INC-000002/ }))
      expect(screen.queryByRole('article', { name: 'Informe de riesgos de incidentes' })).toBeNull()
    })

    it('salir de la pantalla descarta el borrador: al volver a entrar la elaboracion empieza de cero', { timeout: 20000 }, async () => {
      localStorage.setItem('incidesec.nexo.informe.auto', '1')
      const { api, usuario } = await entrar(LEER, { ...rutas, [NEXO]: () => respuesta(200, texto) }, '/riesgos/consolidado', 'Evaluación consolidada e informe')
      await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
      await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('6 de 6 secciones'))
      await usuario.click(screen.getByRole('button', { name: /Volver/ }))
      await waitFor(() => expect(screen.queryByRole('article', { name: 'Informe de riesgos de incidentes' })).toBeNull()) // salio de la pantalla: se descarto el borrador temporal
      cleanup()
      const otra = await entrar(LEER, { ...rutas, [NEXO]: () => respuesta(200, texto) }, '/riesgos/consolidado', 'Evaluación consolidada e informe')
      await otra.usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
      await waitFor(() => expect(otra.api.llamadas.filter((l) => l.clave === NEXO).length).toBe(6)) // elaboracion NUEVA: sin textos recuperados no habria generacion automatica
      expect(nexoLlamadas(api)).toBe(6)
    })
  })

  it('el informe no incluye ninguna llamada al cuestionario organizacional', async () => {
    const { api, usuario } = await entrar(LEER, rutas, '/riesgos/consolidado', 'Evaluación consolidada e informe')
    await usuario.click(await screen.findByRole('checkbox', { name: /INC-000001/ }))
    await screen.findByRole('article', { name: 'Informe de riesgos de incidentes' })
    expect(api.llamadas.some((l) => l.url.pathname.includes('perfil-organizacional'))).toBe(false)
  })
})
