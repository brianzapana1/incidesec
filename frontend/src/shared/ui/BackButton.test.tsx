import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, useLocation } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import { BackButton } from './BackButton'

const Donde = () => <p data-testid="donde">{useLocation().pathname}</p>

function montar(inicial: string[], indice?: number) {
  const router = createMemoryRouter(
    [
      { path: '/incidentes', element: <Donde /> },
      { path: '/otra', element: <Donde /> },
      { path: '/incidentes/1', element: <><Donde /><BackButton fallback="/incidentes">Volver</BackButton></> },
    ],
    { initialEntries: inicial, initialIndex: indice },
  )
  render(<RouterProvider router={router} />)
  return router
}

describe('BackButton', () => {
  it('sin pantalla anterior de la app (URL abierta directamente) va a la ruta de respaldo', async () => {
    const router = montar(['/incidentes/1'])
    await userEvent.click(screen.getByRole('button', { name: 'Volver' }))
    expect(router.state.location.pathname).toBe('/incidentes')
  })

  it('con historial retrocede a la pantalla de la que se vino', async () => {
    const router = montar(['/otra', '/incidentes/1'], 1)
    await router.navigate('/incidentes/1') // entrada con clave propia, no "default"
    await userEvent.click(await screen.findByRole('button', { name: 'Volver' }))
    expect(router.state.location.pathname).toBe('/incidentes/1')
    await router.navigate('/otra')
    await router.navigate('/incidentes/1')
    await userEvent.click(await screen.findByRole('button', { name: 'Volver' }))
    expect(router.state.location.pathname).toBe('/otra')
  })

  it('es un boton con icono, nombre accesible y foco alcanzable por teclado', async () => {
    montar(['/incidentes/1'])
    const b = screen.getByRole('button', { name: 'Volver' })
    expect(b.querySelector('svg')).toHaveAttribute('aria-hidden', 'true')
    await userEvent.tab()
    expect(b).toHaveFocus()
  })
})
