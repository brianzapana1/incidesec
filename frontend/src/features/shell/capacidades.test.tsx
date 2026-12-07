import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { montar, perfilDe, respuesta, simularApi } from '@/test/helpers'

// Mock de fetch (no es una prueba contra Spring Boot). S97: la tarjeta «Estado de los servicios» ya NO se muestra en Conexiones; el endpoint /api/capacidades sigue existiendo
// (lo usa la pantalla para saber, p. ej., si el sondeo PULL de Wazuh esta habilitado) y las funciones no se desactivan.
describe('Conexiones sin la tarjeta «Estado de los servicios»', () => {
  it('no se muestra la tarjeta ni los estados de los servicios, pero Conexiones sigue mostrando sus fuentes', async () => {
    simularApi({
      'GET /api/auth/me': () => respuesta(200, perfilDe(['FUENTES_LEER'])),
      'GET /api/capacidades': () => respuesta(200, { entorno: 'CLOUD', capacidades: [{ codigo: 'IA_CLASIFICACION', estado: 'NO_CONFIGURADO' }, { codigo: 'MFA_TOTP', estado: 'CONFIGURADO' }] }),
      'GET /api/integraciones/fuentes': () => respuesta(200, []),
    }, { conSesion: true })
    await montar('/integraciones/fuentes')
    expect(await screen.findByRole('heading', { level: 1 })).toBeInTheDocument()
    expect(screen.queryByText('Estado de los servicios')).toBeNull()
    expect(screen.queryByText('Clasificación asistida por IA')).toBeNull()
    expect(screen.queryByText('Segundo factor TOTP')).toBeNull()
  })
})
