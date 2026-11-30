import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { montar, perfilDe, respuesta, simularApi } from '@/test/helpers'

// Mock de fetch con el contrato de /api/capacidades (CapacidadesController): no es una prueba contra Spring Boot.
const cap = (codigo: string, estado: string) => ({ codigo, estado })

describe('capacidades del despliegue (inicio)', () => {
  it('dice la verdad: lo no incluido se muestra como «No incluido» y el almacen efimero como temporal', async () => {
    simularApi({
      'GET /api/auth/me': () => respuesta(200, perfilDe([])),
      'GET /api/capacidades': () => respuesta(200, { entorno: 'CLOUD', capacidades: [cap('IA_CLASIFICACION', 'NO_CONFIGURADO'), cap('MFA_TOTP', 'CONFIGURADO'), cap('ALMACEN_EVIDENCIAS', 'EFIMERO')] }),
    }, { conSesion: true })
    await montar('/')
    expect(await screen.findByRole('heading', { name: 'Capacidades de este despliegue' })).toBeInTheDocument()
    expect(screen.getByText(/demostración web \(nube\)/)).toBeInTheDocument()
    expect(screen.getByText('Clasificación asistida por IA').parentElement).toHaveTextContent('No incluido')
    expect(screen.getByText('Segundo factor TOTP').parentElement).toHaveTextContent('Habilitado')
    expect(screen.getByText('Almacén de evidencias').parentElement).toHaveTextContent('Temporal (se pierde al reiniciar)')
  })

  it('si no se pueden consultar, avisa sin inventar estados', async () => {
    simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe([])) }, { conSesion: true })
    await montar('/')
    expect(await screen.findByText('No se pudo consultar las capacidades.')).toBeInTheDocument()
  })
})
