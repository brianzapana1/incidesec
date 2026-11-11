import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mocks de fetch con el contrato real de MfaController/AdminController: NO son pruebas contra Spring Boot ni en un navegador real.
const FACTORES_VACIOS = { mfaObligatorio: false, disponibles: { totp: true, correo: true }, permitidos: { totp: true, correo: true }, factores: [], codigosRecuperacionDisponibles: 0 }
const CODIGOS = ['AAAAA-11111', 'BBBBB-22222', 'CCCCC-33333', 'DDDDD-44444', 'EEEEE-55555', 'FFFFF-66666', 'GGGGG-77777', 'HHHHH-88888', 'IIIII-99999', 'JJJJJ-00000']
const asistente = () => within(screen.getByRole('group', { name: /Aplicación autenticadora [(]TOTP[)]|Código por correo/ }))
const bodyDe = (api: { llamadas: { clave: string; init: RequestInit }[] }, clave: string) => JSON.parse(String(api.llamadas.find((l) => l.clave === clave)!.init.body))

async function cuenta(factores: unknown, extra: Rutas = {}, perfil = perfilDe([])) {
  const api = simularApi({ 'GET /api/auth/me': () => respuesta(200, perfil), 'GET /api/auth/mfa/factores': () => respuesta(200, factores), ...extra }, { conSesion: true })
  const usuario = userEvent.setup({ applyAccept: false })
  const vista = await montar('/cuenta/seguridad')
  return { api, usuario, ...vista }
}

