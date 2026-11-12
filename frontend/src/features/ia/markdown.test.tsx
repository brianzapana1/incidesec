import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { TextoMarkdown } from './components/TextoMarkdown'

describe('Markdown minimo del asistente', () => {
  it('parrafos, titulos, listas, negrita y codigo como elementos React', () => {
    const { container } = render(
      <TextoMarkdown texto={'### Hechos registrados\nEl incidente [INC-000001] sigue **abierto**.\n\n1. Revise `cabeceras`\n2. Cambie la clave\n\n- uno\n- dos'} />,
    )
    expect(screen.getByText('Hechos registrados')).toHaveClass('font-semibold')
    expect(container.querySelector('strong')).toHaveTextContent('abierto')
    expect(container.querySelector('code')).toHaveTextContent('cabeceras')
    expect(container.querySelectorAll('ol > li')).toHaveLength(2)
    expect(container.querySelectorAll('ul > li')).toHaveLength(2)
    expect(screen.getByText(/\[INC-000001\]/)).toBeInTheDocument()
  })

  it('nunca interpreta HTML ni enlaces del modelo', () => {
    const { container } = render(<TextoMarkdown texto={'<img src=x onerror=alert(1)> <script>alert(1)</script> [clic](javascript:alert(1))'} />)
    expect(container.querySelector('img, script, a')).toBeNull()
    expect(container).toHaveTextContent('<img src=x onerror=alert(1)>')
  })
})
