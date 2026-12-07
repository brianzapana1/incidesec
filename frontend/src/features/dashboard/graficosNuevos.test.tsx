import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import { BarrasApiladas, Donut, Kpi, Variacion } from './graficos'

describe('graficos del dashboard', () => {
  it('la variacion frente al periodo anterior es un porcentaje; sin dato previo no inventa nada', () => {
    const { rerender, container } = render(<Variacion actual={15} previo={10} />)
    expect(container).toHaveTextContent('▲ 50 % vs periodo anterior')
    rerender(<Variacion actual={5} previo={10} />)
    expect(container).toHaveTextContent('▼ 50 %')
    rerender(<Variacion actual={3} previo={0} />)
    expect(container).toHaveTextContent('sin eventos en el periodo anterior')
    rerender(<Variacion actual={3} previo={null} />)
    expect(container).toBeEmptyDOMElement()
  })

  it('el KPI muestra la variacion solo si hay periodo anterior', () => {
    render(<Kpi titulo="Alertas" valor={8} previo={4} />)
    expect(screen.getByText(/▲ 100 %/)).toBeInTheDocument()
  })

  it('el donut muestra el total centrado y un tooltip por segmento', () => {
    const { container } = render(<Donut titulo="Por sospecha" datos={{ INFORMATIVA: 6, SOSPECHOSA: 3, ALTA: 1 }} etiqueta={(k) => k} />)
    expect(screen.getByText('10')).toBeInTheDocument()
    expect(screen.getByText('total')).toBeInTheDocument()
    expect(container.querySelector('circle title')?.textContent).toBe('INFORMATIVA: 6 (60 %)')
  })

  it('las barras apiladas muestran los valores en el tooltip de cada barra y declaran un periodo sin eventos', () => {
    const series = [{ clave: 'a' as const, nombre: 'Informativas', relleno: 'fill-fg-muted', punto: 'bg-fg-muted' }, { clave: 'c' as const, nombre: 'Alta', relleno: 'fill-danger', punto: 'bg-danger' }]
    const { container, rerender } = render(<BarrasApiladas titulo="Por dia" unidad="por dia" series={series} puntos={[{ etiqueta: '2026-12-05', a: 4, b: 0, c: 1, d: 0 }, { etiqueta: '2026-12-06', a: 0, b: 0, c: 0, d: 0 }]} />)
    expect(container.querySelector('g title')?.textContent).toBe('2026-12-05: Informativas 4, Alta 1')
    expect(container.querySelectorAll('rect')).toHaveLength(2) // la barra sin eventos no dibuja un cero
    rerender(<BarrasApiladas titulo="Por dia" unidad="por dia" series={series} puntos={[{ etiqueta: '2026-12-05', a: 0, b: 0, c: 0, d: 0 }]} />)
    expect(screen.getByText(/No hubo eventos/i)).toBeInTheDocument()
  })
})
