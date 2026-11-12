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

  it('bloque de codigo como <pre> de solo texto, cerrado aunque el modelo no lo cierre', () => {
    const { container } = render(<TextoMarkdown texto={'Ejemplo:\n```python\nprint("<b>x</b>")\n- no es lista\n\nfin sin cerrar'} />)
    const pre = container.querySelector('pre > code')
    expect(pre).toHaveTextContent('print("<b>x</b>")')
    expect(pre?.textContent).toContain('- no es lista')
    expect(container.querySelector('b, ul')).toBeNull()
    expect(screen.getByText('Ejemplo:')).toBeInTheDocument()
  })

  it('conserva el orden: un parrafo entre pasos corta la lista y el numero inicial se respeta', () => {
    const { container } = render(<TextoMarkdown texto={'1. Paso uno\nexplicacion intermedia\n2. Paso dos\n\n### Titulo\n- a'} />)
    const orden = [...container.querySelectorAll('li, p, h3')].map((e) => e.textContent)
    expect(orden).toEqual(['Paso uno', 'explicacion intermedia', 'Paso dos', 'Titulo', 'a'])
    expect(container.querySelectorAll('ol')[1]).toHaveAttribute('start', '2')
    expect(screen.getByRole('heading', { name: 'Titulo' })).toBeInTheDocument()
  })

  it('nunca interpreta HTML ni enlaces del modelo', () => {
    const { container } = render(<TextoMarkdown texto={'<img src=x onerror=alert(1)> <script>alert(1)</script> [clic](javascript:alert(1))'} />)
    expect(container.querySelector('img, script, a')).toBeNull()
    expect(container).toHaveTextContent('<img src=x onerror=alert(1)>')
  })
})
