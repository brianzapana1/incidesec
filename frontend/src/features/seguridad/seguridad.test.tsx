import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { validarPerfil } from '@/features/auth/permisos'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'
import type { Politica } from './types'

// Mocks de fetch con el contrato acordado de /api/seguridad/politica y /api/auth/password: NO son pruebas contra Spring Boot.
const POL: Politica = {
  rotacionHabilitada: false, rotacionIntervaloValor: 90, rotacionIntervaloUnidad: 'DIAS', rotacionActivadaAt: null, longitudMinima: 15,
  exigirMayusculas: false, exigirMinusculas: false, exigirNumeros: false, exigirSimbolos: false, bloquearReutilizacion: false, historialCantidad: 3,
  mfaObligatorio: false, totpPermitido: false, correoOtpPermitido: false, personalizada: false, metodosDisponibles: { totp: false, correo: false },
  usuariosActivos: 7, usuariosSinFechaDeCambio: 5, actualizadaAt: null,
}
const EDITOR = ['SEGURIDAD_LEER', 'SEGURIDAD_CONFIGURAR']

async function entrar(me: () => Response, extra: Rutas = {}, ruta = '/', esperar: RegExp | null = /Hola/) {
  const api = simularApi({
    'POST /api/auth/login': () => respuesta(200, LOGIN_OK),
    'GET /api/auth/me': me,
    'GET /api/auth/mfa/factores': () => respuesta(200, { mfaObligatorio: false, disponibles: { totp: false, correo: false }, permitidos: { totp: true, correo: true }, factores: [], codigosRecuperacionDisponibles: 0 }),
    ...extra,
  })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  if (esperar) await screen.findByRole('heading', { name: esperar })
  if (ruta !== '/') await vista.router.navigate(ruta)
  return { api, usuario, ...vista }
}
const conPermisos = (p: string[], extra: Rutas = {}, ruta = '/seguridad') =>
  entrar(() => respuesta(200, perfilDe(p)), { 'GET /api/seguridad/politica': () => respuesta(200, POL), ...extra }, ruta)

const putDe = (api: { llamadas: { clave: string; init: RequestInit }[] }) =>
  JSON.parse(String(api.llamadas.find((l) => l.clave === 'PUT /api/seguridad/politica')?.init.body))

