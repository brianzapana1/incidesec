import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mocks de fetch con el contrato real de IaController: NO son pruebas contra Spring Boot ni contra el servicio Python.
const USAR = ['INCIDENTES_LEER', 'IA_USAR']
const DECIDIR = [...USAR, 'IA_DECIDIR']
const incidente = {
  id: 'i-1', codigo: 'INC-000001', titulo: 'Phishing a contabilidad', descripcion: 'Correo sospechoso', categoriaId: null,
  activoPrincipalId: null, responsableId: null, creadoPor: 'u-1', estado: 'NUEVO', abiertoAt: '2026-11-08T15:00:00Z', cerradoAt: null,
}
const estadoOk = { habilitada: true, servicioDisponible: true, clasificadorDisponible: true, motivoClasificador: null, versionModelo: 'v0',
  versionTaxonomia: 'v2-PROPUESTA-no-aprobada', datosEnsayo: true, permitirNoValidado: true, mecanismos: {} }
const sug = (tipo: string, salida: Record<string, unknown>, extra = {}) => ({
  id: `s-${tipo}`, tipo, incidenteId: 'i-1', modeloCodigo: 'clasificador-incidentes', versionModelo: 'v0', estadoModelo: 'BORRADOR', salida,
  referencias: [], decision: 'PENDIENTE', solicitadoPor: 'u-1', creadaAt: '2026-11-10T10:00:00Z', decisionPor: null, decisionAt: null,
  justificacion: null, salidaModificada: null, ...extra,
})
const clasif = sug('CLASIFICACION', { categoriaCanonica: 'PHISHING', abstencion: false, margen: 0.42, umbral: 0.1, aplicable: false, categoriaNombre: null,
  estadoModelo: 'BORRADOR', datosEnsayo: true })
const base: Rutas = {
  'GET /api/incidentes/i-1': () => respuesta(200, incidente),
  'GET /api/incidentes/i-1/acciones': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
  'GET /api/evidencias/incidentes/i-1': () => respuesta(200, []),
  'GET /api/ia/estado': () => respuesta(200, estadoOk),
  'GET /api/incidentes/i-1/ia/sugerencias': () => respuesta(200, []),
}

async function entrar(permisos: string[], extra: Rutas = {}) {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), ...base, ...extra })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate('/incidentes/i-1')
  await screen.findByRole('heading', { name: 'Phishing a contabilidad' })
  return { api, usuario }
}

