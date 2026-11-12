import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mocks de fetch con el contrato real de AgenteController y FuenteController: NO es Wazuh ni el backend real.
const fuente = { id: 'f-1', tipo: 'WAZUH', clave: 'wazuh-lab', nombre: 'Wazuh laboratorio', modo: 'PULL', endpointPublico: null, configuracion: {},
  tieneReferenciaSecreto: false, activa: true, intervaloSegundos: null, creadaAt: '2026-11-10T10:00:00Z', updatedAt: '2026-11-10T10:00:00Z' }
const agente = { id: 'a-1', fuenteId: 'f-1', activoId: null, wazuhAgentId: null, nombreEquipo: 'PC-CONTA-01', estadoVinculacion: 'SOLICITADO',
  estadoConexion: 'DESCONOCIDO', solicitadoAt: '2026-11-12T10:00:00Z', aprobadoAt: null, revocadoAt: null, motivoRevocacion: null }
const pagina = (contenido: unknown[]) => ({ contenido, pagina: 0, tamano: 100, total: contenido.length })

function entrar(permisos: string[], rutas: Rutas = {}) {
  const api = simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), 'GET /api/integraciones/fuentes': () => respuesta(200, [fuente]),
    'GET /api/integraciones/agentes-wazuh': () => respuesta(200, pagina([agente])), ...rutas }, { conSesion: true })
  return { api, montaje: montar('/integraciones/agentes'), usuario: userEvent.setup() }
}

describe('agentes Wazuh (autorizacion administrativa)', () => {
  it('solo lectura: lista con la advertencia de que no hay conexion real y sin acciones', async () => {
    const { montaje } = entrar(['AGENTES_LEER', 'FUENTES_LEER'])
    await montaje
    expect(await screen.findByText('PC-CONTA-01')).toBeInTheDocument()
    expect(screen.getByText(/no significa que esté instalado ni conectado/)).toBeInTheDocument()
    expect(screen.getByText('Desconocida')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aprobar' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Solicitar' })).not.toBeInTheDocument()
  })

  it('sin AGENTES_LEER la ruta queda protegida y no se consulta la API', async () => {
    const { api, montaje } = entrar(['INCIDENTES_LEER'])
    await montaje
    expect(await screen.findByText(/No tiene acceso/)).toBeInTheDocument()
    expect(api.cuenta('GET /api/integraciones/agentes-wazuh')).toBe(0)
  })

  it('aprobar exige el ID de Wazuh y la contrasena actual, y se envian al backend', async () => {
    let aprobado = false
    const { api, montaje, usuario } = entrar(['AGENTES_LEER', 'AGENTES_APROBAR', 'FUENTES_LEER'], {
      'GET /api/integraciones/agentes-wazuh': () => respuesta(200, pagina([aprobado ? { ...agente, estadoVinculacion: 'APROBADO', wazuhAgentId: '001' } : agente])),
      'POST /api/integraciones/agentes-wazuh/a-1/aprobar': () => { aprobado = true; return respuesta(200, { ...agente, estadoVinculacion: 'APROBADO', wazuhAgentId: '001' }) },
    })
    await montaje
    await usuario.click(await screen.findByRole('button', { name: 'Aprobar' }))
    const form = screen.getByRole('form', { name: 'Aprobar el agente PC-CONTA-01' })
    await usuario.type(within(form).getByLabelText('ID del agente en Wazuh'), '001')
    await usuario.type(within(form).getByLabelText('Su contraseña actual (reautenticación)'), 'Secreta-123')
    await usuario.click(within(form).getByRole('button', { name: 'Aprobar' }))
    expect(await screen.findByRole('cell', { name: 'Aprobado' })).toBeInTheDocument()
    const post = api.llamadas.find((l) => l.clave === 'POST /api/integraciones/agentes-wazuh/a-1/aprobar')!
    expect(JSON.parse(post.init.body as string)).toEqual({ passwordActual: 'Secreta-123', wazuhAgentId: '001' })
    expect(screen.getByRole('button', { name: 'Revocar' })).toBeInTheDocument()
  })

  it('solicitar: error del backend traducido (fuente que no es WAZUH)', async () => {
    const { montaje, usuario } = entrar(['AGENTES_LEER', 'AGENTES_SOLICITAR', 'FUENTES_LEER'], {
      'POST /api/integraciones/agentes-wazuh': () => respuesta(400, { codigo: 'FUENTE_NO_WAZUH', mensaje: 'x' }),
    })
    await montaje
    await usuario.selectOptions(await screen.findByLabelText('Fuente Wazuh'), 'f-1')
    await usuario.type(screen.getByLabelText('Nombre del equipo'), 'PC-02')
    await usuario.click(screen.getByRole('button', { name: 'Solicitar' }))
    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })
})