const rutasTotp: Rutas = {
  'POST /api/auth/mfa/totp/inscribir': () => respuesta(200, { factorId: 'f-1', secreto: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/IncideSec:ana?secret=JBSWY3DPEHPK3PXP' }),
  'POST /api/auth/mfa/totp/confirmar': () => respuesta(200, { codigosRecuperacion: CODIGOS }),
}

describe('asistente de inscripcion TOTP (Mi cuenta)', () => {
  it('recorre contrasena, clave, codigo y codigos de recuperacion; los muestra una vez y no los persiste', async () => {
    const { api, usuario } = await cuenta(FACTORES_VACIOS, rutasTotp)
    const seccion = (await screen.findByRole('heading', { name: 'Autenticación multifactor' })).closest('section')!
    // find (espera): el encabezado aparece antes de que terminen de cargar los factores (carrera observada con CPU cargada)
    await usuario.click((await within(seccion).findAllByRole('button', { name: 'Activar' }))[0])
    expect(screen.getByText('Paso 1 de 4')).toBeInTheDocument()

    // Paso 1: contrasena obligatoria
    await usuario.click(screen.getByRole('button', { name: 'Continuar' }))
    expect(screen.getByText('Este campo es obligatorio.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/mfa/totp/inscribir')).toBe(0)
    await usuario.type(asistente().getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.click(screen.getByRole('button', { name: 'Continuar' }))

    // Paso 2: clave manual y URI, aviso de una sola vez
    expect(await screen.findByText('JBSWY3DPEHPK3PXP')).toBeInTheDocument()
    expect(screen.getByText(/^otpauth:\/\/totp/)).toBeInTheDocument()
    expect(screen.getByText(/se muestra una sola vez/)).toBeInTheDocument()
    expect(bodyDe(api, 'POST /api/auth/mfa/totp/inscribir')).toEqual({ passwordActual: 'Secreta-123' })

    // Paso 3: codigo de 6 digitos validado antes de enviar
    await usuario.type(screen.getByLabelText('Código de 6 dígitos'), '12ab')
    await usuario.click(screen.getByRole('button', { name: 'Confirmar' }))
    expect(screen.getByText('El código tiene 6 dígitos.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/auth/mfa/totp/confirmar')).toBe(0)
    await usuario.clear(screen.getByLabelText('Código de 6 dígitos'))
    await usuario.type(screen.getByLabelText('Código de 6 dígitos'), '123456')
    await usuario.click(screen.getByRole('button', { name: 'Confirmar' }))
    expect(bodyDe(api, 'POST /api/auth/mfa/totp/confirmar')).toEqual({ factorId: 'f-1', codigo: '123456' })

    // Paso 4: codigos una vez; la clave ya no se muestra; no se puede cerrar sin confirmar
    expect(await screen.findByText('AAAAA-11111')).toBeInTheDocument()
    expect(screen.getAllByRole('listitem').filter((li) => /^[A-J]{5}-\d{5}$/.test(li.textContent ?? ''))).toHaveLength(10)
    expect(screen.queryByText('JBSWY3DPEHPK3PXP')).not.toBeInTheDocument()
    const listo = screen.getByRole('button', { name: 'Listo' })
    expect(listo).toBeDisabled()
    const todo = JSON.stringify({ ...localStorage }) + JSON.stringify({ ...sessionStorage })
    expect(todo).not.toMatch(/AAAAA|JBSWY3|otpauth|Secreta-123/)
    await usuario.click(screen.getByLabelText('Ya guardé mis códigos de recuperación.'))
    expect(listo).toBeEnabled()
    await usuario.click(listo)
    expect(screen.queryByText('AAAAA-11111')).not.toBeInTheDocument() // descartados al cerrar
    expect(localStorage.length + sessionStorage.length).toBe(0)
    expect(api.cuenta('GET /api/auth/mfa/factores')).toBeGreaterThanOrEqual(2) // se relee el estado real
  })

  it('muestra un QR local (SVG) con emisor y cuenta, sin peticiones externas ni storage, y lo descarta al cancelar', async () => {
    const { api, usuario } = await cuenta(FACTORES_VACIOS, rutasTotp)
    await usuario.click((await screen.findAllByRole('button', { name: 'Activar' }))[0])
    await usuario.type(asistente().getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.click(screen.getByRole('button', { name: 'Continuar' }))
    const qr = await screen.findByRole('img', { name: /Código QR/ })
    expect(qr.querySelector('svg')).not.toBeNull()
    const leyenda = within(qr.closest('figure')!)
    expect(leyenda.getByText('IncideSec')).toBeInTheDocument()
    expect(leyenda.getByText('ana')).toBeInTheDocument()
    expect(screen.getByText(/Compatible con Google Authenticator/)).toBeInTheDocument()
    expect(document.querySelector('img[src], iframe')).toBeNull() // el QR no es una imagen remota
    expect(api.llamadas.every((l) => l.clave.split(' ')[1].startsWith('/api/'))).toBe(true)
    expect(localStorage.length + sessionStorage.length).toBe(0)
    await usuario.click(screen.getByRole('button', { name: 'Cancelar' }))
    expect(screen.queryByRole('img', { name: /Código QR/ })).not.toBeInTheDocument()
    expect(screen.queryByText('JBSWY3DPEHPK3PXP')).not.toBeInTheDocument()
  })

  it('un codigo incorrecto (400 MFA_CODIGO_INCORRECTO) muestra el error, conserva el paso y no cierra la sesion', async () => {
    const { usuario } = await cuenta(FACTORES_VACIOS, { ...rutasTotp, 'POST /api/auth/mfa/totp/confirmar': () => respuesta(400, { codigo: 'MFA_CODIGO_INCORRECTO', mensaje: 'x' }) })
    await usuario.click((await screen.findAllByRole('button', { name: 'Activar' }))[0])
    await usuario.type(asistente().getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.click(screen.getByRole('button', { name: 'Continuar' }))
    await usuario.type(await screen.findByLabelText('Código de 6 dígitos'), '000000')
    await usuario.click(screen.getByRole('button', { name: 'Confirmar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('El código es incorrecto o venció')
    expect(screen.getByText('JBSWY3DPEHPK3PXP')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Mi cuenta y seguridad' })).toBeInTheDocument()
  })

  it('contrasena incorrecta (403 REAUTENTICACION_REQUERIDA) no avanza de paso', async () => {
    const { usuario } = await cuenta(FACTORES_VACIOS, { 'POST /api/auth/mfa/totp/inscribir': () => respuesta(403, { codigo: 'REAUTENTICACION_REQUERIDA', mensaje: 'x' }) })
    await usuario.click((await screen.findAllByRole('button', { name: 'Activar' }))[0])
    await usuario.type(asistente().getByLabelText('Contraseña actual'), 'mala')
    await usuario.click(screen.getByRole('button', { name: 'Continuar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('La contraseña actual es incorrecta')
    expect(screen.getByText('Paso 1 de 4')).toBeInTheDocument()
  })
})

describe('inscripcion por correo y disponibilidad', () => {
  it('con correo disponible y permitido completa contrasena y codigo', async () => {
    const { api, usuario } = await cuenta({ ...FACTORES_VACIOS, disponibles: { totp: false, correo: true } }, {
      'POST /api/auth/mfa/correo/inscribir': () => respuesta(200, { factorId: 'f-2', desafioId: 'd-9' }),
      'POST /api/auth/mfa/correo/confirmar': () => respuesta(204),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Activar' }))
    await usuario.type(asistente().getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.click(screen.getByRole('button', { name: 'Continuar' }))
    await usuario.type(await screen.findByLabelText('Código de 6 dígitos'), '654321')
    await usuario.click(screen.getByRole('button', { name: 'Confirmar' }))
    expect(await screen.findByText('Código por correo activado.')).toBeInTheDocument()
    expect(bodyDe(api, 'POST /api/auth/mfa/correo/confirmar')).toEqual({ desafioId: 'd-9', codigo: '654321' })
  })

  it.each([
    ['no disponible en el despliegue', { disponibles: { totp: true, correo: false }, permitidos: { totp: true, correo: true } }],
    ['no permitido por la politica', { disponibles: { totp: true, correo: true }, permitidos: { totp: true, correo: false } }],
  ])('el correo %s se explica en texto y no ofrece controles', async (_n, parcial) => {
    await cuenta({ ...FACTORES_VACIOS, ...parcial })
    await screen.findByText('Aplicación autenticadora (TOTP)')
    const fila = screen.getByText('Código por correo').closest('li')!
    expect(within(fila).getByText(/No disponible en este despliegue o no permitido/)).toBeInTheDocument()
    expect(within(fila).queryByRole('button')).not.toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: 'Activar' })).toHaveLength(1) // solo TOTP
  })

  it('sin ningun metodo operativo no hay controles de inscripcion', async () => {
    await cuenta({ ...FACTORES_VACIOS, disponibles: { totp: false, correo: false } })
    expect(await screen.findByText(/no está disponible en este despliegue/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Activar' })).not.toBeInTheDocument()
  })

  it('muestra el estado real, regenera codigos y revoca pidiendo contrasena y codigo', async () => {
    const factores = { ...FACTORES_VACIOS, factores: [{ id: 'f-1', tipo: 'TOTP', estado: 'ACTIVO', creadoAt: '2026-11-01T10:00:00Z', confirmadoAt: '2026-11-01T10:05:00Z', ultimoUsoAt: null }], codigosRecuperacionDisponibles: 7 }
    const { api, usuario } = await cuenta(factores, {
      'POST /api/auth/mfa/codigos-recuperacion/regenerar': () => respuesta(200, { codigosRecuperacion: CODIGOS }),
      'POST /api/auth/mfa/factores/f-1/revocar': () => respuesta(204),
    })
    expect(await screen.findByText('La verificación en dos pasos está activa en su cuenta.')).toBeInTheDocument()
    expect(screen.getByText('Códigos de recuperación disponibles: 7.')).toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: 'Activar' })).toHaveLength(1) // TOTP ya activo: solo se ofrece correo

    await usuario.click(screen.getByRole('button', { name: 'Regenerar códigos' }))
    let dialogo = screen.getByRole('dialog')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Regenerar' }))
    expect(within(dialogo).getAllByText(/obligatorio|6 dígitos/).length).toBeGreaterThan(0) // contrasena y codigo requeridos
    await usuario.type(within(dialogo).getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.type(within(dialogo).getByLabelText('Código de verificación o de recuperación'), '123456')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Regenerar' }))
    expect(bodyDe(api, 'POST /api/auth/mfa/codigos-recuperacion/regenerar')).toEqual({ passwordActual: 'Secreta-123', codigo: '123456' })
    expect(await within(dialogo).findByText('AAAAA-11111')).toBeInTheDocument()
    await usuario.click(within(dialogo).getByLabelText('Ya guardé mis códigos de recuperación.'))
    await usuario.click(within(dialogo).getByRole('button', { name: 'Listo' }))
    expect(screen.queryByText('AAAAA-11111')).not.toBeInTheDocument()

    await usuario.click(screen.getByRole('button', { name: 'Revocar: Aplicación autenticadora' }))
    dialogo = screen.getByRole('dialog')
    await usuario.type(within(dialogo).getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Revocar' }))
    expect(await within(dialogo).findByText('Factor revocado.')).toBeInTheDocument()
    expect(bodyDe(api, 'POST /api/auth/mfa/factores/f-1/revocar')).toEqual({ passwordActual: 'Secreta-123' })
  })

  it('409 ULTIMO_FACTOR_OBLIGATORIO al revocar se traduce y no cierra la sesion', async () => {
    const factores = { ...FACTORES_VACIOS, factores: [{ id: 'f-1', tipo: 'TOTP', estado: 'ACTIVO', creadoAt: null, confirmadoAt: null, ultimoUsoAt: null }] }
    const { usuario } = await cuenta(factores, { 'POST /api/auth/mfa/factores/f-1/revocar': () => respuesta(409, { codigo: 'ULTIMO_FACTOR_OBLIGATORIO', mensaje: 'x' }) })
    await usuario.click(await screen.findByRole('button', { name: 'Revocar: Aplicación autenticadora' }))
    const dialogo = screen.getByRole('dialog')
    await usuario.type(within(dialogo).getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Revocar' }))
    expect(await within(dialogo).findByRole('alert')).toHaveTextContent('No puede revocar su último factor')
    expect(screen.getByRole('heading', { name: 'Mi cuenta y seguridad' })).toBeInTheDocument()
  })

  it('un error al cargar el estado ofrece reintentar', async () => {
    const { usuario } = await cuenta(null, { 'GET /api/auth/mfa/factores': () => respuesta(400, { codigo: 'VALIDACION_FALLIDA', mensaje: 'x' }) })
    expect(await screen.findByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Reintentar' }))
  })
})

describe('inscripcion obligatoria (sesion restringida)', () => {
  const restringido = perfilDe([], { mfaInscripcionRequerida: true })

  it('lleva a la pagina de inscripcion, bloquea el resto de rutas y entra a la app al terminar', async () => {
    let perfil = restringido
    const api = simularApi({
      'GET /api/auth/me': () => respuesta(200, perfil),
      'GET /api/auth/mfa/factores': () => respuesta(200, { ...FACTORES_VACIOS, mfaObligatorio: true, disponibles: { totp: true, correo: false } }),
      ...rutasTotp,
    }, { conSesion: true })
    const usuario = userEvent.setup({ applyAccept: false })
    const { router } = await montar('/incidentes')
    expect(await screen.findByRole('heading', { name: 'Debe activar la verificación en dos pasos' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Navegación principal' })).not.toBeInTheDocument()
    expect(api.llamadas.some((l) => l.url.pathname.startsWith('/api/incidentes'))).toBe(false)
    await router.navigate('/usuarios')
    expect(screen.getByRole('heading', { name: 'Debe activar la verificación en dos pasos' })).toBeInTheDocument()

    await usuario.click(await screen.findByRole('button', { name: 'Activar' }))
    await usuario.type(asistente().getByLabelText('Contraseña actual'), 'Secreta-123')
    await usuario.click(screen.getByRole('button', { name: 'Continuar' }))
    await usuario.type(await screen.findByLabelText('Código de 6 dígitos'), '123456')
    await usuario.click(screen.getByRole('button', { name: 'Confirmar' }))
    expect(await screen.findByText('AAAAA-11111')).toBeInTheDocument()
    // Con los codigos a la vista el perfil NO se relee todavia: la pantalla no desaparece antes de guardarlos.
    expect(screen.getByRole('heading', { name: 'Debe activar la verificación en dos pasos' })).toBeInTheDocument()
    perfil = perfilDe([], { mfaInscripcionRequerida: false })
    await router.navigate('/')
    await usuario.click(screen.getByLabelText('Ya guardé mis códigos de recuperación.'))
    await usuario.click(screen.getByRole('button', { name: 'Listo' }))
    expect(await screen.findByRole('heading', { name: /Hola/ })).toBeInTheDocument()
  })

  it('cambio de contrasena tiene prioridad sobre la inscripcion cuando ambos se exigen', async () => {
    simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe([], { cambioPasswordRequerido: true, mfaInscripcionRequerida: true })) }, { conSesion: true })
    await montar('/')
    expect(await screen.findByRole('heading', { name: 'Debe cambiar su contraseña' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Debe activar la verificación en dos pasos' })).not.toBeInTheDocument()
  })

  it('sin metodos disponibles lo explica y deja cerrar sesion', async () => {
    simularApi({
      'GET /api/auth/me': () => respuesta(200, restringido),
      'GET /api/auth/mfa/factores': () => respuesta(200, { ...FACTORES_VACIOS, disponibles: { totp: false, correo: false } }),
      'POST /api/auth/logout': () => respuesta(204),
    }, { conSesion: true })
    const usuario = userEvent.setup()
    await montar('/')
    expect(await screen.findByText(/No hay ningún método de segundo factor disponible/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Activar' })).not.toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
  })
})

describe('restablecer verificacion en dos pasos (admin)', () => {
  const usuarios = [
    { id: 'u-1', correo: 'ana@lab.example', nombre: 'Ana Pérez', activo: true, roles: ['ADMIN'] },
    { id: 'u-2', correo: 'luis@lab.example', nombre: 'Luis Rojas', activo: true, roles: ['ANALISTA'] },
    { id: 'u-3', correo: 'admin2@lab.example', nombre: 'Otro Admin', activo: true, roles: ['ADMIN'] },
  ]
  const BOTON = 'Restablecer verificación en dos pasos: luis@lab.example'
  const abrir = async (permisos: string[], extra: Rutas = {}) => {
    const api = simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), 'GET /api/admin/usuarios': () => respuesta(200, usuarios), ...extra }, { conSesion: true })
    const usuario = userEvent.setup({ applyAccept: false })
    await montar('/usuarios')
    await screen.findByText('Luis Rojas')
    return { api, usuario }
  }

  it.each([
    ['solo USUARIOS_EDITAR', ['USUARIOS_LEER', 'USUARIOS_EDITAR']],
    ['solo SEGURIDAD_CONFIGURAR', ['USUARIOS_LEER', 'SEGURIDAD_CONFIGURAR']],
  ])('%s: la accion no se ofrece', async (_n, permisos) => {
    await abrir(permisos)
    expect(screen.queryByRole('button', { name: /Restablecer verificación en dos pasos/ })).not.toBeInTheDocument()
  })

  it('con ambos permisos aparece solo para usuarios que no son la propia cuenta ni administradores', async () => {
    await abrir(['USUARIOS_LEER', 'USUARIOS_EDITAR', 'SEGURIDAD_CONFIGURAR'])
    expect(screen.getByRole('button', { name: BOTON })).toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: /Restablecer verificación en dos pasos/ })).toHaveLength(1)
  })

  it('pide la contrasena del operador, avisa de la auditoria y llama al endpoint', async () => {
    const { api, usuario } = await abrir(['USUARIOS_LEER', 'USUARIOS_EDITAR', 'SEGURIDAD_CONFIGURAR'], { 'POST /api/admin/usuarios/u-2/restablecer-mfa': () => respuesta(204) })
    await usuario.click(screen.getByRole('button', { name: BOTON }))
    const dialogo = screen.getByRole('dialog')
    expect(within(dialogo).getByText(/queda registrada en Auditoría/)).toBeInTheDocument()
    await usuario.click(within(dialogo).getByRole('button', { name: 'Restablecer' }))
    expect(within(dialogo).getByText('Este campo es obligatorio.')).toBeInTheDocument()
    expect(api.cuenta('POST /api/admin/usuarios/u-2/restablecer-mfa')).toBe(0)
    await usuario.type(within(dialogo).getByLabelText('Su contraseña'), 'Secreta-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Restablecer' }))
    expect(await within(dialogo).findByText(/se restableció la verificación en dos pasos de Luis Rojas/)).toBeInTheDocument()
    expect(bodyDe(api, 'POST /api/admin/usuarios/u-2/restablecer-mfa')).toEqual({ passwordActual: 'Secreta-123' })
  })

  it('traduce 409 AUTO_OPERACION y deja el dialogo abierto', async () => {
    const { usuario } = await abrir(['USUARIOS_LEER', 'USUARIOS_EDITAR', 'SEGURIDAD_CONFIGURAR'], { 'POST /api/admin/usuarios/u-2/restablecer-mfa': () => respuesta(409, { codigo: 'AUTO_OPERACION', mensaje: 'x' }) })
    await usuario.click(screen.getByRole('button', { name: BOTON }))
    const dialogo = screen.getByRole('dialog')
    await usuario.type(within(dialogo).getByLabelText('Su contraseña'), 'Secreta-123')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Restablecer' }))
    expect(await within(dialogo).findByRole('alert')).toHaveTextContent('No puede realizar esta acción sobre su propia cuenta')
  })
})

describe('MfaTab de la politica sigue la disponibilidad real', () => {
  it('con metodosDisponibles en false ningun metodo se presenta como operativo', async () => {
    const pol = {
      rotacionHabilitada: false, rotacionIntervaloValor: 90, rotacionIntervaloUnidad: 'DIAS', rotacionActivadaAt: null, longitudMinima: 15, exigirMayusculas: false, exigirMinusculas: false,
      exigirNumeros: false, exigirSimbolos: false, bloquearReutilizacion: false, historialCantidad: 3, mfaObligatorio: false, totpPermitido: true, correoOtpPermitido: true,
      personalizada: false, metodosDisponibles: { totp: false, correo: false }, usuariosActivos: 1, usuariosSinFechaDeCambio: 0, actualizadaAt: null,
    }
    simularApi({ 'GET /api/auth/me': () => respuesta(200, perfilDe(['SEGURIDAD_LEER', 'SEGURIDAD_CONFIGURAR'])), 'GET /api/seguridad/politica': () => respuesta(200, pol) }, { conSesion: true })
    const usuario = userEvent.setup()
    await montar('/seguridad')
    await usuario.click(await screen.findByRole('tab', { name: 'Autenticación multifactor' }))
    const totp = screen.getByRole('switch', { name: 'Aplicación autenticadora (TOTP)' })
    expect(totp).toBeDisabled()
    expect(totp).not.toBeChecked() // aunque la politica diga permitido, no esta disponible
    await waitFor(() => expect(screen.getAllByText('Aún no disponible en este servidor').length).toBeGreaterThan(0))
    vi.restoreAllMocks()
  })
})
