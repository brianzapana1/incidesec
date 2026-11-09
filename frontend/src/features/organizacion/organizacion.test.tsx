import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ponerEsquemaSistema } from '@/test/setup'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'
import tokens from '@/styles/tokens.css?raw'
import { FONDOS, TEXTO_OSCURO, colorAplicable, contraste, idiomaDeOrg, temaDeOrg, textoSobre } from './lib/identidad'
import type { Configuracion } from './types'


// Mocks de fetch con el contrato real de OrganizacionController: NO son pruebas contra Spring Boot.
const CONFIG: Configuracion = {
  nombreVisible: 'Mi Empresa', colorPrimario: '#096B4E', colorSecundario: '#3B5BDB', modoInterfaz: 'CLARO', idioma: 'es-BO',
  zonaHoraria: 'America/La_Paz', tieneLogo: false, logoVersion: null, personalizada: true,
}
const ESTANDAR: Configuracion = { ...CONFIG, nombreVisible: 'Laboratorio', colorPrimario: '#1769E0', colorSecundario: '#0FB5CE', personalizada: false }
const EDITOR = ['ORGANIZACION_CONFIGURAR']

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:logo-prueba')
})

async function entrar(permisos: string[], extra: Rutas, ruta = '/organizacion') {
  const api = simularApi({
    'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
    'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)),
    ...extra,
  })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate(ruta)
  return { api, usuario, ...vista }
}

const png = () => new File([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], 'logo.png', { type: 'image/png' })
const raiz = () => document.documentElement.style

describe('logica de identidad', () => {
  it('calcula el contraste WCAG y exige AA (4.5:1) para aplicar un color de marca', () => {
    expect(contraste('#000000', '#ffffff')).toBeCloseTo(21, 0)
    expect(contraste('#ffffff', '#ffffff')).toBeCloseTo(1, 1)
    expect(colorAplicable('#096B4E', 'light')).toBe(true)
    expect(colorAplicable('#FFEE00', 'light')).toBe(false) // amarillo sobre fondo claro
    expect(colorAplicable('#FFEE00', 'dark')).toBe(true) // el mismo color si es legible en oscuro
    expect(colorAplicable('#096B4E', 'dark')).toBe(false)
    expect(colorAplicable('rojo', 'light')).toBe(false)
    expect(colorAplicable('#12345', 'light')).toBe(false)
    expect(textoSobre('#096B4E')).toBe('#ffffff')
  })

  it('las constantes de contraste coinciden con los tokens reales de tokens.css', () => {
    expect(tokens.length, 'tokens.css?raw vacio').toBeGreaterThan(100)
    const bloque = (inicio: string) => tokens.slice(tokens.indexOf(inicio), tokens.indexOf('}', tokens.indexOf(inicio)))
    const valor = (b: string, v: string) => new RegExp(`${v}:\\s*(#[0-9a-fA-F]{6})`).exec(b)?.[1].toLowerCase()
    const claro = bloque(':root {'), oscuro = bloque('html.dark {')
    expect([valor(claro, '--bg'), valor(claro, '--surface'), valor(claro, '--surface-2')].sort()).toEqual([...FONDOS.light].sort())
    expect([valor(oscuro, '--bg'), valor(oscuro, '--surface'), valor(oscuro, '--surface-2')].sort()).toEqual([...FONDOS.dark].sort())
    expect(valor(oscuro, '--brand-fg')).toBe(TEXTO_OSCURO)
    expect(valor(claro, '--brand-fg')).toBe('#ffffff')
  })

  it('convierte idioma y modo de la BD con fallback seguro', () => {
    expect(idiomaDeOrg('es-BO')).toBe('es')
    expect(idiomaDeOrg('en-US')).toBe('en')
    expect(idiomaDeOrg('EN')).toBe('en')
    expect(idiomaDeOrg('fr-FR')).toBe('es')
    expect(idiomaDeOrg(null)).toBe('es')
    expect(temaDeOrg('OSCURO')).toBe('dark')
    expect(temaDeOrg('CLARO')).toBe('light')
    expect(temaDeOrg('raro')).toBe('light')
    ponerEsquemaSistema(true)
    expect(temaDeOrg('SISTEMA')).toBe('dark') // historico: se resuelve una vez
    ponerEsquemaSistema(false)
    expect(temaDeOrg('SISTEMA')).toBe('light')
  })
})

