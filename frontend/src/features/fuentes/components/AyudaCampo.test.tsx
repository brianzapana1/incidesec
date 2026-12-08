import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import i18n from '@/i18n'
import { AyudaCampo, CAMPOS_AYUDA } from './AyudaCampo'

afterEach(() => { vi.restoreAllMocks(); void i18n.changeLanguage('es') })

describe('AyudaCampo (Nexo por campo en politicas)', () => {
  it.each(['es', 'en'])('cada campo explica las 7 partes en %s, sin consultar la red ni repetir solo la etiqueta', async (idioma) => {
    await i18n.changeLanguage(idioma)
    const red = vi.spyOn(globalThis, 'fetch')
    const usuario = userEvent.setup()
    for (const campo of CAMPOS_AYUDA) {
      const { unmount } = render(<AyudaCampo campo={campo} />)
      await usuario.click(screen.getByRole('button', { expanded: false }))
      const nota = screen.getByRole('note')
      const terminos = within(nota).getAllByRole('term')
      expect(terminos).toHaveLength(7)
      const textos = within(nota).getAllByRole('definition').map((d) => d.textContent ?? '')
      for (const x of textos) expect(x.trim().length).toBeGreaterThan(10)
      expect(new Set(textos).size).toBe(7) // ninguna parte repite a otra
      unmount()
    }
    expect(red).not.toHaveBeenCalled() // ni modelo ni conversacion
  })

  it('se abre y se cierra, y expone el estado a los lectores de pantalla', async () => {
    const usuario = userEvent.setup()
    render(<AyudaCampo campo="spf" />)
    const boton = screen.getByRole('button', { name: /Ayuda de Nexo sobre el campo: SPF/ })
    expect(boton).toHaveAttribute('aria-expanded', 'false')
    await usuario.click(boton)
    expect(boton).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getByRole('note')).toHaveTextContent(/FAIL no demuestra por sí solo phishing/)
    await usuario.click(screen.getByRole('button', { name: 'Cerrar ayuda' }))
    expect(screen.queryByRole('note')).toBeNull()
  })
})
