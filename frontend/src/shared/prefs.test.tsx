import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ponerEsquemaSistema } from '@/test/setup'
import { montar, simularApi } from '@/test/helpers'

type Usuario = ReturnType<typeof userEvent.setup>
/** Abre el menu del selector (por su nombre accesible "Idioma: ..." / "Tema: ...") y elige la opcion. */
async function elegir(usuario: Usuario, boton: RegExp, opcion: string) {
  await usuario.click(screen.getByRole('button', { name: boton }))
  await usuario.click(screen.getByRole('menuitemradio', { name: opcion }))
}
const aEnglish = (u: Usuario) => elegir(u, /^Idioma:/, 'English')
const aEspanol = (u: Usuario) => elegir(u, /^Language:/, 'Español')

describe('internacionalizacion ES <-> EN sin recarga', () => {
  it('cambia el idioma conservando lo escrito en el formulario, sin llamadas HTTP ni recarga', async () => {
    const api = simularApi({})
    const recargar = vi.fn()
    vi.stubGlobal('location', { ...window.location, reload: recargar })
    const usuario = userEvent.setup()
    await montar('/login')
    await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
    await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
    await usuario.type(screen.getByLabelText('Contraseña'), 'clave-parcial')

    await aEnglish(usuario)

    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
    expect(screen.getByLabelText('Organization domain')).toHaveValue('lab.example')
    expect(screen.getByLabelText('Email address')).toHaveValue('ana@lab.example')
    expect(screen.getByLabelText('Password')).toHaveValue('clave-parcial')
    expect(document.documentElement.lang).toBe('en')
    expect(api.llamadas.map((l) => l.clave)).toEqual(['GET /api/auth/me']) // solo la restauracion de sesion al cargar
    expect(recargar).not.toHaveBeenCalled()
    expect(screen.queryByText(/^auth\.|^common\./)).not.toBeInTheDocument() // sin claves a la vista

    await aEspanol(usuario)
    expect(screen.getByLabelText('Contraseña')).toHaveValue('clave-parcial')
    expect(document.documentElement.lang).toBe('es')
  })

  it('traduce tambien los errores de validacion ya visibles', async () => {
    const usuario = userEvent.setup()
    await montar('/login')
    await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
    expect(await screen.findAllByText('Este campo es obligatorio.')).toHaveLength(3)
    await aEnglish(usuario)
    expect(screen.getAllByText('This field is required.')).toHaveLength(3)
  })

  it('persiste solo la preferencia de idioma', async () => {
    const usuario = userEvent.setup()
    await montar('/login')
    await aEnglish(usuario)
    expect(localStorage.getItem('incidesec.lang')).toBe('en')
    expect(Object.keys({ ...localStorage })).toEqual(['incidesec.lang'])
  })

  it('el menu de idioma es un menu accesible: opciones Español/English, Escape cierra y devuelve el foco', async () => {
    const usuario = userEvent.setup()
    await montar('/login')
    const boton = screen.getByRole('button', { name: 'Idioma: Español' })
    expect(boton).toHaveAttribute('aria-haspopup', 'menu')
    expect(boton).toHaveAttribute('aria-expanded', 'false')
    await usuario.click(boton)
    expect(boton).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getAllByRole('menuitemradio').map((o) => o.textContent)).toEqual(['Español', 'English'])
    expect(screen.getByRole('menuitemradio', { name: 'Español' })).toHaveAttribute('aria-checked', 'true')
    expect(screen.getByRole('menuitemradio', { name: 'Español' })).toHaveFocus()
    await usuario.keyboard('{ArrowDown}')
    expect(screen.getByRole('menuitemradio', { name: 'English' })).toHaveFocus()
    await usuario.keyboard('{Escape}')
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
    expect(boton).toHaveFocus()
    expect(screen.getByRole('button', { name: 'Idioma: Español' })).toBeInTheDocument() // Escape no cambia nada
  })

  it('se elige con teclado (Enter sobre la opcion)', async () => {
    const usuario = userEvent.setup()
    await montar('/login')
    await usuario.click(screen.getByRole('button', { name: /^Idioma:/ }))
    await usuario.keyboard('{ArrowDown}{Enter}')
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })
})

describe('almacenamiento del navegador bloqueado', () => {
  it('tema e idioma siguen funcionando en memoria si localStorage lanza error', async () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new DOMException('bloqueado', 'SecurityError') })
    const usuario = userEvent.setup()
    await montar('/login')
    await elegir(usuario, /^Tema:/, 'Oscuro')
    expect(document.documentElement).toHaveClass('dark')
    await aEnglish(usuario)
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })
})

describe('tema claro / oscuro', () => {
  it('solo ofrece Claro y Oscuro (sin opcion Sistema)', async () => {
    const usuario = userEvent.setup()
    await montar('/login')
    await usuario.click(screen.getByRole('button', { name: /^Tema:/ }))
    expect(screen.getAllByRole('menuitemradio').map((o) => o.textContent)).toEqual(['Claro', 'Oscuro'])
    expect(screen.queryByText('Sistema')).not.toBeInTheDocument()
  })

  it('aplica y persiste la preferencia elegida', async () => {
    const usuario = userEvent.setup()
    await montar('/login')
    await elegir(usuario, /^Tema:/, 'Oscuro')
    expect(document.documentElement).toHaveClass('dark')
    expect(localStorage.getItem('incidesec.theme')).toBe('dark')
    await elegir(usuario, /^Tema:/, 'Claro')
    expect(document.documentElement).not.toHaveClass('dark')
    expect(localStorage.getItem('incidesec.theme')).toBe('light')
  })

  it('restaura la preferencia guardada al iniciar', async () => {
    localStorage.setItem('incidesec.theme', 'dark')
    await montar('/login')
    expect(screen.getByRole('button', { name: 'Tema: Oscuro' })).toBeInTheDocument()
    expect(document.documentElement).toHaveClass('dark')
  })

  it('sin preferencia guardada usa claro (no depende del sistema)', async () => {
    ponerEsquemaSistema(true)
    await montar('/login')
    expect(screen.getByRole('button', { name: 'Tema: Claro' })).toBeInTheDocument()
    expect(document.documentElement).not.toHaveClass('dark')
    ponerEsquemaSistema(false)
  })

  it('un valor historico "system" se resuelve una vez con el SO y despues no cambia solo', async () => {
    localStorage.setItem('incidesec.theme', 'system')
    ponerEsquemaSistema(true)
    await montar('/login')
    expect(screen.getByRole('button', { name: 'Tema: Oscuro' })).toBeInTheDocument()
    ponerEsquemaSistema(false) // el SO cambia: la interfaz no se mueve
    expect(document.documentElement).toHaveClass('dark')
  })
})
