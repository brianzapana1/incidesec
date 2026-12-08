import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import { ListaPaginada } from './ListaPaginada'

function Demo({ total, por, adaptable }: { total: number; por: number; adaptable?: boolean }) {
  const [p, setP] = useState(0)
  const visibles = Array.from({ length: total }, (_, i) => i + 1).slice(p * por, (p + 1) * por)
  return (
    <ListaPaginada total={total} pagina={p} porPagina={por} onPagina={setP} remPorElemento={2} alturaAdaptable={adaptable} etiqueta="Demo">
      <ul data-testid="lista">{visibles.map((n) => <li key={n}>fila {n}</li>)}</ul>
    </ListaPaginada>
  )
}

describe('ListaPaginada', () => {
  it('muestra la paginacion arriba y abajo, sincronizada, con total y pagina', async () => {
    const usuario = userEvent.setup()
    render(<Demo total={12} por={5} />)
    expect(screen.getAllByRole('navigation')).toHaveLength(2)
    expect(screen.getAllByText(/1–5 de 12/)).toHaveLength(2)
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' })[1]) // abajo
    expect(screen.getAllByText(/6–10 de 12/)).toHaveLength(2) // arriba sincronizado
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' })[0])
    expect(screen.getAllByText(/11–12 de 12/)).toHaveLength(2)
    expect(screen.getAllByText(/fila/)).toHaveLength(2) // solo los registros reales: nada ficticio
  })

  it('la ultima pagina incompleta reserva el alto de una pagina completa; la completa no fija alto', async () => {
    const usuario = userEvent.setup()
    render(<Demo total={12} por={5} />)
    const reservado = () => screen.getByTestId('lista').parentElement!.parentElement as HTMLElement
    expect(reservado().style.minHeight).toBe('')
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' })[0])
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' })[0])
    expect(reservado().style.minHeight).not.toBe('') // jsdom no mide: se usa la estimacion por elemento (2 rem x 5)
  })

  it('con alturaAdaptable la ultima pagina NO reserva el alto de una pagina completa (Mensajes retenidos)', async () => {
    const usuario = userEvent.setup()
    render(<Demo total={6} por={5} adaptable />)
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' })[0])
    expect(screen.getAllByText(/fila/)).toHaveLength(1)
    expect((screen.getByTestId('lista').parentElement!.parentElement as HTMLElement).style.minHeight).toBe('')
  })

  it('con una sola pagina no muestra controles ni reserva altura', () => {
    render(<Demo total={3} por={5} />)
    expect(screen.queryByRole('navigation')).toBeNull()
    expect(screen.getAllByText(/fila/)).toHaveLength(3)
  })
})