describe('asistencia de IA en el detalle del incidente', () => {
  it('sin IA_USAR no hay panel ni llamadas a /api/ia', async () => {
    const { api } = await entrar(['INCIDENTES_LEER'])
    expect(screen.queryByRole('heading', { name: 'Asistencia de IA' })).not.toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.includes('/ia'))).toBe(false)
  })

  it('IA deshabilitada: lo dice y no ofrece acciones', async () => {
    await entrar(USAR, { 'GET /api/ia/estado': () => respuesta(200, { ...estadoOk, habilitada: false, servicioDisponible: false }) })
    expect(await screen.findByText('La asistencia de IA no está habilitada en este servidor.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Sugerir categoría' })).not.toBeInTheDocument()
  })

  it('clasificador NO DISPONIBLE: boton deshabilitado y ninguna prediccion inventada', async () => {
    await entrar(USAR, { 'GET /api/ia/estado': () => respuesta(200, { ...estadoOk, clasificadorDisponible: false, motivoClasificador: 'SIN_MODELO', datosEnsayo: false }) })
    expect(await screen.findByText('Clasificación: NO DISPONIBLE (SIN_MODELO). No se muestra ninguna predicción.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sugerir categoría' })).toBeDisabled()
    expect(screen.getByText('Aún no hay sugerencias para este incidente.')).toBeInTheDocument()
  })

  it('muestra la propuesta original con aviso de ensayo y margen que no es probabilidad', async () => {
    await entrar(USAR, { 'GET /api/incidentes/i-1/ia/sugerencias': () => respuesta(200, [clasif]) })
    const tarjeta = await screen.findByRole('article', { name: 'Clasificación sugerida' })
    expect(within(tarjeta).getByText('Phishing')).toBeInTheDocument()
    expect(within(tarjeta).getByText(/no una probabilidad/)).toBeInTheDocument()
    expect(within(tarjeta).getByText('Modelo de ensayo (datos sintéticos): sin validez.')).toBeInTheDocument()
    expect(screen.getByText(/Modelo de ENSAYO entrenado con datos sintéticos/)).toBeInTheDocument()
    expect(within(tarjeta).getByText('Pendiente de decisión por una persona autorizada.')).toBeInTheDocument() // sin IA_DECIDIR
    expect(within(tarjeta).queryByRole('button', { name: 'Aceptar' })).not.toBeInTheDocument()
  })

  it('rechazar exige motivo; con motivo envia la decision y no toca el incidente', async () => {
    const { api, usuario } = await entrar(DECIDIR, {
      'GET /api/incidentes/i-1/ia/sugerencias': () => respuesta(200, [clasif]),
      'POST /api/ia/sugerencias/s-CLASIFICACION/decision': () => respuesta(200, { ...clasif, decision: 'RECHAZADA' }),
    })
    const tarjeta = await screen.findByRole('article', { name: 'Clasificación sugerida' })
    await usuario.click(within(tarjeta).getByRole('button', { name: 'Rechazar' }))
    expect(await within(tarjeta).findByRole('alert')).toHaveTextContent('Indique el motivo para rechazar o modificar.')
    expect(api.cuenta('POST /api/ia/sugerencias/s-CLASIFICACION/decision')).toBe(0)
    await usuario.type(within(tarjeta).getByLabelText('Motivo de su decisión'), 'Es un correo legitimo del banco')
    await usuario.click(within(tarjeta).getByRole('button', { name: 'Rechazar' }))
    await vi_esperar(() => api.cuenta('POST /api/ia/sugerencias/s-CLASIFICACION/decision') === 1)
    const envio = api.llamadas.find((l) => l.clave === 'POST /api/ia/sugerencias/s-CLASIFICACION/decision')!
    expect(JSON.parse(String(envio.init.body))).toEqual({ decision: 'RECHAZADA', motivo: 'Es un correo legitimo del banco' })
    expect(api.llamadas.some((l) => l.init.method === 'PATCH' || l.init.method === 'PUT')).toBe(false)
  })

  it('modificar una clasificacion envia la categoria v2 elegida', async () => {
    const { api, usuario } = await entrar(DECIDIR, {
      'GET /api/incidentes/i-1/ia/sugerencias': () => respuesta(200, [clasif]),
      'POST /api/ia/sugerencias/s-CLASIFICACION/decision': () => respuesta(200, { ...clasif, decision: 'MODIFICADA' }),
    })
    const tarjeta = await screen.findByRole('article', { name: 'Clasificación sugerida' })
    await usuario.type(within(tarjeta).getByLabelText('Motivo de su decisión'), 'Instalo un troyano')
    await usuario.selectOptions(within(tarjeta).getByLabelText('Valor correcto (para modificar)'), 'MALWARE')
    await usuario.click(within(tarjeta).getByRole('button', { name: 'Modificar' }))
    await vi_esperar(() => api.cuenta('POST /api/ia/sugerencias/s-CLASIFICACION/decision') === 1)
    const envio = api.llamadas.find((l) => l.clave === 'POST /api/ia/sugerencias/s-CLASIFICACION/decision')!
    expect(JSON.parse(String(envio.init.body))).toEqual({ decision: 'MODIFICADA', motivo: 'Instalo un troyano', salidaModificada: { categoriaCanonica: 'MALWARE' } })
  })

  it('abstencion, similares sin antecedentes y resumen extractivo con incertidumbres', async () => {
    await entrar(USAR, {
      'GET /api/incidentes/i-1/ia/sugerencias': () => respuesta(200, [
        sug('CLASIFICACION', { categoriaCanonica: null, abstencion: true, margen: 0.01, umbral: 0.1, aplicable: false, categoriaNombre: null, estadoModelo: 'BORRADOR', datosEnsayo: false },
          { id: 's-ab', decision: 'NO_APLICA' }),
        sug('RECUPERACION', { resultados: [], umbral: 0.1, umbralValidado: false, sinAntecedentes: true, candidatosEvaluados: 3 }),
        sug('RESUMEN', { estado_actual: { texto: 'NUEVO', fuente: 'incidente.estado' }, hechos: [{ etiqueta: 'Titulo', texto: 'Phishing a contabilidad', fuente: 'incidente.titulo' }],
          evidencias_consultadas: [], acciones_registradas: [], incertidumbres: [{ regla: 'SIN_RESPONSABLE', texto: 'x' }], datos_desconocidos: [], advertencias: ['a'] }),
      ]),
    })
    expect(await screen.findByText(/El sistema se abstuvo/)).toBeInTheDocument()
    expect(screen.getByText('Sin propuesta')).toBeInTheDocument()
    expect(screen.getByText('No se encontraron antecedentes relevantes en su organización.')).toBeInTheDocument()
    expect(screen.getByText(/No significa que sean el mismo incidente/)).toBeInTheDocument()
    const resumen = screen.getByRole('article', { name: 'Resumen estructurado' })
    expect(within(resumen).getByText('Titulo: Phishing a contabilidad [incidente.titulo]')).toBeInTheDocument()
    expect(within(resumen).getByText('No hay responsable asignado.')).toBeInTheDocument()
    expect(within(resumen).getByText(/se trató solo como dato/)).toBeInTheDocument()
  })

  it('error del backend al sugerir se muestra traducido (MODELO_NO_VALIDADO)', async () => {
    const { usuario } = await entrar(USAR, {
      'POST /api/incidentes/i-1/ia/clasificacion': () => respuesta(503, { codigo: 'MODELO_NO_VALIDADO', mensaje: 'x' }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Sugerir categoría' }))
    expect(await screen.findByText(/no está validado para su organización/)).toBeInTheDocument()
  })

  it('el asistente envia la consulta con el incidente y muestra referencias', async () => {
    const { api, usuario } = await entrar(USAR, {
      'POST /api/ia/asistente': () => respuesta(200, { resultadoId: 'r', intencion: 'ESTADO_INCIDENTE', texto: 'Estado registrado: NUEVO.', hayDatos: true,
        rechazada: false, referencias: ['incidente:INC-000001'], advertencias: [], versionMecanismo: 'asistente-reglas-2' }),
    })
    await usuario.type(await screen.findByLabelText(/^Consulta/), 'estado')
    await usuario.click(screen.getByRole('button', { name: 'Consultar' }))
    expect(await screen.findByText('Estado registrado: NUEVO.')).toBeInTheDocument()
    expect(screen.getByText('Referencias: incidente:INC-000001')).toBeInTheDocument()
    const envio = api.llamadas.find((l) => l.clave === 'POST /api/ia/asistente')!
    expect(JSON.parse(String(envio.init.body))).toEqual({ consulta: 'estado', incidenteId: 'i-1' })
  })
})

async function vi_esperar(cond: () => boolean) {
  for (let i = 0; i < 50 && !cond(); i++) await new Promise((r) => setTimeout(r, 20))
  expect(cond()).toBe(true)
}
