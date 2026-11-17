import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

/** Pruebas de interfaz con la API SIMULADA (datos sinteticos): no validan el backend real ni Postfix. */
const retenido = (extra = {}) => ({
  senalId: 's-1', fuenteId: 'g-1', smtpQueueId: '497B4405AE', fechaEvento: '2026-11-16T10:00:00Z', puntuacionRspamd: 2.05, accionRspamd: 'no action',
  remitente: null, destinatario: null, asunto: null, ordenId: null, ordenTipo: null, ordenEstado: null, entregaConfirmada: false, fuenteNombre: null, motivoTecnico: null, politica: null, ...extra,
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

  it('muestra la fuente, la propuesta de Rspamd, la accion real de Postfix y la politica sin mezclarlas ni inventar datos', async () => {
    await entrar(['SENALES_LEER', 'SENALES_LEER_CONTENIDO'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido({ smtpQueueId: 'F3B74405E5', remitente: 'a@gmail.com', destinatario: 'b@mayecy.com', asunto: 'Prueba',
        accionRspamd: 'quarantine', puntuacionRspamd: 9.5, fuenteNombre: 'Gateway SMTP Mayecy', motivoTecnico: 'milter-hold', politica: 'POLITICA lab-hold:1 ACCION_SOLICITADA' }),
        retenido({ senalId: 's-2', smtpQueueId: 'AAAAAA1111', accionRspamd: null, puntuacionRspamd: null })]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    expect(await screen.findByText('Gateway SMTP Mayecy')).toBeInTheDocument()
    expect(screen.getByText(/a@gmail.com → b@mayecy.com/)).toBeInTheDocument()
    expect(screen.getAllByText(/Propuesta de Rspamd:/)[0].parentElement).toHaveTextContent('quarantine · 9.5')
    expect(screen.getAllByText(/Acción real de Postfix:/)[0].parentElement).toHaveTextContent('retenido (milter-hold)')
    expect(screen.getByText('lab-hold:1 ACCION_SOLICITADA')).toBeInTheDocument()
    expect(screen.getAllByText(/Política aplicada:/)).toHaveLength(1) // la segunda fila no trae politica: no se inventa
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
  describe('cancelar orden', () => {
    const base = { 'GET /api/correo/retenidos': () => respuesta(200, []) }
    const abrir = async (usuario: ReturnType<typeof userEvent.setup>, motivo = 'ya no aplica') => {
      await usuario.click(await screen.findByRole('button', { name: /Cancelar orden/ }))
      const d = await screen.findByRole('dialog')
      if (motivo) await usuario.type(within(d).getByLabelText('Motivo'), motivo)
      return d
    }
    const cuerpo = (api: { llamadas: { clave: string; init: RequestInit }[] }) => api.llamadas.filter((l) => l.clave === 'POST /api/correo/ordenes/o-1/cancelar')

    it('exito: pide motivo, envia solo el motivo y refresca la lista', async () => {
      let estado = 'SOLICITADA'
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden({ estado })]),
        'POST /api/correo/ordenes/o-1/cancelar': () => { estado = 'CANCELADA'; return respuesta(200, orden({ estado })) },
      })
      const d = await abrir(usuario, '')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(cuerpo(api)).toHaveLength(0) // sin motivo no se envia
      await usuario.type(within(d).getByLabelText('Motivo'), 'ya no aplica')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await screen.findByText('Orden cancelada.')).toBeInTheDocument()
      expect(JSON.parse(String(cuerpo(api)[0].init.body))).toEqual({ motivo: 'ya no aplica' })
      expect(await screen.findByText(/Cancelada/, { selector: 'li span' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /Cancelar orden/ })).not.toBeInTheDocument()
    })

    it.each([
      [403, 'ACCESO_DENEGADO', /No tiene permiso/],
      [409, 'ORDEN_NO_CANCELABLE', /ya no se puede cancelar/],
      [404, 'NO_ENCONTRADO', /No se encontró/],
      [500, 'ERROR_INTERNO', /servidor tuvo un problema/],
    ])('error %i se muestra en el dialogo', async (estado, codigo, texto) => {
      const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
        'POST /api/correo/ordenes/o-1/cancelar': () => respuesta(estado, { codigo, mensaje: 'x' }),
      })
      const d = await abrir(usuario)
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await within(d).findByRole('alert')).toHaveTextContent(texto)
    })

    it('un solo envio aunque se pulse Confirmar dos veces', async () => {
      let liberar: () => void = () => undefined
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
        'POST /api/correo/ordenes/o-1/cancelar': () => new Promise((r) => { liberar = () => r(respuesta(200, orden({ estado: 'CANCELADA' }))) }),
      })
      const d = await abrir(usuario)
      const confirmar = within(d).getByRole('button', { name: 'Confirmar' })
      await usuario.click(confirmar)
      await usuario.click(confirmar)
      expect(cuerpo(api)).toHaveLength(1)
      liberar()
      expect(await screen.findByText('Orden cancelada.')).toBeInTheDocument()
    })

    it('sin boton para estados no cancelables ni sin el permiso del tipo', async () => {
      await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [
          ...['EN_PROCESO', 'EJECUTADA', 'FALLIDA', 'RECHAZADA', 'CANCELADA'].map((estado, i) => orden({ id: `n-${i}`, estado })),
          orden({ id: 'r-1', tipo: 'RETENER' }), // solicitada pero el rol no tiene CORREO_RETENER
        ]),
      })
      expect(await screen.findByText('Retener', { selector: 'li span' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /Cancelar orden/ })).not.toBeInTheDocument()
    })

    it('RETENER aprobada se cancela con CORREO_RETENER', async () => {
      await entrar(['SENALES_LEER', 'CORREO_RETENER'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden({ tipo: 'RETENER', estado: 'APROBADA' })]),
      })
      expect(await screen.findByRole('button', { name: /Cancelar orden/ })).toBeInTheDocument()
    })
  })
})