describe('permisos y navegacion de seguridad', () => {
  it('sin SEGURIDAD_LEER no hay menu y la URL manual da 403 sin llamar a la API', async () => {
    const { api } = await conPermisos(['INCIDENTES_LEER'])
    expect(await screen.findByRole('heading', { name: 'No tiene acceso a esta sección' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Gestión de seguridad' })).not.toBeInTheDocument()
    expect(api.cuenta('GET /api/seguridad/politica')).toBe(0)
  })

  it('con SEGURIDAD_LEER aparece el enlace en Administracion', async () => {
    await conPermisos(['SEGURIDAD_LEER'], {}, '/')
    expect(screen.getAllByRole('link', { name: 'Gestión de seguridad' }).length).toBeGreaterThan(0)
  })

  it('validarPerfil trata la ausencia de los campos nuevos como "sin cambio exigido" y no concede nada', () => {
    const p = validarPerfil({ usuarioId: 'u', organizacionId: 'o', permisos: [], roles: [] })
    expect(p.cambioPasswordRequerido).toBe(false)
    expect(p.passwordVenceEn).toBeNull()
    expect(validarPerfil({ usuarioId: 'u', organizacionId: 'o', permisos: [], roles: [], cambioPasswordRequerido: true, passwordVenceEn: '2026-12-01T00:00:00Z' }).cambioPasswordRequerido).toBe(true)
  })
})

describe('politica de contrasenas', () => {
  it('sin CONFIGURAR es solo lectura: campos deshabilitados, sin boton Guardar, con impacto visible', async () => {
    await conPermisos(['SEGURIDAD_LEER'])
    expect(await screen.findByText(/Solo lectura/)).toBeInTheDocument()
    expect(screen.getByLabelText('Longitud mínima')).toBeDisabled()
    expect(screen.getByRole('switch', { name: 'Exigir renovación periódica de contraseñas' })).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Guardar cambios' })).not.toBeInTheDocument()
    const impacto = screen.getByRole('region', { name: 'Impacto' })
    expect(within(impacto).getByText('Usuarios activos').nextElementSibling).toHaveTextContent('7')
    expect(within(impacto).getByText('Usuarios sin fecha de último cambio').nextElementSibling).toHaveTextContent('5')
    expect(within(impacto).getByText(/el plazo empieza al activar la renovación/)).toBeInTheDocument()
  })

  it('muestra la ayuda de NIST sin atribuirle la rotacion ni la composicion', async () => {
    await conPermisos(EDITOR)
    expect(await screen.findByText(/recomienda al menos 15 caracteres cuando la contraseña es el único factor; no recomienda rotación periódica obligatoria ni reglas de composición: son opciones de la organización/)).toBeInTheDocument()
  })

  it('edita, confirma con la contrasena actual y envia el cuerpo exacto (sin organizacionId)', async () => {
    const nueva: Politica = { ...POL, rotacionHabilitada: true, rotacionIntervaloValor: 6, rotacionIntervaloUnidad: 'MESES', longitudMinima: 20, bloquearReutilizacion: true,
      personalizada: true, rotacionActivadaAt: '2026-11-09T12:00:00Z' }
    const { usuario, api } = await conPermisos(EDITOR, { 'PUT /api/seguridad/politica': () => respuesta(200, nueva) })
    const guardar = await screen.findByRole('button', { name: 'Guardar cambios' })
    expect(guardar).toBeDisabled()
    await usuario.click(screen.getByRole('switch', { name: 'Exigir renovación periódica de contraseñas' }))
    await usuario.clear(screen.getByLabelText('Cada (cantidad)'))
    await usuario.type(screen.getByLabelText('Cada (cantidad)'), '6')
    await usuario.selectOptions(screen.getByLabelText('Unidad'), 'MESES')
    await usuario.clear(screen.getByLabelText('Longitud mínima'))
    await usuario.type(screen.getByLabelText('Longitud mínima'), '20')
    await usuario.click(screen.getByRole('switch', { name: 'Impedir reutilizar las últimas 3 contraseñas' }))
    await usuario.click(guardar)

    const dialogo = screen.getByRole('dialog')
    expect(within(dialogo).getByText(/Longitud mínima:/).closest('li')).toHaveTextContent('15 → 20')
    expect(within(dialogo).getByText(/Plazo de renovación:/).closest('li')).toHaveTextContent('90 Días → 6 Meses')
    expect(within(dialogo).getByText('Impacto')).toBeInTheDocument()
    expect(api.cuenta('PUT /api/seguridad/politica')).toBe(0) // nada se envia antes de confirmar
    await usuario.click(within(dialogo).getByRole('button', { name: 'Confirmar y guardar' }))
    expect(within(dialogo).getByText('Este campo es obligatorio.')).toBeInTheDocument()
    expect(api.cuenta('PUT /api/seguridad/politica')).toBe(0)
    await usuario.type(within(dialogo).getByLabelText('Su contraseña actual'), 'Secreta-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Confirmar y guardar' }))

    expect(await screen.findByText('Política guardada.')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(putDe(api)).toEqual({
      rotacionHabilitada: true, rotacionIntervaloValor: 6, rotacionIntervaloUnidad: 'MESES', longitudMinima: 20, exigirMayusculas: false, exigirMinusculas: false,
      exigirNumeros: false, exigirSimbolos: false, bloquearReutilizacion: true, historialCantidad: 3, mfaObligatorio: false, totpPermitido: false,
      correoOtpPermitido: false, passwordActual: 'Secreta-123',
    })
    expect(JSON.stringify(putDe(api))).not.toContain('organizacionId')
    expect(screen.getByRole('button', { name: 'Guardar cambios' })).toBeDisabled() // sin cambios pendientes tras guardar
  })

  it('valida en el cliente: longitud menor a 15 impide guardar', async () => {
    const { usuario } = await conPermisos(EDITOR)
    const campo = await screen.findByLabelText('Longitud mínima')
    await usuario.clear(campo)
    await usuario.type(campo, '14')
    expect(screen.getByText('Ingrese un número entero entre 15 y 128.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Guardar cambios' })).toBeDisabled()
  })

  it.each([
    [403, 'REAUTENTICACION_REQUERIDA', 'La contraseña actual es incorrecta. No se guardó ningún cambio.'],
    [409, 'MFA_NO_DISPONIBLE', /No se puede exigir MFA/],
    [409, 'METODO_MFA_NO_DISPONIBLE', /aún no está disponible en este servidor/],
    [400, 'POLITICA_INVALIDA', /La política no es válida/],
    [409, 'CONFIRMACION_REQUERIDA', /confirmación reforzada/],
    [400, 'ROTACION_FUERA_DE_LIMITES', /fuera de los límites/],
  ])('traduce el error %i %s sin cerrar el dialogo', async (estado, codigo, texto) => {
    const { usuario } = await conPermisos(EDITOR, { 'PUT /api/seguridad/politica': () => respuesta(estado, { codigo, mensaje: 'x' }) })
    await usuario.click(await screen.findByRole('switch', { name: 'Impedir reutilizar las últimas 3 contraseñas' }))
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    const dialogo = screen.getByRole('dialog')
    await usuario.type(within(dialogo).getByLabelText('Su contraseña actual'), 'mala-clave-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Confirmar y guardar' }))
    expect(await within(dialogo).findByRole('alert')).toHaveTextContent(texto)
    expect(screen.getByRole('dialog')).toBeInTheDocument()
  })

  it('rotacion en DIAS < 30: advierte, bloquea guardar hasta marcar la confirmacion y envia confirmarRotacionCorta', async () => {
    const { usuario, api } = await conPermisos(EDITOR, { 'PUT /api/seguridad/politica': () => respuesta(200, { ...POL, personalizada: true }) })
    await usuario.click(await screen.findByRole('switch', { name: 'Exigir renovación periódica de contraseñas' }))
    const cant = screen.getByLabelText('Cada (cantidad)')
    await usuario.clear(cant)
    await usuario.type(cant, '10')
    expect(screen.getByText(/menos de 30 días obliga a todos los usuarios/)).toBeInTheDocument()
    const guardar = screen.getByRole('button', { name: 'Guardar cambios' })
    expect(guardar).toBeDisabled()
    await usuario.click(screen.getByRole('checkbox', { name: /confirmo una renovación de menos de 30 días/ }))
    expect(guardar).toBeEnabled()
    await usuario.click(guardar)
    await usuario.type(within(screen.getByRole('dialog')).getByLabelText('Su contraseña actual'), 'Secreta-123')
    await usuario.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Confirmar y guardar' }))
    await waitFor(() => expect(api.cuenta('PUT /api/seguridad/politica')).toBe(1))
    expect(putDe(api)).toMatchObject({ rotacionHabilitada: true, rotacionIntervaloValor: 10, rotacionIntervaloUnidad: 'DIAS', confirmarRotacionCorta: true })
  })

  it('rotacion de 30 dias o mas: sin advertencia; el limite depende de la unidad', async () => {
    const { usuario } = await conPermisos(EDITOR)
    await usuario.click(await screen.findByRole('switch', { name: 'Exigir renovación periódica de contraseñas' }))
    const cant = screen.getByLabelText('Cada (cantidad)')
    await usuario.clear(cant)
    await usuario.type(cant, '5')
    expect(screen.getByText('Ingrese un número entero de días entre 7 y 1095.')).toBeInTheDocument()
    expect(screen.queryByText(/menos de 30 días obliga/)).not.toBeInTheDocument()
    await usuario.clear(cant)
    await usuario.type(cant, '30')
    expect(screen.queryByText(/menos de 30 días obliga/)).not.toBeInTheDocument()
    await usuario.selectOptions(screen.getByLabelText('Unidad'), 'ANIOS')
    await usuario.clear(cant)
    await usuario.type(cant, '4')
    expect(screen.getByText('Ingrese un número entero de años entre 1 y 3.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Guardar cambios' })).toBeDisabled()
  })

  it('cancelar el dialogo no envia nada', async () => {
    const { usuario, api } = await conPermisos(EDITOR)
    await usuario.click(await screen.findByRole('switch', { name: 'Impedir reutilizar las últimas 3 contraseñas' }))
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    await usuario.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancelar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(api.cuenta('PUT /api/seguridad/politica')).toBe(0)
  })
})

