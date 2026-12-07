import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import '@/i18n'
import { AyudaNexo } from './components/AyudaNexo'
import { TextoEscrito } from './components/TextoEscrito'
import { EVENTO_PREGUNTAR_NEXO } from './lib/preguntarNexo'

afterEach(() => vi.useRealTimers())

describe('ayuda contextual de Nexo', () => {
  it('abre un popover de glosario sin consultar al modelo; «Preguntar a Nexo» envia UNA pregunta con el contexto y cierra', async () => {
    const preguntas: string[] = []
    const oir = (e: Event) => preguntas.push((e as CustomEvent<string>).detail)
    window.addEventListener(EVENTO_PREGUNTAR_NEXO, oir)
    const usuario = userEvent.setup()
    render(<AyudaNexo tema="wazuhTecnico" contexto="Wazuh regla 60608" />)
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo: Detalle técnico de Wazuh/ }))
    const dialogo = screen.getByRole('dialog', { name: 'Detalle técnico de Wazuh' })
    expect(dialogo).toHaveTextContent('no es una probabilidad de ataque')
    expect(dialogo).toHaveTextContent('No consulta al modelo hasta que usted pregunte')
    expect(preguntas).toEqual([]) // abrir la ayuda no pregunta nada
    await usuario.click(screen.getByRole('button', { name: 'Preguntar a Nexo' }))
    expect(preguntas).toHaveLength(1)
    expect(preguntas[0]).toContain('Detalle técnico de Wazuh')
    expect(preguntas[0]).toContain('(Wazuh regla 60608)')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    window.removeEventListener(EVENTO_PREGUNTAR_NEXO, oir)
  })

  it('Escape y el clic exterior cierran el popover', async () => {
    const usuario = userEvent.setup()
    render(<div><AyudaNexo tema="senales" /><p>fuera</p></div>)
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo/ }))
    await usuario.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo/ }))
    await usuario.click(screen.getByText('fuera'))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})

describe('texto escrito letra por letra', () => {
  it('escribe progresivamente mientras esta activo y se contrae al desactivarse', () => {
    vi.useFakeTimers()
    const { rerender, container } = render(<TextoEscrito texto="Hola" activo={false} ms={10} />)
    const visible = () => container.querySelector('span[aria-hidden]')!.textContent!.replace(/ /g, '')
    expect(visible()).toBe('')
    rerender(<TextoEscrito texto="Hola" activo ms={10} />)
    act(() => { vi.advanceTimersByTime(25) })
    expect(visible()).toBe('Ho')
    act(() => { vi.advanceTimersByTime(100) })
    expect(visible()).toBe('Hola')
    rerender(<TextoEscrito texto="Hola" activo={false} ms={10} />)
    act(() => { vi.advanceTimersByTime(5) })
    expect(visible()).toBe('')
    expect(container.querySelector('.sr-only')!.textContent).toBe('Hola') // lectores de pantalla: texto completo siempre
  })
})
