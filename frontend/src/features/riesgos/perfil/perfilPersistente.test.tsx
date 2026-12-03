import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import es from '@/i18n/locales/es'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mocks de fetch con el contrato de PerfilOrganizacionalController (PerfilOrganizacionalDtos.java): NO son pruebas contra Spring Boot.
const ESTADO = {
  disponible: true, exigido: true, finalizado: false, versionVigente: null, versionBancoVigente: null, finalizadoAt: null, hayBorrador: false, versionBorrador: null,
  versionBancoActual: 'perfil-riesgo-banco-v2', bancoDesactualizado: false, versionConsentimientoActual: 'consentimiento-perfil-v1',
}
const META = { versionPerfil: 1, versionBanco: 'perfil-riesgo-banco-v2', estado: 'EN_CURSO', versionConsentimiento: 'consentimiento-perfil-v1', consentimientoAt: '2026-12-03T10:00:00Z', creadoAt: '2026-12-03T10:00:00Z', actualizadoAt: '2026-12-03T10:00:00Z', finalizadoAt: null, reemplazadoAt: null, conContenido: true }
const item = (posicion: string, varianteId: string | null, estado: string, opciones: string[]) => ({ posicion, tipo: 'UNICA', varianteId, opciones, excluyentes: [], estado })
const recorrido = (siguiente: string | null) => ({
  versionBanco: 'perfil-riesgo-banco-v2', total: 2, invalidadas: [], siguiente, completo: siguiente === null,
  items: [item('Q01', 'Q01A', siguiente === 'Q01' ? 'PENDIENTE' : 'ACEPTADA', ['COMERCIO', 'NO_SE']), item('Q02', siguiente === 'Q02' ? 'Q02A' : null, siguiente === null ? 'ACEPTADA' : 'PENDIENTE', ['P1_5', 'NO_SE'])],
})
const RESUMEN = { versionBanco: 'perfil-riesgo-banco-v2', dimensiones: [{ dimension: 'DISPONIBILIDAD', evaluable: false, declarado: {} }], aConfirmar: [], orientaciones: [] }
const R1 = { Q01: { varianteId: 'Q01A', codigos: ['COMERCIO'], texto: '' } }

async function entrar(permisos: string[], extra: Rutas) {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), ...extra })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate('/riesgos/perfil')
  await screen.findByRole('heading', { name: es.profile.title })
  return { api, usuario }
}
const ADMIN = ['RIESGOS_LEER', 'RIESGOS_EVALUAR', 'ORGANIZACION_CONFIGURAR']