describe('autenticacion multifactor (no disponible)', () => {
  it('deshabilita MFA obligatorio y los metodos mientras metodosDisponibles sea false, con nota clara', async () => {
    const { usuario } = await conPermisos(EDITOR)
    await usuario.click(await screen.findByRole('tab', { name: 'Autenticación multifactor' }))
    expect(screen.getByRole('switch', { name: 'MFA obligatorio' })).toBeDisabled()
    expect(screen.getByRole('switch', { name: 'MFA obligatorio' })).not.toBeChecked()
    expect(screen.getByRole('switch', { name: 'Aplicación autenticadora (TOTP)' })).toBeDisabled()
    expect(screen.getByRole('switch', { name: 'Código por correo' })).toBeDisabled()
    expect(screen.getAllByText('Aún no disponible en este servidor')).toHaveLength(2)
    expect(screen.getByText(/aún no está disponible en este servidor: no hay métodos operativos/)).toBeInTheDocument()
  })

  it('no envia metodos MFA activados aunque la politica del servidor los traiga activados', async () => {
    const { usuario, api } = await conPermisos(EDITOR, {
      'GET /api/seguridad/politica': () => respuesta(200, { ...POL, mfaObligatorio: true, totpPermitido: true }),
      'PUT /api/seguridad/politica': () => respuesta(200, POL),
    })
    await usuario.click(await screen.findByRole('switch', { name: 'Impedir reutilizar las últimas 3 contraseñas' }))
    await usuario.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    await usuario.type(within(screen.getByRole('dialog')).getByLabelText('Su contraseña actual'), 'Secreta-123')
    await usuario.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Confirmar y guardar' }))
    await screen.findByText('Política guardada.')
    expect(putDe(api)).toMatchObject({ mfaObligatorio: false, totpPermitido: false, correoOtpPermitido: false })
  })

  it('las pestanas son accesibles y se navegan con flechas; no hay pestana de sesiones', async () => {
    const { usuario } = await conPermisos(EDITOR)
    const tab = await screen.findByRole('tab', { name: 'Políticas de contraseñas' })
    expect(screen.getAllByRole('tab')).toHaveLength(2)
    expect(tab).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tabpanel')).toHaveAttribute('aria-labelledby', tab.id)
    tab.focus()
    await usuario.keyboard('{ArrowRight}')
    expect(screen.getByRole('tab', { name: 'Autenticación multifactor' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tab', { name: 'Autenticación multifactor' })).toHaveFocus()
    await usuario.keyboard('{Home}')
    expect(tab).toHaveAttribute('aria-selected', 'true')
  })
})

describe('idioma', () => {
  it('cambia a ingles sin recargar ni volver a pedir la politica', async () => {
    const { usuario, api } = await conPermisos(EDITOR)
    await screen.findByRole('heading', { name: 'Gestión de seguridad' })
    await usuario.click(within(screen.getAllByRole('banner')[0]).getByRole('button', { name: /^Idioma:/ }))
    await usuario.click(screen.getByRole('menuitemradio', { name: 'English' }))
    expect(await screen.findByRole('heading', { name: 'Security management' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Password policies' })).toBeInTheDocument()
    expect(screen.getByLabelText('Minimum length')).toBeInTheDocument()
    expect(api.cuenta('GET /api/seguridad/politica')).toBe(1)
    expect(api.cuenta('POST /api/auth/login')).toBe(1)
  })
})

describe('cuenta: cambiar contrasena', () => {
  const rutaCuenta = (extra: Rutas = {}) => entrar(() => respuesta(200, perfilDe([])), extra, '/cuenta/seguridad')
  const rellenar = async (u: ReturnType<typeof userEvent.setup>, actual: string, nueva: string, conf: string) => {
    if (actual) await u.type(await screen.findByLabelText('Contraseña actual'), actual)
    if (nueva) await u.type(screen.getByLabelText('Contraseña nueva'), nueva)
    if (conf) await u.type(screen.getByLabelText('Confirmar contraseña nueva'), conf)
  }

  it('el encabezado ofrece el enlace a la cuenta sin alterar el ancho fijo del boton de cerrar sesion', async () => {
    const { usuario, router } = await entrar(() => respuesta(200, perfilDe([])))
    const cabecera = screen.getAllByRole('banner')[0]
    const enlace = within(cabecera).getByRole('link', { name: 'Mi cuenta y seguridad' })
    expect(within(cabecera).getByRole('button', { name: 'Cerrar sesión' }).className).toContain('sm:w-[9.5rem]!')
    await usuario.click(enlace)
    expect(router.state.location.pathname).toBe('/cuenta/seguridad')
    expect(screen.getByRole('heading', { name: 'Mi cuenta y seguridad' })).toBeInTheDocument()
    expect(await screen.findByText(/no está disponible en este despliegue/)).toBeInTheDocument() // seccion MFA sin metodos operativos ni controles
  })

  it('valida en el cliente: confirmacion distinta y minimo de 15 caracteres, sin llamar a la API', async () => {
    const { usuario, api } = await rutaCuenta()
    await rellenar(usuario, 'Secreta-123', 'corta', 'otra')
    await usuario.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))
    expect(screen.getByText('La contraseña debe tener al menos 15 caracteres.')).toBeInTheDocument()
    expect(screen.getByText('Las contraseñas no coinciden.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/password')).toBe(0)
  })

  it('cambia la contrasena: cuerpo exacto, mensaje de exito y campos limpios', async () => {
    const { usuario, api } = await rutaCuenta({ 'POST /api/auth/password': () => respuesta(204) })
    await rellenar(usuario, 'Secreta-123', 'Nueva-clave-segura-9', 'Nueva-clave-segura-9')
    await usuario.click(screen.getByRole('button', { name: 'Mostrar u ocultar: Contraseña nueva' }))
    expect(screen.getByLabelText('Contraseña nueva')).toHaveAttribute('type', 'text')
    await usuario.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))
    expect(await screen.findByText(/Contraseña cambiada/)).toBeInTheDocument()
    const llamada = api.llamadas.find((l) => l.clave === 'POST /api/auth/password')!
    expect(JSON.parse(String(llamada.init.body))).toEqual({ passwordActual: 'Secreta-123', passwordNueva: 'Nueva-clave-segura-9' })
    expect(screen.getByLabelText('Contraseña actual')).toHaveValue('')
    expect(screen.getByLabelText('Contraseña nueva')).toHaveValue('')
    expect(screen.getByLabelText('Confirmar contraseña nueva')).toHaveValue('')
    expect(api.cuenta('POST /api/auth/login')).toBe(1) // la sesion actual sigue: no se vuelve a iniciar sesion
  })

  it('traduce PASSWORD_DEBIL con la lista de motivos traducidos', async () => {
    const { usuario } = await rutaCuenta({
      'POST /api/auth/password': () => respuesta(400, { codigo: 'PASSWORD_DEBIL', mensaje: 'x', motivos: ['LONGITUD', 'SIMBOLO', 'PREDECIBLE', 'INVENTADO'] }),
    })
    await rellenar(usuario, 'Secreta-123', 'Nueva-clave-segura-9', 'Nueva-clave-segura-9')
    await usuario.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))
    expect(await screen.findByText('La contraseña nueva no cumple la política de su organización.')).toBeInTheDocument()
    expect(screen.getByText('No alcanza la longitud mínima.')).toBeInTheDocument()
    expect(screen.getByText('Falta un símbolo.')).toBeInTheDocument()
    expect(screen.getByText(/demasiado predecible/)).toBeInTheDocument()
    expect(screen.queryByText('INVENTADO')).not.toBeInTheDocument()
  })

  it.each([
    [400, 'PASSWORD_ACTUAL_INCORRECTA', 'La contraseña actual es incorrecta.'],
    [409, 'PASSWORD_REUTILIZADA', 'No puede reutilizar una de sus contraseñas anteriores. Elija una distinta.'],
  ])('traduce %i %s y conserva lo escrito', async (estado, codigo, texto) => {
    const { usuario } = await rutaCuenta({ 'POST /api/auth/password': () => respuesta(estado, { codigo, mensaje: 'x' }) })
    await rellenar(usuario, 'Secreta-123', 'Nueva-clave-segura-9', 'Nueva-clave-segura-9')
    await usuario.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(texto)
    expect(screen.getByLabelText('Contraseña nueva')).toHaveValue('Nueva-clave-segura-9')
  })
})

