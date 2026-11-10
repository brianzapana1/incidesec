import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { montar, perfilDe, respuesta, simularApi } from '@/test/helpers'

// Mocks de fetch con el contrato de /api/auth/me y /api/auth/mfa/factores: no es una prueba contra Spring Boot.
const factores = (extra: object = {}) => ({
  mfaObligatorio: false, disponibles: { totp: true, correo: true }, permitidos: { totp: true, correo: true }, factores: [], codigosRecuperacionDisponibles: 0, ...extra,
})

async function inicio(perfilExtra: object, f = factores()) {
  const api = simularApi({
    'GET /api/auth/me': () => respuesta(200, perfilDe([], perfilExtra)),
    'GET /api/auth/mfa/factores': () => respuesta(200, f),
  }, { conSesion: true })
  const usuario = userEvent.setup()
  const vista = await montar('/')
  return { api, usuario, ...vista }
}

describe('bienvenida del primer acceso (dentro del inicio)', () => {
  it('se muestra en el inicio, ofrece activar MFA y se puede omitir', async () => {
    const { usuario, router } = await inicio({ primerAcceso: true })
    expect(await screen.findByRole('heading', { name: 'Le damos la bienvenida a IncideSec' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/') // no es otra ruta ni pestaña
    expect(await screen.findByRole('link', { name: 'Configurar verificación en dos pasos' })).toHaveAttribute('href', '/cuenta/seguridad')
    await usuario.click(screen.getByRole('button', { name: 'Omitir por ahora' }))
    expect(screen.queryByRole('heading', { name: 'Le damos la bienvenida a IncideSec' })).not.toBeInTheDocument()
    expect(localStorage.length + sessionStorage.length).toBe(0)
  })

  it('no se muestra en accesos posteriores', async () => {
    await inicio({ primerAcceso: false })
    await screen.findByRole('heading', { name: /Hola, Ana/ })
    expect(screen.queryByRole('heading', { name: 'Le damos la bienvenida a IncideSec' })).not.toBeInTheDocument()
  })

  it('no ofrece MFA si la politica no lo permite o ya hay un factor activo', async () => {
    const { unmount } = await inicio({ primerAcceso: true }, factores({ permitidos: { totp: false, correo: false } }))
    expect(await screen.findByRole('heading', { name: 'Le damos la bienvenida a IncideSec' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Configurar verificación en dos pasos' })).not.toBeInTheDocument()
    unmount()
    await inicio({ primerAcceso: true }, factores({ factores: [{ id: 'f', tipo: 'TOTP', estado: 'ACTIVO', creadoAt: null, confirmadoAt: null, ultimoUsoAt: null }] }))
    expect(await screen.findByRole('heading', { name: 'Le damos la bienvenida a IncideSec' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Configurar verificación en dos pasos' })).not.toBeInTheDocument()
  })

  it('una sesion restringida (MFA o cambio de contrasena pendiente) no ve la bienvenida: primero completa lo de seguridad', async () => {
    await inicio({ primerAcceso: true, mfaInscripcionRequerida: true })
    expect(screen.queryByRole('heading', { name: 'Le damos la bienvenida a IncideSec' })).not.toBeInTheDocument()
  })
})
