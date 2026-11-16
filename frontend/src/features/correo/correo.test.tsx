import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

/** Pruebas de interfaz con la API SIMULADA (datos sinteticos): no validan el backend real ni Postfix. */
const retenido = (extra = {}) => ({
  senalId: 's-1', fuenteId: 'g-1', smtpQueueId: '497B4405AE', fechaEvento: '2026-11-16T10:00:00Z', puntuacionRspamd: 2.05, accionRspamd: 'no action',
  remitente: null, destinatario: null, asunto: null, ordenId: null, ordenTipo: null, ordenEstado: null, entregaConfirmada: false, ...extra,
})
const orden = (extra = {}) => ({
  id: 'o-1', senalId: 's-1', fuenteId: 'g-1', tipo: 'LIBERAR', smtpQueueId: '497B4405AE', estado: 'SOLICITADA', motivo: 'falso positivo', solicitadaPor: 'u-2',
  solicitadaAt: '2026-11-16T10:05:00Z', decididaPor: null, decididaAt: null, motivoDecision: null, tomadaAt: null, resultadoCodigo: null, finalizadaAt: null,
  entregaConfirmada: false, ...extra,
})

async function entrar(permisos: string[], extra: Rutas) {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), ...extra })
  const usuario = userEvent.setup()
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate('/correo/retenidos')
  return { api, usuario, ...vista }
}

describe('correo retenido', () => {
  it('sin contenido no muestra remitente, y sin permisos no ofrece liberar ni aprobar', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
    })
    expect(await screen.findByText('497B4405AE', { selector: 'td' })).toBeInTheDocument()
    expect(screen.getByText(/Contenido oculto/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Solicitar liberación' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aprobar' })).not.toBeInTheDocument()
  })

  it('ejecutada no se presenta como entregada hasta que el gateway lo confirma', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, []),
      'GET /api/correo/ordenes': () => respuesta(200, [orden({ estado: 'EJECUTADA', resultadoCodigo: 'LIBERADA' }), orden({ id: 'o-2', estado: 'EJECUTADA', entregaConfirmada: true })]),
    })
    expect(await screen.findByText(/Liberado en Postfix; entrega aún no informada/)).toBeInTheDocument()
    expect(screen.getAllByText(/Entrega confirmada por el gateway/)).toHaveLength(1)
  })

  it('solicitar liberacion exige motivo y envia solo el motivo', async () => {
    const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
      'POST /api/correo/senales/s-1/liberar': () => respuesta(201, orden()),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Solicitar liberación' }))
    const d = await screen.findByRole('dialog')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(api.llamadas.some((l) => l.clave === 'POST /api/correo/senales/s-1/liberar')).toBe(false) // sin motivo no se envia
    await usuario.type(within(d).getByLabelText('Motivo'), 'falso positivo')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(await screen.findByText(/falta la aprobación de otra persona/)).toBeInTheDocument()
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/correo/senales/s-1/liberar')!.init.body))).toEqual({ motivo: 'falso positivo' })
  })

  it('aprobar muestra el error del servidor cuando quien aprueba es quien pidio', async () => {
    const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_APROBAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, []),
      'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
      'POST /api/correo/ordenes/o-1/aprobar': () => respuesta(409, { codigo: 'MISMO_SOLICITANTE', mensaje: 'x' }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Aprobar' }))
    const d = await screen.findByRole('dialog')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(await within(d).findByText(/una persona distinta de quien la pidió/)).toBeInTheDocument()
  })
})
