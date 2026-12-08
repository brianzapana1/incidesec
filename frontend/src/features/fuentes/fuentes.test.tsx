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
  it('lista las fuentes reales, no muestra secretos y ya no muestra la tarjeta de funciones no disponibles', async () => {
    await entrar(['FUENTES_LEER'], { 'GET /api/integraciones/fuentes': () => respuesta(200, [fuente()]) })
    expect(await screen.findByText('Wazuh laboratorio')).toBeInTheDocument()
    expect(screen.getByText('Con referencia')).toBeInTheDocument() // solo "tiene": el valor nunca llega
    expect(screen.queryByText('Funciones aún no disponibles')).toBeNull() // S101: tarjeta eliminada (no se elimina ninguna funcion ni contrato)
    expect(screen.queryByText(/Panel de Wazuh: no disponible aquí ni se replica/)).toBeNull()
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

  it('F8: la fuente CORREO permite exigir la evaluacion y envia evaluacionObligatoria=true', async () => {
    const { api, usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, []),
      'POST /api/integraciones/fuentes': () => respuesta(201, fuente({ tipo: 'CORREO', clave: 'smtp-1', nombre: 'SMTP propio', modo: 'PUSH', endpointPublico: null, intervaloSegundos: null, configuracion: {} })),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Nueva fuente' }))
    const d = await screen.findByRole('dialog')
    await usuario.selectOptions(within(d).getByLabelText('Tipo'), 'CORREO')
    await usuario.type(within(d).getByLabelText('Clave'), 'smtp-1')
    await usuario.type(within(d).getByLabelText('Nombre'), 'SMTP propio')
    await usuario.click(within(d).getByLabelText('Exigir el veredicto de la evaluación automática antes de entregar o liberar'))
    await usuario.click(within(d).getByRole('button', { name: 'Crear fuente' }))
    await waitFor(() => expect(api.cuenta('POST /api/integraciones/fuentes')).toBe(1))
    const cuerpo = JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/integraciones/fuentes')!.init.body))
    expect(cuerpo.configuracion).toMatchObject({ evaluacionObligatoria: true })
    expect(cuerpo.configuracion.incidentesAutomaticos).toBeUndefined() // sin marcar no se envía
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
      expect(screen.getByText(/Nunca confirma un ataque ni cambia el riesgo/)).toBeInTheDocument()
      expect(api.cuenta('POST /api/integraciones/fuentes/f-1/sondear')).toBe(1)
      expect(api.llamadas.find((l) => l.clave === 'POST /api/integraciones/fuentes/f-1/sondear')!.url.search).toBe('')
    })

    it('ajustes de consulta: muestra el automatismo, valida el intervalo y envia PATCH sin pasar por la edicion completa', async () => {
      const { api, usuario } = await entrar(GESTOR, {
        'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ activa: true, intervaloSegundos: 3600, ultimoSondeoAt: '2030-01-01T10:00:00Z', ultimoSondeoOk: true })]),
        'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: true }),
        'PATCH /api/integraciones/fuentes/f-1/sondeo': () => respuesta(200, fuente({ activa: true, intervaloSegundos: 60, configuracion: { incidentesAutomaticos: true } })),
      })
      expect(await screen.findByText('Consulta automática cada 3600 s')).toBeInTheDocument()
      expect(screen.getByText('Incidentes automáticos: desactivados')).toBeInTheDocument()
      await usuario.click(await screen.findByRole('button', { name: 'Ajustes de consulta: wz-lab' }))
      const campo = await screen.findByLabelText(/Intervalo/)
      await usuario.clear(campo)
      await usuario.type(campo, '10')
      await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
      expect(api.cuenta('PATCH /api/integraciones/fuentes/f-1/sondeo')).toBe(0) // fuera de rango: no se envia
      await usuario.clear(campo)
      await usuario.type(campo, '60')
      await usuario.click(screen.getByRole('checkbox'))
      await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
      await waitFor(() => expect(api.cuenta('PATCH /api/integraciones/fuentes/f-1/sondeo')).toBe(1))
      expect(api.cuenta('PUT /api/integraciones/fuentes/f-1')).toBe(0)
      expect(JSON.parse(api.llamadas.find((l) => l.clave === 'PATCH /api/integraciones/fuentes/f-1/sondeo')!.init.body as string)).toEqual({ intervaloSegundos: 60, incidentesAutomaticos: true })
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

  it('el asistente Wazuh verifica en solo lectura y muestra pasos, vinculacion y agentes incorporables', async () => {
    const { api, usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ configuracion: { modalidad: 'DEDICADA' } })]),
      'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: true }),
      'POST /api/integraciones/fuentes/f-1/wazuh/verificar': () => respuesta(200, {
        pasos: [{ paso: 'INDEXER_AUTENTICACION', estado: 'OK', codigo: null }, { paso: 'MANAGER_AGENTES', estado: 'OK', codigo: null }],
        instancia: 'wazuh.lab.example:443', versionIndexer: '7.10.2', versionManager: '4.14.0', modalidad: 'DEDICADA', vinculacion: 'DEDICADA_VERIFICADA',
        agentes: [{ id: '001', nombre: 'BRIANPC', sistemaOperativo: 'Microsoft Windows 11 Pro', estado: 'active', incorporable: true }], agentesNoAutorizados: 1,
      }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Verificar conexión: wz-lab' }))
    expect(await screen.findByText(/Instalación dedicada verificada/)).toBeInTheDocument()
    expect(screen.getByText('BRIANPC')).toBeInTheDocument()
    expect(screen.getByText('Se puede incorporar')).toBeInTheDocument()
    expect(screen.getByText(/1 agente visible no se muestra/)).toBeInTheDocument()
    expect(screen.getByText(/no se descargaron alertas ni se modificó Wazuh/)).toBeInTheDocument()
    expect(api.cuenta('POST /api/integraciones/fuentes/f-1/sondear')).toBe(0) // verificar no sondea
  })

  it('el asistente del gateway muestra el estado derivado y no ofrece cambiar DNS', async () => {
    const { usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, [fuente({ id: 'g-1', tipo: 'CORREO', clave: 'gw', nombre: 'Gateway', modo: 'PUSH', endpointPublico: null, configuracion: {} })]),
      'GET /api/integraciones/fuentes/capacidades': () => respuesta(200, { wazuhPullHabilitado: false }),
      'POST /api/integraciones/fuentes/g-1/correo/verificar': () => respuesta(200, {
        dominio: 'empresa.bo', gatewayHost: 'mx1.gw.bo', registrosMx: ['mx.otro.com'], estado: 'DNS_NO_VALIDO', ultimoEvento: null, eventosRecientes: 0, horasVentana: 24,
        pasos: [{ paso: 'DNS_MX', estado: 'FALLO', codigo: 'MX_NO_APUNTA_AL_GATEWAY' }],
      }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Verificar conexión: gw' }))
    expect(await screen.findByText(/no apunta al gateway/)).toBeInTheDocument()
    expect(screen.getByText(/El cambio se hace en el proveedor DNS del dominio, no en IncideSec/)).toBeInTheDocument()
    expect(screen.getByText('(MX_NO_APUNTA_AL_GATEWAY)')).toBeInTheDocument()
  })

  it('los manuales de integracion se abren en pestana nueva y el PDF se descarga (enlaces reales a archivos propios)', async () => {
    await entrar(['FUENTES_LEER'], { 'GET /api/integraciones/fuentes': () => respuesta(200, []) })
    const ver = await screen.findAllByRole('link', { name: /Ver manual/ })
    expect(ver.map((a) => a.getAttribute('href'))).toEqual(['/manuales/manual-smtp-incidesec.html', '/manuales/manual-wazuh-incidesec.html'])
    for (const a of ver) { expect(a).toHaveAttribute('target', '_blank'); expect(a).toHaveAttribute('rel', 'noopener noreferrer') }
    const pdf = screen.getAllByRole('link', { name: /Descargar PDF/ })
    expect(pdf.map((a) => a.getAttribute('href'))).toEqual(['/manuales/manual-smtp-incidesec.pdf', '/manuales/manual-wazuh-incidesec.pdf'])
    for (const a of pdf) expect(a).toHaveAttribute('download')
    expect(screen.queryByText('Preparación de integraciones (fuera de IncideSec)')).toBeNull()
  })

  it('las credenciales de servicio se envian una vez y la lista nunca muestra el secreto', async () => {
    let lista: unknown[] = []
    const { api, usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, [fuente()]),
      'GET /api/integraciones/fuentes/f-1/credenciales-salientes': () => respuesta(200, lista),
      'POST /api/integraciones/fuentes/f-1/credenciales-salientes': () => {
        lista = [{ id: 'c-1', proposito: 'INDEXER', usuario: 'lector', estado: 'ACTIVA', creadaAt: '2026-11-13T15:00:00Z', ultimoUsoAt: null, revocadaAt: null }]
        return respuesta(200, lista)
      },
    })
    await usuario.click(await screen.findByRole('button', { name: 'Credenciales de servicio: wz-lab' }))
    const d = await screen.findByRole('dialog')
    await usuario.type(within(d).getByLabelText('Usuario de servicio'), 'lector')
    await usuario.type(within(d).getByLabelText('Contraseña del usuario de servicio'), 'secreto-sintetico')
    await usuario.type(within(d).getByLabelText('Su contraseña actual (confirmación)'), 'Secreta-123')
    await usuario.click(within(d).getByRole('button', { name: 'Guardar credencial' }))
    expect(await within(d).findByText('Credencial guardada (cifrada).')).toBeInTheDocument()
    const cuerpo = JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/integraciones/fuentes/f-1/credenciales-salientes')!.init.body))
    expect(cuerpo).toEqual({ proposito: 'INDEXER', usuario: 'lector', secreto: 'secreto-sintetico', passwordActual: 'Secreta-123' })
    expect(within(d).queryByText(/secreto-sintetico/)).not.toBeInTheDocument()
    expect(within(d).getByLabelText('Contraseña del usuario de servicio')).toHaveValue('')
    expect(within(d).getByLabelText('Contraseña del usuario de servicio')).toHaveAttribute('autocomplete', 'new-password')
  })

  const credGw = (extra = {}) => ({
    id: 'k-1', fuenteId: 'g-1', identificadorPublico: 'ABCDEFGHIJKLMNOPQRSTUVWX', estado: 'ACTIVA', vigente: true, creadaAt: '2026-11-17T15:00:00Z', creadaPor: 'u-1',
    expiraAt: '2027-02-15T15:00:00Z', revocadaAt: null, revocadaPor: null, ultimoUsoAt: null, ambito: 'INGESTA', ...extra,
  })
  const gwCorreo = fuente({ id: 'g-1', tipo: 'CORREO', clave: 'gw', nombre: 'Gateway', modo: 'PUSH', endpointPublico: null, configuracion: {} })
  const TODOS = ['FUENTES_LEER', 'FUENTES_GESTIONAR', 'CORREO_POLITICAS_PUBLICAR', 'CORREO_LIBERAR_APROBAR']
  const RUTA_GW = 'POST /api/integraciones/fuentes/g-1/credenciales'

  it('claves del gateway: genera con reautenticacion, muestra la clave una sola vez, oculta y sin guardarla en el navegador', async () => {
    let lista: unknown[] = [credGw()]
    const { api, usuario } = await entrar(TODOS, {
      'GET /api/integraciones/fuentes': () => respuesta(200, [gwCorreo]),
      'GET /api/integraciones/fuentes/g-1/credenciales': () => respuesta(200, lista),
      [RUTA_GW]: () => {
        lista = [...lista, credGw({ id: 'k-2', ambito: 'POLITICAS', identificadorPublico: 'ZZZZZZZZZZZZZZZZZZZZZZZZ' })]
        return respuesta(201, { id: 'k-2', fuenteId: 'g-1', identificadorPublico: 'ZZZZZZZZZZZZZZZZZZZZZZZZ', claveApi: 'isc_SINTETICA.no-es-una-clave-real', expiraAt: null, aviso: 'x', ambito: 'POLITICAS' })
      },
    })
    await usuario.click(await screen.findByRole('button', { name: 'Claves del gateway: gw' }))
    const d = await screen.findByRole('dialog')
    expect(await within(d).findByText('ABCDEFGHIJKLMNOPQRSTUVWX')).toBeInTheDocument()
    // INGESTA ya tiene clave vigente: no hay boton Generar para ese ambito (no se sobrescribe)
    expect(within(d).queryByRole('button', { name: 'Generar: Colector (envío de eventos)' })).not.toBeInTheDocument()
    await usuario.click(within(d).getByRole('button', { name: 'Generar: Políticas (descarga y confirmación)' }))
    expect(within(d).getByRole('button', { name: 'Confirmar' })).toBeDisabled() // sin contrasena actual no se envia
    await usuario.type(within(d).getByLabelText('Su contraseña actual (confirmación)'), 'Secreta-123')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    await waitFor(() => expect(api.cuenta(RUTA_GW)).toBe(1))
    const cuerpo = JSON.parse(String(api.llamadas.find((l) => l.clave === RUTA_GW)!.init.body))
    expect(cuerpo).toEqual({ passwordActual: 'Secreta-123', ambito: 'POLITICAS', expiraEnDias: 90 })
    const campo = await within(d).findByDisplayValue('isc_SINTETICA.no-es-una-clave-real')
    expect(campo).toHaveAttribute('type', 'password') // oculta por defecto
    expect(within(d).queryByLabelText('Su contraseña actual (confirmación)')).not.toBeInTheDocument() // el formulario se cierra y la contrasena se descarta
    await usuario.click(within(d).getByRole('button', { name: 'Copiar' }))
    expect(await within(d).findByRole('button', { name: 'Copiada' })).toBeInTheDocument()
    expect(JSON.stringify(window.localStorage) + JSON.stringify(window.sessionStorage)).not.toContain('isc_SINTETICA')
    await usuario.click(within(d).getAllByRole('button', { name: 'Cerrar' }).at(-1)!)
    expect(screen.queryByDisplayValue('isc_SINTETICA.no-es-una-clave-real')).not.toBeInTheDocument()
  })

  it('claves del gateway: GATEWAY_YA_REGISTRADO se explica sin rotar nada y sin permisos extra el boton queda bloqueado', async () => {
    const { api, usuario } = await entrar(['FUENTES_LEER', 'FUENTES_GESTIONAR', 'CORREO_POLITICAS_PUBLICAR'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, [gwCorreo]),
      'GET /api/integraciones/fuentes/g-1/credenciales': () => respuesta(200, []),
      [RUTA_GW]: () => respuesta(409, { codigo: 'GATEWAY_YA_REGISTRADO', mensaje: 'x' }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Claves del gateway: gw' }))
    const d = await screen.findByRole('dialog')
    // falta CORREO_LIBERAR_APROBAR: la clave de ORDENES no se puede generar desde esta cuenta
    expect(await within(d).findByRole('button', { name: 'Generar: Órdenes (liberar o retener)' })).toBeDisabled()
    await usuario.click(within(d).getByRole('button', { name: 'Generar: Colector (envío de eventos)' }))
    await usuario.type(within(d).getByLabelText('Su contraseña actual (confirmación)'), 'Secreta-123')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(await within(d).findByText(/ya tiene un gateway con una clave vigente/)).toBeInTheDocument()
    expect(api.cuenta(RUTA_GW)).toBe(1)
    expect(api.llamadas.some((l) => l.clave.includes('/rotar') || l.clave.includes('/revocar'))).toBe(false)
  })

  it('claves del gateway: revocar exige confirmacion explicita y contrasena, y usa el endpoint de la credencial', async () => {
    let lista: unknown[] = [credGw({ ambito: 'ORDENES' })]
    const { api, usuario } = await entrar(TODOS, {
      'GET /api/integraciones/fuentes': () => respuesta(200, [gwCorreo]),
      'GET /api/integraciones/fuentes/g-1/credenciales': () => respuesta(200, lista),
      'POST /api/integraciones/fuentes/g-1/credenciales/k-1/revocar': () => { lista = [credGw({ ambito: 'ORDENES', estado: 'REVOCADA', vigente: false })]; return respuesta(200, lista[0]) },
    })
    await usuario.click(await screen.findByRole('button', { name: 'Claves del gateway: gw' }))
    const d = await screen.findByRole('dialog')
    await usuario.click(await within(d).findByRole('button', { name: 'Revocar: ABCDEFGHIJKLMNOPQRSTUVWX' }))
    expect(api.cuenta('POST /api/integraciones/fuentes/g-1/credenciales/k-1/revocar')).toBe(0) // pedir confirmacion no revoca
    expect(within(d).getByText(/dejará de poder usar esa función de inmediato/)).toBeInTheDocument()
    await usuario.type(within(d).getByLabelText('Su contraseña actual (confirmación)'), 'Secreta-123')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(await within(d).findByText('Clave revocada.')).toBeInTheDocument()
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave.endsWith('/revocar'))!.init.body))).toEqual({ passwordActual: 'Secreta-123' })
  })

  const politica = (extra = {}) => ({
    id: 'p-1', fuenteId: 'g-1', codigo: 'retener-gtube', nombre: 'Retener GTUBE', descripcion: null, prioridad: 10, condiciones: { simbolos: ['GTUBE'] },
    accion: 'RETENER', activaDeseada: true, estado: 'PENDIENTE', version: 2, hashConfiguracion: 'a'.repeat(64), aplicadaConfirmadaAt: null, versionVigente: 1,
    updatedAt: '2026-11-16T15:00:00Z', sincronizacion: 'PENDIENTE', ...extra,
  })
  const correo = fuente({ id: 'g-1', tipo: 'CORREO', clave: 'gw', nombre: 'Gateway', modo: 'PUSH', endpointPublico: null, configuracion: {} })

  const RUTA_POL = 'GET /api/integraciones/fuentes/g-1/politicas-correo'
  const POST_POL = 'POST /api/integraciones/fuentes/g-1/politicas-correo'
  const GESTION = ['FUENTES_LEER', 'CORREO_POLITICAS_GESTIONAR']
  const TODO = ['FUENTES_LEER', 'CORREO_POLITICAS_GESTIONAR', 'CORREO_POLITICAS_PUBLICAR']
  const cuerpoDe = (api: { llamadas: { clave: string; init: RequestInit }[] }, clave: string) => JSON.parse(String(api.llamadas.find((l) => l.clave === clave)!.init.body))
  async function pagina(permisos: string[], extra: Rutas) {
    const e = await entrar(permisos, { 'GET /api/integraciones/fuentes': () => respuesta(200, [correo]), ...extra })
    await e.router.navigate('/correo/politicas')
    expect(await screen.findByRole('heading', { name: 'Políticas del correo' })).toBeInTheDocument()
    return e
  }

  it('las politicas pendientes no se presentan como aplicadas y sin permisos solo se consultan', async () => {
    const { usuario } = await entrar(['FUENTES_LEER'], {
      'GET /api/integraciones/fuentes': () => respuesta(200, [correo]),
      [RUTA_POL]: () => respuesta(200, [politica()]),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Políticas de correo: gw' }))
    const d = await screen.findByRole('dialog')
    expect(await within(d).findByText(/Sincronizando: pendiente de confirmar por el gateway/)).toBeInTheDocument()
    expect(within(d).getByText(/en el gateway: versión 1/)).toBeInTheDocument()
    expect(within(d).queryByText(/Aplicada \(confirmada\)/)).not.toBeInTheDocument()
    expect(within(d).queryByRole('switch')).not.toBeInTheDocument() // sin CORREO_POLITICAS_PUBLICAR
    expect(within(d).queryByRole('button', { name: /Crear política/ })).not.toBeInTheDocument()
    expect(within(d).queryByRole('button', { name: /Publicar|Reintentar/ })).not.toBeInTheDocument()
  })

  it('asistente: crea un borrador sin pedir codigo ni prioridad, con codigo automatico y condiciones normalizadas', async () => {
    let lista: unknown[] = []
    const { api, usuario } = await pagina(GESTION, {
      [RUTA_POL]: () => respuesta(200, lista),
      [POST_POL]: () => { lista = [politica({ estado: 'BORRADOR', version: 1, versionVigente: null, activaDeseada: false })]; return respuesta(201, lista[0]) },
    })
    await usuario.click(await screen.findByRole('button', { name: 'Crear política' }))
    const d = await screen.findByRole('dialog', { name: 'Crear política' })
    expect(within(d).queryByLabelText('Código')).not.toBeInTheDocument()
    expect(within(d).getByRole('radio', { name: /Retener/ })).toBeChecked() // por defecto
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    expect(within(d).getByRole('button', { name: 'Siguiente' })).toBeDisabled() // sin criterios no avanza: afectaria a todo el correo
    await usuario.type(within(d).getByLabelText('Remitentes'), 'Gmail.com')
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    expect(within(d).getByLabelText('Nombre de la política')).toHaveValue('Retener mensajes de gmail.com')
    expect(within(d).getByText(/Prioridad 150\./)).toBeInTheDocument()
    await usuario.click(within(d).getByRole('button', { name: 'Guardar borrador' }))
    expect(await screen.findByText(/Política guardada como borrador/)).toBeInTheDocument()
    const cuerpo = cuerpoDe(api, POST_POL)
    expect(cuerpo.codigo).toMatch(/^retener-gmail-com-[a-z0-9]{4}$/)
    expect(cuerpo).toMatchObject({ nombre: 'Retener mensajes de gmail.com', prioridad: 150, accion: 'RETENER', condiciones: { remitentes: ['@gmail.com'] } })
    expect(cuerpo.organizacionId).toBeUndefined()
    expect(api.cuenta(POST_POL + '/p-1/publicar')).toBe(0) // guardar un borrador no publica
  })

  it('asistente: permitir por remitente anade DMARC PASS y la prioridad se cambia en configuracion avanzada', async () => {
    const { api, usuario } = await pagina(GESTION, { [RUTA_POL]: () => respuesta(200, []), [POST_POL]: () => respuesta(201, politica({ estado: 'BORRADOR' })) })
    await usuario.click(await screen.findByRole('button', { name: 'Crear política' }))
    const d = await screen.findByRole('dialog', { name: 'Crear política' })
    await usuario.click(within(d).getByRole('radio', { name: /Permitir/ }))
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    await usuario.type(within(d).getByLabelText('Remitentes'), 'socio@empresa.com')
    expect(within(d).getByText(/exige además que el mensaje pase DMARC/)).toBeInTheDocument()
    await usuario.click(within(d).getByText('Configuración avanzada')) // cerrada por defecto
    const prio = within(d).getByLabelText('Prioridad')
    expect(prio).toHaveValue(50)
    await usuario.clear(prio); await usuario.type(prio, '7')
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    await usuario.click(within(d).getByRole('button', { name: 'Guardar borrador' }))
    await waitFor(() => expect(api.cuenta(POST_POL)).toBe(1))
    expect(cuerpoDe(api, POST_POL)).toMatchObject({ prioridad: 7, accion: 'ENTREGAR', condiciones: { remitentes: ['socio@empresa.com'], dmarc: ['PASS'] } })
  })

  it('asistente: guardar y publicar pide confirmacion, publica y deja la politica pendiente (no aplicada)', async () => {
    let lista: unknown[] = []
    const { api, usuario } = await pagina(TODO, {
      [RUTA_POL]: () => respuesta(200, lista),
      [POST_POL]: () => { lista = [politica({ estado: 'BORRADOR', version: 1, versionVigente: null })]; return respuesta(201, lista[0]) },
      [POST_POL + '/p-1/publicar']: () => { lista = [politica({ estado: 'PENDIENTE', version: 1, versionVigente: null, sincronizacion: 'PENDIENTE' })]; return respuesta(200, lista[0]) },
    })
    await usuario.click(await screen.findByRole('button', { name: 'Crear política' }))
    const d = await screen.findByRole('dialog', { name: 'Crear política' })
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    await usuario.type(within(d).getByLabelText('Remitentes'), 'phishing.example')
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    await usuario.click(within(d).getByRole('button', { name: 'Guardar y publicar' }))
    expect(within(d).getByText(/Quedará «Pendiente de sincronización»/)).toBeInTheDocument()
    expect(api.cuenta(POST_POL)).toBe(0) // la confirmacion aun no envia nada
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar y publicar' }))
    expect(await screen.findByText(/falta la confirmación del gateway/)).toBeInTheDocument()
    expect(api.cuenta(POST_POL + '/p-1/publicar')).toBe(1)
    expect(await screen.findByText(/Sincronizando: pendiente de confirmar por el gateway/)).toBeInTheDocument()
    expect(screen.queryByText(/Aplicada \(confirmada\)/)).not.toBeInTheDocument()
  })

  it('el interruptor no publica por si solo: pide confirmacion antes de desactivar y bloquea las pendientes', async () => {
    let lista = [politica({ estado: 'APLICADA', sincronizacion: 'SINCRONIZADA', version: 1, versionVigente: 1, aplicadaConfirmadaAt: '2026-11-17T12:00:00Z' }),
      politica({ id: 'p-2', codigo: 'otra', nombre: 'Otra regla', prioridad: 20, estado: 'PENDIENTE', sincronizacion: 'PENDIENTE' })]
    const { api, usuario } = await pagina(TODO, {
      [RUTA_POL]: () => respuesta(200, lista),
      [POST_POL + '/p-1/desactivar']: () => { lista = [politica({ estado: 'PENDIENTE', activaDeseada: false, sincronizacion: 'PENDIENTE' }), lista[1]]; return respuesta(200, lista[0]) },
    })
    const sw = await screen.findByRole('switch', { name: /Retener GTUBE/ })
    expect(sw).toBeChecked()
    expect(screen.getByRole('switch', { name: /Otra regla/ })).toBeDisabled() // pendiente de confirmar: no se puede tocar
    await usuario.click(sw)
    const c = await screen.findByRole('dialog', { name: 'Desactivar «Retener GTUBE»' })
    expect(api.cuenta(POST_POL + '/p-1/desactivar')).toBe(0)
    await usuario.click(within(c).getByRole('button', { name: 'Confirmar' }))
    expect(await screen.findByText('Desactivación registrada.')).toBeInTheDocument()
    expect(api.cuenta(POST_POL + '/p-1/desactivar')).toBe(1)
  })

  it('una politica con error en el gateway muestra el fallo real y permite reintentar la publicacion', async () => {
    const { api, usuario } = await pagina(TODO, {
      [RUTA_POL]: () => respuesta(200, [politica({ estado: 'ERROR', sincronizacion: 'ERROR', version: 2, versionVigente: null })]),
      ['GET /api/integraciones/fuentes/g-1/politicas-correo/p-1/despliegues']: () => respuesta(200, [{ id: 'd-1', tipo: 'PUBLICAR', estado: 'FALLIDO', version: 2, solicitadaAt: '2026-11-17T20:00:00Z', finalizadaAt: '2026-11-17T20:00:09Z', error: 'CARGA_DISTINTA' }]),
      [POST_POL + '/p-1/publicar']: () => respuesta(200, politica({ estado: 'PENDIENTE', sincronizacion: 'PENDIENTE' })),
    })
    expect(await screen.findByText(/no se pudo aplicar en el gateway/)).toBeInTheDocument()
    expect(await screen.findByText(/Rspamd no cargó exactamente las políticas esperadas/)).toBeInTheDocument() // error REAL informado por el gateway
    expect(screen.getByText('CARGA_DISTINTA')).toBeInTheDocument()
    expect(screen.getAllByText(/El servidor de correo no pudo aplicarla/).length).toBeGreaterThan(0)
    await usuario.click(await screen.findByRole('button', { name: 'Reintentar publicación' }))
    await usuario.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Confirmar' }))
    await waitFor(() => expect(api.cuenta(POST_POL + '/p-1/publicar')).toBe(1))
  })

  it('probar regla: es una simulacion rotulada, usa el backend y muestra el resultado con el nombre de la politica', async () => {
    const { api, usuario } = await pagina(GESTION, {
      [RUTA_POL]: () => respuesta(200, [politica({ estado: 'BORRADOR', version: 2, versionVigente: 1, sincronizacion: 'DESINCRONIZADA' })]),
      'GET /api/integraciones/fuentes/g-1/politicas-correo/conflictos': () => respuesta(200, [{ tipo: 'SOMBREADA', codigo: 'otra', conOtra: 'retener-gtube' }]),
      [POST_POL + '/simular']: () => respuesta(200, {
        tipo: 'SIMULACION', aplicadaEnGateway: false, accionResultante: 'RETENER', codigoGanadora: 'retener-gtube',
        coincidentes: [{ codigo: 'retener-gtube', prioridad: 10, accion: 'RETENER', candidata: false }], evaluadas: 1, advertencias: ['NO_SINCRONIZADA:retener-gtube'] }),
    })
    expect(await screen.findByText(/Desincronizada: el servidor de correo aplica otra versión/)).toBeInTheDocument()
    expect(await screen.findByText(/«otra» nunca decide: «Retener GTUBE» se evalúa antes/)).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Probar regla' }))
    const d = await screen.findByRole('dialog', { name: 'Probar regla' })
    expect(within(d).getByText(/Esta es una simulación\. No envía correos, no modifica el servidor y no garantiza/)).toBeInTheDocument()
    await usuario.type(within(d).getByLabelText('Remitente de ejemplo'), 'x@gmail.com')
    await usuario.type(within(d).getByLabelText('Destinatario de ejemplo'), 'brian@mayecy.com')
    await usuario.click(within(d).getByRole('button', { name: 'Simular' }))
    expect(await within(d).findByText('Se retendría')).toBeInTheDocument()
    expect(within(d).getByText(/Decide: «Retener GTUBE»/)).toBeInTheDocument()
    expect(within(d).getByText(/no está sincronizada/)).toBeInTheDocument()
    const cuerpo = cuerpoDe(api, POST_POL + '/simular')
    expect(cuerpo.mensaje).toMatchObject({ destinatarios: ['brian@mayecy.com'], remitente: 'x@gmail.com' })
    expect(cuerpo.candidata).toBeUndefined()
  })

  it('probar regla desde el asistente incluye la politica sin guardar solo si el usuario lo deja marcado', async () => {
    const { api, usuario } = await pagina(GESTION, {
      [RUTA_POL]: () => respuesta(200, []),
      [POST_POL + '/simular']: () => respuesta(200, { tipo: 'SIMULACION', aplicadaEnGateway: false, accionResultante: 'RECHAZAR', codigoGanadora: 'CANDIDATA',
        coincidentes: [{ codigo: 'CANDIDATA', prioridad: 100, accion: 'RECHAZAR', candidata: true }], evaluadas: 1, advertencias: [] }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Crear política' }))
    const d = await screen.findByRole('dialog', { name: 'Crear política' })
    await usuario.click(within(d).getByRole('radio', { name: /Bloquear/ }))
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    await usuario.type(within(d).getByLabelText('Remitentes'), 'spam.example')
    await usuario.click(within(d).getByRole('button', { name: 'Siguiente' }))
    await usuario.click(within(d).getByRole('button', { name: 'Probar regla' }))
    const p = await screen.findByRole('dialog', { name: 'Probar regla' })
    await usuario.type(within(p).getByLabelText('Remitente de ejemplo'), 'a@spam.example')
    await usuario.click(within(p).getByRole('button', { name: 'Simular' }))
    expect(await within(p).findByText('Se rechazaría')).toBeInTheDocument()
    expect(cuerpoDe(api, POST_POL + '/simular').candidata).toMatchObject({ prioridad: 100, accion: 'RECHAZAR', condiciones: { remitentes: ['@spam.example'] } })
  })

  it('si el servidor no informa la sincronizacion se muestra como desconocida, nunca como texto interno sin traducir', async () => {
    const { sincronizacion: _omitida, ...sinSync } = politica({ estado: 'APLICADA', versionVigente: 2 })
    void _omitida
    await pagina(GESTION, { [RUTA_POL]: () => respuesta(200, [sinSync]), 'GET /api/integraciones/fuentes/g-1/politicas-correo/conflictos': () => respuesta(200, []) })
    expect(await screen.findByText(/Sincronización desconocida/)).toBeInTheDocument()
    expect(screen.queryByText(/sync\.undefined|policies\.sync/)).not.toBeInTheDocument()
  })

  it('si falla la revision de conflictos se muestra el error real y no un exito ficticio', async () => {
    await pagina(GESTION, {
      [RUTA_POL]: () => respuesta(200, [politica({ estado: 'APLICADA', sincronizacion: 'SINCRONIZADA', versionVigente: 2 })]),
      'GET /api/integraciones/fuentes/g-1/politicas-correo/conflictos': () => respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }),
    })
    const alerta = await screen.findByText(/No se pudo revisar si hay conflictos entre políticas\./)
    expect(alerta.closest('[role="alert"]')).not.toBeNull()
    expect(screen.queryByText(/Sin conflictos/)).not.toBeInTheDocument()
  })
})
