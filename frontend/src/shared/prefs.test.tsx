import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ponerEsquemaSistema } from '@/test/setup'
import { montar, simularApi } from '@/test/helpers'

describe('internacionalizacion ES <-> EN sin recarga', () => {
  it('cambia el idioma conservando lo escrito en el formulario, sin llamadas HTTP ni recarga', async () => {
    const api = simularApi({})
    const recargar = vi.fn()
    vi.stubGlobal('location', { ...window.location, reload: recargar })
    const usuario = userEvent.setup()
    montar('/login')
    await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
    await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
    await usuario.type(screen.getByLabelText('Contraseña'), 'clave-parcial')

    await usuario.click(screen.getByRole('button', { name: 'EN' }))

    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
    expect(screen.getByLabelText('Organization domain')).toHaveValue('lab.example')
    expect(screen.getByLabelText('Email address')).toHaveValue('ana@lab.example')
    expect(screen.getByLabelText('Password')).toHaveValue('clave-parcial')
    expect(document.documentElement.lang).toBe('en')
    expect(api.mock).not.toHaveBeenCalled()
    expect(recargar).not.toHaveBeenCalled()
    expect(screen.queryByText(/^auth\.|^common\./)).not.toBeInTheDocument() // sin claves a la vista

    await usuario.click(screen.getByRole('button', { name: 'ES' }))
    expect(screen.getByLabelText('Contraseña')).toHaveValue('clave-parcial')
    expect(document.documentElement.lang).toBe('es')
  })

  it('traduce tambien los errores de validacion ya visibles', async () => {
    const usuario = userEvent.setup()
    montar('/login')
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findAllByText('Este campo es obligatorio.')).toHaveLength(3)
    await usuario.click(screen.getByRole('button', { name: 'EN' }))
    expect(screen.getAllByText('This field is required.')).toHaveLength(3)
  })

  it('persiste solo la preferencia de idioma', async () => {
    const usuario = userEvent.setup()
    montar('/login')
    await usuario.click(screen.getByRole('button', { name: 'EN' }))
    expect(localStorage.getItem('incidesec.lang')).toBe('en')
    expect(Object.keys({ ...localStorage })).toEqual(['incidesec.lang'])
  })
})

describe('almacenamiento del navegador bloqueado', () => {
  it('tema e idioma siguen funcionando en memoria si localStorage lanza error', async () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new DOMException('bloqueado', 'SecurityError') })
    const usuario = userEvent.setup()
    montar('/login')
    await usuario.click(screen.getByRole('button', { name: 'Oscuro' }))
    expect(document.documentElement).toHaveClass('dark')
    await usuario.click(screen.getByRole('button', { name: 'EN' }))
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })
})

describe('tema claro / oscuro / sistema', () => {
  it('aplica y persiste la preferencia elegida', async () => {
    const usuario = userEvent.setup()
    montar('/login')
    await usuario.click(screen.getByRole('button', { name: 'Oscuro' }))
    expect(document.documentElement).toHaveClass('dark')
    expect(localStorage.getItem('incidesec.theme')).toBe('dark')
    await usuario.click(screen.getByRole('button', { name: 'Claro' }))
    expect(document.documentElement).not.toHaveClass('dark')
    expect(localStorage.getItem('incidesec.theme')).toBe('light')
  })

  it('"Sistema" sigue prefers-color-scheme', async () => {
    ponerEsquemaSistema(true)
    const usuario = userEvent.setup()
    montar('/login')
    await usuario.click(screen.getByRole('button', { name: 'Sistema' }))
    expect(document.documentElement).toHaveClass('dark')
    expect(screen.getByRole('button', { name: 'Sistema' })).toHaveAttribute('aria-pressed', 'true')
    ponerEsquemaSistema(false)
  })

  it('restaura la preferencia guardada al iniciar', () => {
    localStorage.setItem('incidesec.theme', 'dark')
    montar('/login')
    expect(screen.getByRole('button', { name: 'Oscuro' })).toHaveAttribute('aria-pressed', 'true')
    expect(document.documentElement).toHaveClass('dark')
  })
})