describe('cambio obligatorio de contrasena', () => {
  it('bloquea toda la aplicacion y se libera tras el cambio exitoso sin recargar ni reiniciar sesion', async () => {
    let cambiada = false
    const { usuario, api, router } = await entrar(
      () => respuesta(200, perfilDe(cambiada ? ['INCIDENTES_LEER'] : [], { cambioPasswordRequerido: !cambiada })),
      {
        'POST /api/auth/password': () => { cambiada = true; return respuesta(204) },
        'GET /api/incidentes': () => respuesta(200, { contenido: [], pagina: 0, tamano: 20, total: 0 }),
      },
      '/', /Debe cambiar su contraseña/,
    )
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument()
    expect(screen.queryByRole('link')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Cerrar sesión' })).toBeInTheDocument()
    await router.navigate('/incidentes') // cualquier ruta sigue mostrando solo el cambio
    expect(await screen.findByRole('heading', { name: 'Debe cambiar su contraseña' })).toBeInTheDocument()
    expect(api.cuenta('GET /api/incidentes')).toBe(0)

    await usuario.type(screen.getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.type(screen.getByLabelText('Contraseña nueva'), 'Nueva-clave-segura-9')
    await usuario.type(screen.getByLabelText('Confirmar contraseña nueva'), 'Nueva-clave-segura-9')
    await usuario.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))

    await waitFor(() => expect(screen.queryByRole('heading', { name: 'Debe cambiar su contraseña' })).not.toBeInTheDocument())
    expect(await screen.findByRole('navigation', { name: 'Navegación principal' })).toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/login')).toBe(1)
    expect(router.state.location.pathname).toBe('/incidentes')
  })

  it('conserva el idioma elegido y permite cerrar sesion', async () => {
    const { usuario } = await entrar(() => respuesta(200, perfilDe([], { cambioPasswordRequerido: true })), { 'POST /api/auth/logout': () => respuesta(204) }, '/', /Debe cambiar su contraseña/)
    await usuario.click(screen.getByRole('button', { name: /^Idioma:/ }))
    await usuario.click(screen.getByRole('menuitemradio', { name: 'English' }))
    expect(await screen.findByRole('heading', { name: 'You must change your password' })).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Sign out' }))
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })
})
