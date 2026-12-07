import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { montar, respuesta, simularApi } from '@/test/helpers'

// Mocks de fetch con el contrato de PlataformaController: NO prueban Spring Boot ni la base (eso es PlataformaBdTemporalIT).
const TOKEN = 'A'.repeat(21) + '_' + 'b'.repeat(20) + '-'
const DATOS = { organizacion: 'Ferretería Andina', dominio: 'andina.example.bo', correo: 'admin@andina.example.bo' }
const cuerpo = (api: ReturnType<typeof simularApi>, clave: string) => JSON.parse(String(api.llamadas.find((l) => l.clave === clave)!.init.body))
const cabecera = (api: ReturnType<typeof simularApi>, clave: string) => new Headers(api.llamadas.find((l) => l.clave === clave)!.init.headers).get('X-Incidesec-Plataforma')

afterEach(() => window.history.replaceState(null, '', '/'))

describe('activacion del administrador inicial (/activar)', () => {
  it('sin token en el enlace no llama al backend', async () => {
    const api = simularApi({})
    await montar('/activar')
    expect(await screen.findByText(/no contiene una invitación/)).toBeInTheDocument()
    expect(api.cuenta('POST /api/invitaciones/validar')).toBe(0)
  })

  it('lee el token del fragmento, lo quita de la barra, valida por POST y activa con la contrasena elegida', async () => {
    window.history.replaceState(null, '', `/activar#t=${TOKEN}`)
    const api = simularApi({
      'POST /api/invitaciones/validar': () => respuesta(200, DATOS),
      'POST /api/invitaciones/aceptar': () => respuesta(200, DATOS),
    })
    const usuario = userEvent.setup()
    await montar('/activar')
    expect(await screen.findByText(/administrador inicial de Ferretería Andina/)).toBeInTheDocument()
    expect(window.location.hash).toBe('')
    expect(cuerpo(api, 'POST /api/invitaciones/validar')).toEqual({ token: TOKEN })
    expect(cabecera(api, 'POST /api/invitaciones/validar')).toBe('1')
    expect(api.cuenta('POST /api/invitaciones/aceptar')).toBe(0) // abrir el enlace no activa nada

    await usuario.type(screen.getByLabelText('Contraseña nueva'), 'Contrasena-larga-2026')
    await usuario.type(screen.getByLabelText('Repita la contraseña'), 'Contrasena-larga-2027')
    expect(screen.getByText('Las contraseñas no coinciden.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Activar cuenta' })).toBeDisabled()
    await usuario.clear(screen.getByLabelText('Repita la contraseña'))
    await usuario.type(screen.getByLabelText('Repita la contraseña'), 'Contrasena-larga-2026')
    await usuario.click(screen.getByRole('button', { name: 'Activar cuenta' }))
    expect(await screen.findByText(/quedó activada/)).toBeInTheDocument()
    expect(cuerpo(api, 'POST /api/invitaciones/aceptar')).toEqual({ token: TOKEN, password: 'Contrasena-larga-2026' })
    expect(screen.getByRole('link', { name: 'Ir a iniciar sesión' })).toHaveAttribute('href', '/login')
  })

  it('token usado, vencido o inexistente: mensaje uniforme', async () => {
    window.history.replaceState(null, '', `/activar#t=${TOKEN}`)
    simularApi({ 'POST /api/invitaciones/validar': () => respuesta(404, { codigo: 'INVITACION_NO_VALIDA', mensaje: 'x' }) })
    await montar('/activar')
    expect(await screen.findByText(/no es válido, ya se usó o venció/)).toBeInTheDocument()
    expect(screen.queryByLabelText('Contraseña nueva')).toBeNull()
  })
})