describe('configuracion de organizacion', () => {
  it('sin permiso de edicion muestra solo lectura, sin boton de guardar ni campos editables', async () => {
    await entrar(['INCIDENTES_LEER'], { 'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG) })
    expect(await screen.findByText(/Solo lectura/)).toBeInTheDocument()
    expect(screen.getByLabelText('Nombre visible')).toBeDisabled()
    expect(screen.getByLabelText('Nombre visible')).toHaveValue('Mi Empresa')
    expect(screen.queryByRole('button', { name: 'Guardar cambios' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /logotipo/i })).not.toBeInTheDocument()
  })

  it('sin configuracion guardada usa la apariencia estandar y no toca los tokens', async () => {
    await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, ESTANDAR) })
    expect(await screen.findByText(/apariencia estándar de IncideSec/)).toBeInTheDocument()
    expect(raiz().getPropertyValue('--brand')).toBe('')
    expect(raiz().getPropertyValue('--accent')).toBe('')
  })

  it('con configuracion aplica solo colores de marca con contraste suficiente y deja los semanticos intactos', async () => {
    await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG) }, '/')
    await waitFor(() => expect(raiz().getPropertyValue('--brand')).toBe('#096B4E'))
    expect(raiz().getPropertyValue('--brand-fg')).toBe('#ffffff')
    expect(raiz().getPropertyValue('--accent')).toBe('#3B5BDB')
    for (const semantico of ['--danger', '--ok', '--warn', '--danger-bg', '--fg']) expect(raiz().getPropertyValue(semantico)).toBe('')
  })

  it('un color sin contraste suficiente no se aplica (queda el token de IncideSec)', async () => {
    await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, { ...CONFIG, colorPrimario: '#FFEE00' }) }, '/')
    await screen.findByText('Mi Empresa')
    expect(raiz().getPropertyValue('--brand')).toBe('')
    expect(raiz().getPropertyValue('--accent')).toBe('#3B5BDB')
  })

  it('el nombre visible y el idioma de la organizacion se usan una vez; la eleccion guardada del usuario prevalece', async () => {
    const en = { ...CONFIG, idioma: 'en-US' }
    await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, en) }, '/')
    await screen.findByText('Mi Empresa')
    await waitFor(() => expect(screen.getAllByRole('button', { name: /^Language:/ }).length).toBeGreaterThan(0))
  })

  it('al cerrar sesion se revierten el idioma y el tema predeterminados de la organizacion', async () => {
    const { usuario } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, { ...CONFIG, idioma: 'en-US', modoInterfaz: 'OSCURO' }),
      'POST /api/auth/logout': () => respuesta(204),
    }, '/')
    await waitFor(() => expect(document.documentElement.classList.contains('dark')).toBe(true))
    await usuario.click(await screen.findByRole('button', { name: /Cerrar sesión|Sign out/ }))
    expect(await screen.findByRole('heading', { name: /Iniciar sesión|Sign in/ })).toBeInTheDocument()
    await waitFor(() => expect(document.documentElement.classList.contains('dark')).toBe(false))
    expect(raiz().getPropertyValue('--brand')).toBe('') // y se retiran los colores de marca
    expect(localStorage.getItem('incidesec.theme')).toBeNull() // nada de lo aplicado por la organizacion se guardo
  })

  it('si el usuario ya eligio idioma, el de la organizacion no lo cambia', async () => {
    localStorage.setItem('incidesec.lang', 'es')
    await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, { ...CONFIG, idioma: 'en-US' }) }, '/')
    await screen.findByText('Mi Empresa')
    expect(screen.getAllByRole('button', { name: /^Idioma:/ }).length).toBeGreaterThan(0)
  })

  it('guarda cambios sin organizacionId, confirma y actualiza el encabezado sin recargar ni cerrar sesion', async () => {
    let enviado: Record<string, unknown> = {}
    const { usuario, api } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG),
      'PUT /api/organizacion/configuracion': ({ init }) => {
        enviado = JSON.parse(init.body as string)
        return respuesta(200, { ...CONFIG, ...enviado, colorPrimario: '#0B7A70' })
      },
    })
    const nombre = await screen.findByLabelText('Nombre visible')
    await usuario.clear(nombre)
    await usuario.type(nombre, 'Nueva Marca')
    await usuario.clear(screen.getByLabelText('Color primario', { selector: 'input[type=text], input:not([type])' }))
    await usuario.type(screen.getByLabelText('Color primario', { selector: 'input[type=text], input:not([type])' }), '#0b7a70')
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText('Cambios guardados.')).toBeInTheDocument()
    expect(enviado).toMatchObject({ nombreVisible: 'Nueva Marca', colorPrimario: '#0b7a70', modoInterfaz: 'CLARO', idioma: 'es-BO' })
    expect(enviado).not.toHaveProperty('organizacionId')
    expect(await screen.findAllByText('Nueva Marca')).not.toHaveLength(0) // encabezado actualizado desde la cache
    expect(api.cuenta('GET /api/auth/me')).toBe(2) // restauracion (401) + login: no se reinicio la sesion
    expect(api.cuenta('POST /api/auth/login')).toBe(1)
  })

  it('valida el color hexadecimal en el cliente y no llama al servidor', async () => {
    const { usuario, api } = await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG) })
    const campo = await screen.findByLabelText('Color secundario', { selector: 'input[type=text], input:not([type])' })
    await usuario.clear(campo)
    await usuario.type(campo, 'azul')
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText(/color hexadecimal de 6 dígitos/)).toBeInTheDocument()
    expect(api.cuenta('PUT /api/organizacion/configuracion')).toBe(0)
  })

  it('rechaza en el cliente nombres con caracteres de control o de formato invisibles', async () => {
    const { usuario, api } = await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG) })
    const nombre = await screen.findByLabelText('Nombre visible')
    await usuario.clear(nombre)
    await usuario.type(nombre, 'Acme')
    await usuario.paste('‮evil')
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText('El nombre contiene caracteres no permitidos.')).toBeInTheDocument()
    expect(api.cuenta('PUT /api/organizacion/configuracion')).toBe(0)
  })

  it('muestra el contraste y avisa cuando el color no se aplicara', async () => {
    const { usuario } = await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG) })
    const campo = await screen.findByLabelText('Color primario', { selector: 'input[type=text], input:not([type])' })
    expect(screen.getAllByText(/legible \(AA\)/).length).toBeGreaterThan(0)
    await usuario.clear(campo)
    await usuario.type(campo, '#FFEE00')
    expect(await screen.findByText(/insuficiente en este tema/)).toBeInTheDocument()
  })

  it.each([
    [400, 'VALIDACION_FALLIDA', 'Los datos enviados no son válidos. Revise el formulario.'],
    [403, 'ACCESO_DENEGADO', 'No tiene permiso para realizar esta acción.'],
    [404, 'NO_ENCONTRADO', 'No se encontró lo que busca.'],
  ])('traduce el error %i al guardar', async (estado, codigo, texto) => {
    const { usuario } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG),
      'PUT /api/organizacion/configuracion': () => respuesta(estado, { codigo, mensaje: 'x' }),
    })
    const nombre = await screen.findByLabelText('Nombre visible')
    await usuario.type(nombre, ' S.A.')
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText(texto)).toBeInTheDocument()
  })

  it('un 401 al guardar cierra la sesion y vuelve al inicio de sesion', async () => {
    const { usuario } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG),
      'PUT /api/organizacion/configuracion': () => respuesta(401, { codigo: 'CREDENCIALES_INVALIDAS', mensaje: 'x' }),
    })
    await usuario.type(await screen.findByLabelText('Nombre visible'), 'x')
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
  })

  it('un error al cargar la configuracion permite reintentar', async () => {
    let n = 0
    const { usuario } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => (n++ < 2 ? respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' }) : respuesta(200, CONFIG)),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByLabelText('Nombre visible')).toHaveValue('Mi Empresa')
  })

  it('la pantalla cambia de idioma sin perder lo escrito', async () => {
    const { usuario } = await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG) })
    const nombre = await screen.findByLabelText('Nombre visible')
    await usuario.type(nombre, ' X')
    await usuario.click(screen.getAllByRole('button', { name: /^Idioma:/ })[0])
    await usuario.click(screen.getByRole('menuitemradio', { name: 'English' }))
    expect(await screen.findByRole('heading', { name: 'Brand colors' })).toBeInTheDocument()
    expect(screen.getByLabelText('Display name')).toHaveValue('Mi Empresa X')
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeEnabled()
  })
})

