import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

/** Pruebas de interfaz con la API SIMULADA (datos sinteticos): no validan el backend real ni el navegador. */
const fuente = (extra = {}) => ({
  id: 'f-1', tipo: 'WAZUH', clave: 'wz-lab', nombre: 'Wazuh laboratorio', modo: 'PULL', endpointPublico: 'https://wazuh.lab.example', configuracion: { indice: 'wazuh-alerts-*' },
  tieneReferenciaSecreto: true, activa: false, intervaloSegundos: 60, creadaAt: '2026-11-08T15:00:00Z', updatedAt: '2026-11-08T15:00:00Z', ...extra,
})

async function entrar(permisos: string[], extra: Rutas) {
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
  await vista.router.navigate('/integraciones/fuentes')
  return { api, usuario, ...vista }
}

describe('fuentes de integración', () => {
  it('lista las fuentes reales, no muestra secretos y declara como no disponibles las funciones pendientes de migracion', async () => {
    await entrar(['FUENTES_LEER'], { 'GET /api/integraciones/fuentes': () => respuesta(200, [fuente()]) })
    expect(await screen.findByText('Wazuh laboratorio')).toBeInTheDocument()
    expect(screen.getByText('Con referencia')).toBeInTheDocument() // solo "tiene": el valor nunca llega
    expect(screen.getByText(/Credenciales de colector \(ingesta HTTP\): no disponible/)).toBeInTheDocument()
    expect(screen.getByText(/Panel de Wazuh: no disponible aquí ni se replica/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^Consultar ahora/ })).not.toBeInTheDocument() // sin FUENTES_GESTIONAR
    expect(screen.queryByRole('button', { name: 'Nueva fuente' })).not.toBeInTheDocument() // sin FUENTES_GESTIONAR
    expect(screen.queryByRole('button', { name: /^Activar/ })).not.toBeInTheDocument()
  })

  it('crear una fuente envia solo campos permitidos y nace inactiva segun el servidor', async () => {
    let lista: unknown[] = []
    const { api, usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, lista),
      'POST /api/integraciones/fuentes': () => { lista = [fuente({ tipo: 'CORREO', clave: 'gw-1', nombre: 'Gateway', modo: 'PUSH', endpointPublico: null, intervaloSegundos: null, configuracion: {} })]; return respuesta(201, lista[0]) },
    })
    await usuario.click(await screen.findByRole('button', { name: 'Nueva fuente' }))
    const d = await screen.findByRole('dialog')
    await usuario.selectOptions(within(d).getByLabelText('Tipo'), 'CORREO')
    await usuario.type(within(d).getByLabelText('Clave'), 'gw-1')
    await usuario.type(within(d).getByLabelText('Nombre'), 'Gateway')
    await usuario.type(within(d).getByLabelText('Gateway'), 'gw-lab')
    await usuario.click(within(d).getByRole('button', { name: 'Crear fuente' }))
    await waitFor(() => expect(api.cuenta('POST /api/integraciones/fuentes')).toBe(1))
    const cuerpo = JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/integraciones/fuentes')!.init.body))
    expect(cuerpo).toMatchObject({ tipo: 'CORREO', clave: 'gw-1', nombre: 'Gateway', modo: 'PUSH', configuracion: { gateway: 'gw-lab' } })
    expect(cuerpo.organizacionId).toBeUndefined()
    expect(await screen.findByText('Fuente creada (inactiva).')).toBeInTheDocument()
    expect(await screen.findByText('Inactiva')).toBeInTheDocument()
  })

  it('el formulario pide referencia de secreto como identificador y advierte que no se escriban contraseñas', async () => {
    const { usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], { 'GET /api/integraciones/fuentes': () => respuesta(200, []) })
    await usuario.click(await screen.findByRole('button', { name: 'Nueva fuente' }))
    const d = await screen.findByRole('dialog')
    expect(within(d).getByText(/nunca escriba contraseñas ni tokens|no escriba contraseñas ni tokens/i)).toBeInTheDocument()
    expect(within(d).getByLabelText('Referencia de secreto')).toHaveAttribute('autocomplete', 'off')
  })

  it('un 409 FUENTE_INCOMPLETA al activar se muestra como error y la fuente sigue inactiva', async () => {
    const { api, usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ tieneReferenciaSecreto: false })]),
      'POST /api/integraciones/fuentes/f-1/activar': () => respuesta(409, { codigo: 'FUENTE_INCOMPLETA', mensaje: 'x', motivos: ['referenciaSecreto'] }),
    })
    await usuario.click(await screen.findByRole('button', { name: /^Activar/ }))
    expect(await screen.findByText('Faltan datos para activar la fuente.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/integraciones/fuentes/f-1/activar')).toBe(1)
    expect(screen.getByText('Inactiva')).toBeInTheDocument()
    expect(screen.queryByText('Fuente activada.')).not.toBeInTheDocument()
  })

  it('una fuente activa no se puede modificar desde la interfaz', async () => {
    await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], { 'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ activa: true })]) })
    expect(await screen.findByRole('button', { name: /^Modificar/ })).toBeDisabled()
    expect(screen.getByRole('button', { name: /^Desactivar/ })).toBeEnabled()
  })

  describe('consulta a Wazuh (sondeo PULL a pedido)', () => {
    const SONDEO = { paginas: 2, recibidas: 124, registradas: 120, duplicadas: 3, rechazadas: 1, hayMas: true, agentes: 'ACTUALIZADO', agentesActualizados: 2, recuperadas: 1 }
    const GESTOR = ['FUENTES_LEER', 'FUENTES_GESTIONAR']

    it('con la bandera del servidor apagada el boton no se ofrece como disponible y no se llama al backend', async () => {
      const { api } = await entrar(GESTOR, {
        'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ activa: true })]),
        'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: false }),
      })
      const boton = await screen.findByRole('button', { name: 'Consultar ahora: wz-lab' })
      expect(await screen.findByText('La consulta a Wazuh no está habilitada en este servidor.')).toBeInTheDocument()
      expect(boton).toBeDisabled()
      expect(api.cuenta('POST /api/integraciones/fuentes/f-1/sondear')).toBe(0)
    })

    it('un lector ve que la fuente activa no se consulta en este servidor (sin botones)', async () => {
      await entrar(['FUENTES_LEER'], {
        'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ activa: true })]),
        'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: false }),
      })
      expect(await screen.findByText('Consulta no disponible en este servidor')).toBeInTheDocument()
      expect(screen.getByText('La consulta a Wazuh no está habilitada en este servidor.')).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /^Consultar ahora/ })).not.toBeInTheDocument()
    })

    it('habilitada: consulta una vez, muestra los conteos traducidos y avisa que quedan alertas', async () => {
      let liberar: () => void = () => {}
      const { api, usuario } = await entrar(GESTOR, {
        'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ activa: true }), fuente({ id: 'f-2', clave: 'api-1', tipo: 'API', modo: 'PUSH' })]),
        'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: true }),
        'POST /api/integraciones/fuentes/f-1/sondear': () => new Promise((ok) => { liberar = () => ok(respuesta(200, SONDEO)) }),
      })
      expect(screen.queryByRole('button', { name: 'Consultar ahora: api-1' })).not.toBeInTheDocument() // solo WAZUH PULL
      const boton = await screen.findByRole('button', { name: 'Consultar ahora: wz-lab' })
      await waitFor(() => expect(boton).toBeEnabled())
      await usuario.click(boton)
      expect(await screen.findByText('Consultando Wazuh…')).toBeInTheDocument()
      expect(boton).toBeDisabled() // sin solicitudes repetidas mientras corre
      await usuario.click(boton)
      liberar()
      expect(await screen.findByText(/120 señales nuevas \(1 recuperadas del solape\), 3 ya existentes y 1 rechazadas, en 2 página/)).toBeInTheDocument()
      expect(screen.getByText('Estado de 2 agente(s) aprobado(s) actualizado desde el Wazuh Manager.')).toBeInTheDocument()
      expect(screen.getByText('Quedan alertas por leer: vuelva a consultar para continuar.')).toBeInTheDocument()
      expect(screen.getByText(/no crean incidentes ni cambian el riesgo/)).toBeInTheDocument()
      expect(api.cuenta('POST /api/integraciones/fuentes/f-1/sondear')).toBe(1)
      expect(api.llamadas.find((l) => l.clave === 'POST /api/integraciones/fuentes/f-1/sondear')!.url.search).toBe('')
    })

    it('recuperar 24 h envia el parametro y un fallo de Wazuh se muestra traducido, sin exito falso', async () => {
      const { api, usuario } = await entrar(GESTOR, {
        'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ activa: true })]),
        'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: true }),
        'POST /api/integraciones/fuentes/f-1/sondear': () => respuesta(502, { codigo: 'WAZUH_NO_DISPONIBLE', mensaje: 'x' }),
      })
      const boton = await screen.findByRole('button', { name: 'Recuperar 24 h: wz-lab' })
      await waitFor(() => expect(boton).toBeEnabled())
      await usuario.click(boton)
      expect(await screen.findByText(/No se pudo consultar Wazuh. Revise el endpoint, el certificado y la credencial./)).toBeInTheDocument()
      expect(api.llamadas.find((l) => l.clave === 'POST /api/integraciones/fuentes/f-1/sondear')!.url.search).toBe('?recuperarHoras=24')
      expect(screen.queryByText(/Consulta a Wazuh terminada/)).not.toBeInTheDocument()
    })

    it('una fuente inactiva no se puede consultar', async () => {
      await entrar(GESTOR, {
        'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ activa: false })]),
        'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: true }),
      })
      const boton = await screen.findByRole('button', { name: 'Consultar ahora: wz-lab' })
      await waitFor(() => expect(boton).toHaveAttribute('title', 'Active la fuente para consultarla.'))
      expect(boton).toBeDisabled()
    })
  })
})