describe('plataforma SUPERADMIN (/plataforma)', () => {
  it('sin V6 aprobada (rutas inexistentes) dice que no esta habilitada', async () => {
    simularApi({})
    await montar('/plataforma')
    expect(await screen.findByText(/no está habilitada en este servidor/)).toBeInTheDocument()
    expect(screen.queryByLabelText('Correo')).toBeNull()
  })

  it('login con TOTP y cabecera propia; alta de organizacion informa si el correo fallo; sin contenido empresarial', async () => {
    let sesion = false
    const api = simularApi({
      'GET /api/plataforma/auth/yo': () => (sesion ? respuesta(200, { correo: 'op@incidesec.example', nombre: 'Operador' }) : respuesta(401, { codigo: 'NO_AUTENTICADO', mensaje: 'x' })),
      'POST /api/plataforma/auth/login': () => { sesion = true; return respuesta(200, { estado: 'ACTIVO' }) },
      'GET /api/plataforma/organizaciones': () => respuesta(200, [
        { id: 'o-1', nombre: 'Ferretería Andina', dominio: 'andina.example.bo', activa: false, creadaAt: '2026-11-12T10:00:00Z', usuarios: 1,
          invitacionEstado: 'PENDIENTE', invitacionExpira: '2099-01-01T00:00:00Z', envioEstado: 'FALLIDO' },
      ]),
      'POST /api/plataforma/organizaciones': () => respuesta(201, { organizacionId: 'o-2', invitacionEnviada: false }),
    })
    const usuario = userEvent.setup()
    await montar('/plataforma')
    await usuario.type(await screen.findByLabelText('Correo'), 'op@incidesec.example')
    await usuario.type(screen.getByLabelText('Contraseña'), 'Clave-de-plataforma-1')
    await usuario.type(screen.getByLabelText('Código del autenticador (6 dígitos)'), '123456')
    await usuario.click(screen.getByRole('button', { name: 'Ingresar' }))
    expect(await screen.findByText('Sesión de plataforma: Operador')).toBeInTheDocument()
    expect(cuerpo(api, 'POST /api/plataforma/auth/login')).toEqual({ correo: 'op@incidesec.example', password: 'Clave-de-plataforma-1', codigo: '123456' })
    expect(cabecera(api, 'POST /api/plataforma/auth/login')).toBe('1')
    expect(await screen.findByText(/Invitación pendiente · envío fallido/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Reenviar invitación' })).toBeInTheDocument()
    expect(screen.getByText(/no accede a incidentes, evidencias/)).toBeInTheDocument()

    await usuario.type(screen.getByLabelText('Organización'), 'Panadería Sol')
    await usuario.type(screen.getByLabelText('Dominio'), 'sol.example.bo')
    await usuario.type(screen.getByLabelText('Correo del administrador inicial'), 'admin@sol.example.bo')
    await usuario.click(screen.getByRole('button', { name: 'Registrar y enviar invitación' }))
    expect(await screen.findByText(/no se pudo enviar/)).toBeInTheDocument()
    expect(cuerpo(api, 'POST /api/plataforma/organizaciones')).toEqual({ nombre: 'Panadería Sol', dominio: 'sol.example.bo', correoAdmin: 'admin@sol.example.bo', nombreAdmin: '' })
    await waitFor(() => expect(api.cuenta('GET /api/plataforma/organizaciones')).toBeGreaterThan(1))
  })

  it('cerrar sesion devuelve al acceso aunque el refetch de /yo falle con 401 (React Query conserva los datos previos)', async () => {
    let sesion = true
    const api = simularApi({
      'GET /api/plataforma/auth/yo': () => (sesion ? respuesta(200, { correo: 'op@incidesec.example', nombre: 'Operador' }) : respuesta(401, { codigo: 'NO_AUTENTICADO', mensaje: 'x' })),
      'GET /api/plataforma/organizaciones': () => (sesion ? respuesta(200, []) : respuesta(401, { codigo: 'NO_AUTENTICADO', mensaje: 'x' })),
      'POST /api/plataforma/auth/logout': () => { sesion = false; return new Response(null, { status: 204 }) },
    })
    const usuario = userEvent.setup()
    await montar('/plataforma')
    expect(await screen.findByText('Sesión de plataforma: Operador')).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Ingreso de plataforma' })).toBeInTheDocument()
    expect(screen.queryByText('Sesión de plataforma: Operador')).toBeNull()
    expect(api.cuenta('POST /api/plataforma/auth/logout')).toBe(1)
  })

  it('sincronizar permisos: POST sin cuerpo con la cabecera de plataforma y solo informa cuantos codigos se agregaron', async () => {
    const api = simularApi({
      'GET /api/plataforma/auth/yo': () => respuesta(200, { correo: 'op@incidesec.example', nombre: 'Operador' }),
      'GET /api/plataforma/organizaciones': () => respuesta(200, [
        { id: 'o-9', nombre: 'Laboratorio A', dominio: 'lab.example.bo', activa: true, creadaAt: '2026-11-12T10:00:00Z', usuarios: 5,
          invitacionEstado: 'USADA', invitacionExpira: '2099-01-01T00:00:00Z', envioEstado: 'ENVIADO' },
      ]),
      'POST /api/plataforma/organizaciones/o-9/sincronizar-permisos': () => respuesta(200, { agregados: ['CORREO_LIBERAR_DIRECTO', 'CORREO_RETENER'] }),
    })
    const usuario = userEvent.setup()
    await montar('/plataforma')
    await usuario.click(await screen.findByRole('button', { name: 'Sincronizar permisos' }))
    expect(await screen.findByText('Permisos sincronizados: 2 agregado(s) al administrador.')).toBeInTheDocument()
    expect(cabecera(api, 'POST /api/plataforma/organizaciones/o-9/sincronizar-permisos')).toBe('1')
    expect(screen.queryByText(/CORREO_RETENER/)).toBeNull() // la interfaz no lista contenido ni codigos: solo el conteo
  })

  it('confirmar propiedad Wazuh: dialogo propio (no window.confirm) con los datos de la instalacion, casilla obligatoria y un solo POST', async () => {
    const nativo = vi.spyOn(window, 'confirm')
    const api = simularApi({
      'GET /api/plataforma/auth/yo': () => respuesta(200, { correo: 'op@incidesec.example', nombre: 'Operador' }),
      'GET /api/plataforma/organizaciones': () => respuesta(200, []),
      'GET /api/plataforma/wazuh/dedicadas': () => respuesta(200, [{ fuenteId: 'f-1', organizacionId: 'o-1', organizacion: 'Laboratorio A', fuente: 'wazuh-local', modalidad: 'DEDICADA', activa: true,
        instancia: '127.0.0.1:9200', clusterUuid: 'q_Uk9_4hQSmAcRbMTbTyqQ', verificadaAt: '2026-12-06T23:38:00Z', confirmada: false }]),
      'POST /api/plataforma/wazuh/fuentes/f-1/confirmar': () => new Response(null, { status: 204 }),
    })
    const usuario = userEvent.setup()
    await montar('/plataforma')
    await usuario.click(await screen.findByRole('button', { name: 'Confirmar propiedad' }))
    const dialogo = await screen.findByRole('dialog', { name: 'Confirmar propiedad de la instalación' })
    expect(within(dialogo).getByText('Laboratorio A')).toBeInTheDocument()
    expect(within(dialogo).getByText('127.0.0.1:9200')).toBeInTheDocument()
    expect(within(dialogo).getByText(/no aprueba ningún agente automáticamente/)).toBeInTheDocument()
    const confirmar = within(dialogo).getByRole('button', { name: 'Confirmar propiedad' })
    expect(confirmar).toBeDisabled() // sin la casilla no se envia
    await usuario.click(within(dialogo).getByRole('checkbox'))
    await usuario.click(confirmar)
    await waitFor(() => expect(api.cuenta('POST /api/plataforma/wazuh/fuentes/f-1/confirmar')).toBe(1))
    expect(cuerpo(api, 'POST /api/plataforma/wazuh/fuentes/f-1/confirmar')).toEqual({ instancia: '127.0.0.1:9200', clusterUuid: 'q_Uk9_4hQSmAcRbMTbTyqQ' })
    expect(nativo).not.toHaveBeenCalled()
    nativo.mockRestore()
  })
})