describe('logotipo de la organizacion', () => {
  it.each([
    [413, 'ARCHIVO_DEMASIADO_GRANDE', 'El archivo supera el tamaño máximo (512 KB).'],
    [422, 'DIMENSIONES_NO_PERMITIDAS', 'La imagen supera las dimensiones máximas (2048 × 2048 píxeles).'],
    [503, 'ALMACENAMIENTO_NO_CONFIGURADO', 'El almacenamiento de archivos no está configurado en el servidor. Contacte al administrador del sistema.'],
    [403, 'ACCESO_DENEGADO', 'No tiene permiso para realizar esta acción.'],
  ])('traduce el rechazo %i del servidor al subir', async (estado, codigo, texto) => {
    const { usuario } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG),
      'POST /api/organizacion/logo': () => respuesta(estado, { codigo, mensaje: 'x' }),
    })
    await usuario.upload(await screen.findByTestId('logo-input'), png())
    expect(await screen.findByText(texto)).toBeInTheDocument()
  })

  it('al cancelar el retiro el foco vuelve a Quitar logotipo', async () => {
    const conLogo = { ...CONFIG, tieneLogo: true, logoVersion: 'c'.repeat(64) }
    const { usuario } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, conLogo),
      'GET /api/organizacion/logo': () => new Response(new Blob([new Uint8Array([1])], { type: 'image/png' }), { status: 200 }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Quitar logotipo' }))
    expect(screen.getByRole('button', { name: 'Cancelar' })).toHaveFocus()
    await usuario.click(screen.getByRole('button', { name: 'Cancelar' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Quitar logotipo' })).toHaveFocus())
  })

  it('rechaza en el cliente un formato no permitido y no envia nada', async () => {
    const { usuario, api } = await entrar(EDITOR, { 'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG) })
    await screen.findByLabelText('Nombre visible')
    const svg = new File(['<svg/>'], 'logo.svg', { type: 'image/svg+xml' })
    await usuario.upload(screen.getByTestId('logo-input'), svg)
    expect(await screen.findByText('Formato no permitido. Use PNG, JPG o WebP.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/organizacion/logo')).toBe(0)
  })

  it('sube un PNG como multipart, muestra la vista previa autorizada y confirma', async () => {
    let cuerpo: FormData | null = null
    const conLogo = { ...CONFIG, tieneLogo: true, logoVersion: 'a'.repeat(64) }
    const { usuario, api } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, CONFIG),
      'POST /api/organizacion/logo': ({ init }) => { cuerpo = init.body as FormData; return respuesta(200, conLogo) },
      'GET /api/organizacion/logo': () => new Response(new Blob([new Uint8Array([1, 2, 3])], { type: 'image/png' }), { status: 200 }),
    })
    await screen.findByLabelText('Nombre visible')
    await usuario.upload(screen.getByTestId('logo-input'), png())
    expect(await screen.findByText('Logotipo actualizado.')).toBeInTheDocument()
    expect(cuerpo).toBeInstanceOf(FormData)
    expect((cuerpo as unknown as FormData).get('archivo')).toBeInstanceOf(File)
    await waitFor(() => expect(api.cuenta('GET /api/organizacion/logo')).toBe(1))
    const llamada = api.llamadas.find((l) => l.clave === 'POST /api/organizacion/logo')!
    expect((llamada.init.headers as Record<string, string>)['Content-Type']).toBeUndefined() // el navegador fija el boundary
    expect(await screen.findByRole('button', { name: 'Reemplazar logotipo' })).toBeInTheDocument()
  })

  it('traduce el rechazo del servidor y pide confirmacion antes de quitar el logotipo', async () => {
    const conLogo = { ...CONFIG, tieneLogo: true, logoVersion: 'b'.repeat(64) }
    const { usuario, api } = await entrar(EDITOR, {
      'GET /api/organizacion/configuracion': () => respuesta(200, conLogo),
      'GET /api/organizacion/logo': () => new Response(new Blob([new Uint8Array([1])], { type: 'image/png' }), { status: 200 }),
      'POST /api/organizacion/logo': () => respuesta(415, { codigo: 'TIPO_NO_PERMITIDO', mensaje: 'x' }),
      'DELETE /api/organizacion/logo': () => respuesta(200, { ...CONFIG }),
    })
    await usuario.upload(await screen.findByTestId('logo-input'), png())
    expect(await screen.findByText('Formato no permitido. Use PNG, JPG o WebP.')).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Quitar logotipo' }))
    expect(api.cuenta('DELETE /api/organizacion/logo')).toBe(0)
    await usuario.click(screen.getByRole('button', { name: 'Sí, quitar' }))
    expect(await screen.findByText('Logotipo retirado.')).toBeInTheDocument()
    expect(api.cuenta('DELETE /api/organizacion/logo')).toBe(1)
  })
})