describe('cuestionario organizacional persistente', () => {
  it('exige aceptar el consentimiento, guarda cada paso como borrador y finaliza al completar', async () => {
    const { api, usuario } = await entrar(ADMIN, {
      'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, ESTADO),
      'GET /api/riesgos/perfil-organizacional/historial': () => respuesta(200, []),
      'POST /api/riesgos/perfil-organizacional/iniciar': () => respuesta(200, META),
      'PUT /api/riesgos/perfil-organizacional/borrador': () => respuesta(200, META),
      'POST /api/riesgos/perfil-organizacional/finalizar': () => respuesta(200, { ...META, estado: 'FINALIZADO' }),
      'POST /api/riesgos/perfil/recorrido': ({ init }) => {
        const n = Object.keys((JSON.parse(String(init.body)) as { respuestas: object }).respuestas).length
        return respuesta(200, recorrido(n === 0 ? 'Q01' : n === 1 ? 'Q02' : null))
      },
      'POST /api/riesgos/perfil/resumen': () => respuesta(200, RESUMEN),
    })
    expect(await screen.findByText(es.profile.persist.notice)).toBeInTheDocument()
    const comenzar = screen.getByRole('button', { name: es.profile.persist.begin })
    expect(comenzar).toBeDisabled()
    await usuario.click(screen.getByLabelText(es.profile.persist.consentCheck))
    await usuario.click(comenzar)
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/riesgos/perfil-organizacional/iniciar')!.init.body))).toEqual({ acepto: true, versionConsentimiento: 'consentimiento-perfil-v1' })
    await screen.findByRole('heading', { name: es.profile.variantes.Q01A })
    // iniciar + recorrido de {} no escriben respuestas: aun no hay nada que guardar
    expect(api.llamadas.filter((l) => l.clave === 'PUT /api/riesgos/perfil-organizacional/borrador')).toHaveLength(0)
    await usuario.click(screen.getByLabelText(es.profile.opciones.Q01.COMERCIO))
    await usuario.click(screen.getByRole('button', { name: es.profile.next }))
    await screen.findByRole('heading', { name: es.profile.variantes.Q02A })
    const put = api.llamadas.filter((l) => l.clave === 'PUT /api/riesgos/perfil-organizacional/borrador')
    expect(put).toHaveLength(1)
    expect(JSON.parse(String(put[0].init.body))).toEqual({ respuestas: R1 })
    expect(await screen.findByText(es.profile.persist.saved)).toBeInTheDocument()
    await usuario.click(screen.getByLabelText(es.profile.opciones.Q02.P1_5))
    await usuario.click(screen.getByRole('button', { name: es.profile.finish }))
    await screen.findByRole('heading', { name: es.profile.summary.title })
    const fin = api.llamadas.filter((l) => l.clave === 'POST /api/riesgos/perfil-organizacional/finalizar')
    expect(fin).toHaveLength(1)
    expect(Object.keys(JSON.parse(String(fin[0].init.body)).respuestas)).toEqual(['Q01', 'Q02'])
  })

  it('retoma el borrador guardado en la posicion donde quedo, sin pedir consentimiento otra vez', async () => {
    const { api, usuario } = await entrar(ADMIN, {
      'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, { ...ESTADO, hayBorrador: true, versionBorrador: 1 }),
      'GET /api/riesgos/perfil-organizacional/historial': () => respuesta(200, [META]),
      'GET /api/riesgos/perfil-organizacional/borrador': () => respuesta(200, { meta: META, respuestas: { respuestas: R1 } }),
      'POST /api/riesgos/perfil/recorrido': () => respuesta(200, recorrido('Q02')),
    })
    expect(screen.queryByLabelText(es.profile.persist.consentCheck)).not.toBeInTheDocument()
    await usuario.click(await screen.findByRole('button', { name: es.profile.persist.resume }))
    await screen.findByRole('heading', { name: es.profile.variantes.Q02A })
    // retomar no reescribe lo ya guardado
    expect(api.llamadas.filter((l) => l.clave === 'PUT /api/riesgos/perfil-organizacional/borrador')).toHaveLength(0)
  })

  it('si no se puede guardar el borrador avisa y conserva la pregunta siguiente en pantalla', async () => {
    const { usuario } = await entrar(ADMIN, {
      'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, { ...ESTADO, hayBorrador: true, versionBorrador: 1 }),
      'GET /api/riesgos/perfil-organizacional/historial': () => respuesta(200, []),
      'GET /api/riesgos/perfil-organizacional/borrador': () => respuesta(200, { meta: META, respuestas: { respuestas: {} } }),
      'PUT /api/riesgos/perfil-organizacional/borrador': () => respuesta(503, { codigo: 'CIFRADO_NO_DISPONIBLE', mensaje: 'x' }),
      'POST /api/riesgos/perfil/recorrido': ({ init }) => respuesta(200, recorrido(Object.keys((JSON.parse(String(init.body)) as { respuestas: object }).respuestas).length === 0 ? 'Q01' : 'Q02')),
    })
    await usuario.click(await screen.findByRole('button', { name: es.profile.persist.resume }))
    await usuario.click(await screen.findByLabelText(es.profile.opciones.Q01.COMERCIO))
    await usuario.click(screen.getByRole('button', { name: es.profile.next }))
    expect(await screen.findByRole('heading', { name: es.profile.variantes.Q02A })).toBeInTheDocument()
    expect(await screen.findByText(es.profile.persist.saveError)).toBeInTheDocument()
  })

  it('con perfil vigente ofrece ver el resumen y rehacer, y muestra el historial sin respuestas', async () => {
    await entrar(ADMIN, {
      'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, { ...ESTADO, finalizado: true, versionVigente: 2, finalizadoAt: '2026-12-03T11:00:00Z' }),
      'GET /api/riesgos/perfil-organizacional/historial': () => respuesta(200, [{ ...META, versionPerfil: 2, estado: 'FINALIZADO', finalizadoAt: '2026-12-03T11:00:00Z' }, { ...META, estado: 'REEMPLAZADO' }]),
    })
    expect(await screen.findByRole('button', { name: es.profile.persist.view })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: es.profile.persist.redo })).toBeDisabled()
    expect(await screen.findByText(es.profile.persist.historyTitle)).toBeInTheDocument()
    expect(await screen.findAllByText(/Versión [12] ·/)).toHaveLength(2)
  })

  it('quien no es administrador no ve el cuestionario guardado: solo el estado y el asistente temporal', async () => {
    const { api } = await entrar(['RIESGOS_LEER', 'RIESGOS_EVALUAR'], {
      'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, { ...ESTADO, finalizado: true, versionVigente: 3 }),
    })
    expect(await screen.findByText(/Solo un administrador de la organización completa/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: es.profile.start })).toBeInTheDocument()
    expect(api.llamadas.some((l) => /perfil-organizacional\/(borrador|vigente|historial)/.test(l.clave))).toBe(false)
  })

  it('si la tabla no existe (disponible=false) conserva el asistente temporal', async () => {
    await entrar(ADMIN, { 'GET /api/riesgos/perfil-organizacional/estado': () => respuesta(200, { ...ESTADO, disponible: false, exigido: false }) })
    expect(await screen.findByText(/no se guardan en IncideSec/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: es.profile.start })).toBeInTheDocument()
  })
})
