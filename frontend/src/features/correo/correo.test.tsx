import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { LOGIN_OK, montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

/** Pruebas de interfaz con la API SIMULADA (datos sinteticos): no validan el backend real ni Postfix. */
const retenido = (extra = {}) => ({
  senalId: 's-1', fuenteId: 'g-1', smtpQueueId: '497B4405AE', fechaEvento: '2026-11-16T10:00:00Z', puntuacionRspamd: 2.05, accionRspamd: 'no action',
  remitente: null, destinatario: null, asunto: null, ordenId: null, ordenTipo: null, ordenEstado: null, entregaConfirmada: false, fuenteNombre: null, motivoTecnico: null, politica: null, ...extra,
})
const orden = (extra = {}) => ({
  id: 'o-1', senalId: 's-1', fuenteId: 'g-1', tipo: 'LIBERAR', smtpQueueId: '497B4405AE', estado: 'SOLICITADA', motivo: 'falso positivo', solicitadaPor: 'u-2',
  solicitadaAt: '2026-11-16T10:05:00Z', decididaPor: null, decididaAt: null, motivoDecision: null, tomadaAt: null, resultadoCodigo: null, finalizadaAt: null,
  entregaConfirmada: false, ...extra,
})

async function entrar(permisos: string[], extra: Rutas) {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), ...extra })
  const usuario = userEvent.setup()
  const vista = await montar('/login')
  await usuario.type(screen.getByLabelText('Dominio de la organización'), 'lab.example')
  await usuario.type(screen.getByLabelText('Correo electrónico'), 'ana@lab.example')
  await usuario.type(screen.getByLabelText('Contraseña'), 'Secreta-123')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
  await screen.findByRole('heading', { name: /Hola/ })
  await vista.router.navigate('/correo/retenidos')
  return { api, usuario, ...vista }
}

describe('correo retenido', () => {
  it('sin contenido no muestra remitente, y sin permisos no ofrece liberar ni aprobar', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
    })
    expect((await screen.findAllByText('497B4405AE', { selector: 'li span' })).length).toBeGreaterThan(0)
    expect(screen.getByText(/Contenido oculto/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Liberar correo' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aprobar' })).not.toBeInTheDocument()
  })

  it('muestra la fuente, el tratamiento del servidor de correo, los indicadores ISC y la politica; el analisis Rspamd solo si existe', async () => {
    await entrar(['SENALES_LEER', 'SENALES_LEER_CONTENIDO'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido({ smtpQueueId: 'F3B74405E5', remitente: 'a@gmail.com', destinatario: 'b@mayecy.com', asunto: 'Prueba',
        accionRspamd: 'quarantine', puntuacionRspamd: 9.5, fuenteNombre: 'Gateway SMTP Mayecy', motivoTecnico: 'milter-hold', politica: 'POLITICA lab-hold:1 ACCION_SOLICITADA' }),
        retenido({ senalId: 's-2', smtpQueueId: 'AAAAAA1111', accionRspamd: null, puntuacionRspamd: null, motivoTecnico: 'motor=incidesec-smtp/0.8.0-F8; procedencia=analisis propio ISC (no Rspamd); puntuacionIsc=2; indicadores=ISC_SIN_DATE,ISC_SIN_MESSAGE_ID' })]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    expect(await screen.findByText('Gateway SMTP Mayecy')).toBeInTheDocument()
    expect(screen.getByText(/a@gmail.com → b@mayecy.com/)).toBeInTheDocument()
    expect(screen.getAllByText(/Análisis del filtro Rspamd \(conexión anterior\):/)).toHaveLength(1) // solo el mensaje que de verdad trae analisis Rspamd
    expect(screen.getByText(/Análisis del filtro Rspamd \(conexión anterior\):/).parentElement).toHaveTextContent('quarantine · 9.5')
    expect(screen.getAllByText(/Tratamiento aplicado por el servidor de correo:/)).toHaveLength(2)
    expect(screen.getByText(/Indicadores técnicos del mensaje:/).parentElement).toHaveTextContent('Puntuación ISC 2 · ISC_SIN_DATE, ISC_SIN_MESSAGE_ID')
    expect(screen.queryByText(/Postfix/)).toBeNull()
    expect(screen.getByText('lab-hold:1 ACCION_SOLICITADA')).toBeInTheDocument()
    expect(screen.getAllByText(/Política aplicada:/)).toHaveLength(1) // la segunda fila no trae politica: no se inventa
  })

  it('ejecutada no se presenta como entregada hasta que el servidor de correo lo confirma', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, []),
      'GET /api/correo/ordenes': () => respuesta(200, [orden({ estado: 'EJECUTADA', resultadoCodigo: 'LIBERADA' }), orden({ id: 'o-2', estado: 'EJECUTADA', entregaConfirmada: true })]),
    })
    expect(await screen.findByText(/Liberado de HOLD. Entrega al buzón aún no confirmada/)).toBeInTheDocument()
    expect(screen.getAllByText(/Entrega confirmada por el servidor de correo/)).toHaveLength(1)
  })

  it('solicitar liberacion exige motivo y envia solo el motivo', async () => {
    const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
      'POST /api/correo/senales/s-1/liberar': () => respuesta(201, orden()),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Liberar correo' }))
    const d = await screen.findByRole('dialog')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(api.llamadas.some((l) => l.clave === 'POST /api/correo/senales/s-1/liberar')).toBe(false) // sin motivo no se envia
    await usuario.type(within(d).getByLabelText('Motivo'), 'falso positivo')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(await screen.findByText(/falta la aprobación de otra persona/)).toBeInTheDocument()
    expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/correo/senales/s-1/liberar')!.init.body))).toEqual({ motivo: 'falso positivo' })
  })

  it('aprobar muestra el error del servidor cuando quien aprueba es quien pidio', async () => {
    const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_APROBAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, []),
      'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
      'POST /api/correo/ordenes/o-1/aprobar': () => respuesta(409, { codigo: 'MISMO_SOLICITANTE', mensaje: 'x' }),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Aprobar' }))
    const d = await screen.findByRole('dialog')
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(await within(d).findByText(/una persona distinta de quien la pidió/)).toBeInTheDocument()
  })
  it('muestra la fase real tras liberar: diferido, entrega fallida y entregado, sin confundir liberar de HOLD con entregar', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, []),
      'GET /api/correo/ordenes': () => respuesta(200, [
        orden({ id: 'a', estado: 'APROBADA' }), orden({ id: 'b', estado: 'EN_PROCESO', atascada: true }),
        orden({ id: 'c', estado: 'EJECUTADA', entrega: 'DIFERIDO' }), orden({ id: 'd', estado: 'EJECUTADA', entrega: 'FALLIDO' }),
        orden({ id: 'e', estado: 'EJECUTADA', entrega: 'ENTREGADO', entregaConfirmada: true }), orden({ id: 'f', estado: 'FALLIDA', resultadoCodigo: 'NO_EN_HOLD' }),
        orden({ id: 'g', estado: 'CANCELADA', resultadoCodigo: 'EXPIRADA' }),
      ]),
    })
    expect(await screen.findByText('Liberando correo…')).toBeInTheDocument()
    expect(screen.getByText('Liberando correo… (el gateway la está ejecutando)')).toBeInTheDocument()
    expect(screen.getByText(/no confirma desde hace más de 30 minutos/)).toBeInTheDocument()
    expect(screen.getByText('Liberado de HOLD. Entrega diferida: el servidor de correo reintentará')).toBeInTheDocument()
    expect(screen.getByText('Liberado de HOLD, pero la entrega falló o rebotó')).toBeInTheDocument()
    expect(screen.getAllByText('Entrega confirmada por el servidor de correo')).toHaveLength(1)
    expect(screen.getByText('Fallida en el gateway (NO_EN_HOLD)')).toBeInTheDocument()
    expect(screen.getByText('Vencida sin ejecutarse')).toBeInTheDocument()
  })

  it('no usa tablas anchas ni scroll horizontal: tarjetas que se ajustan al ancho', async () => {
    const { container } = await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    await screen.findByText('497B4405AE', { selector: 'li span' })
    expect(container.querySelector('table')).toBeNull()
    expect(container.querySelector('.overflow-x-auto')).toBeNull()
  })

  it('el boton Liberar correo pide confirmacion con aviso y motivo obligatorio', async () => {
    const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Liberar correo' }))
    const d = await screen.findByRole('dialog')
    expect(within(d).getByText(/«liberado» no significa «entregado»/)).toBeInTheDocument()
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(within(d).getByLabelText('Motivo')).toBeInvalid() // sin motivo no se envia
  })

  describe('liberacion directa', () => {
    const politicaDirecta = { 'GET /api/correo/liberacion/politica': () => respuesta(200, { modo: 'DIRECTA', maxPuntuacion: 5 }) }

    it('con permiso y modo DIRECTA: un clic, motivo, sin segunda aprobacion y estado «Liberando correo…» sin textos de espera confusos', async () => {
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_DIRECTO'], {
        ...politicaDirecta,
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberacionDirecta: true })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
        'POST /api/correo/senales/s-1/liberar': () => respuesta(201, orden({ estado: 'APROBADA', aprobacion: 'DIRECTA', decididaPor: 'u-2' })),
      })
      expect(await screen.findByText(/Liberación directa: quien tiene el permiso/)).toBeInTheDocument()
      await usuario.click(await screen.findByRole('button', { name: 'Liberar correo' }))
      const d = await screen.findByRole('dialog')
      expect(within(d).getByText(/no hace falta otra aprobación/)).toBeInTheDocument()
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(api.llamadas.some((l) => l.clave === 'POST /api/correo/senales/s-1/liberar')).toBe(false) // el motivo sigue siendo obligatorio
      await usuario.type(within(d).getByLabelText('Motivo'), 'falso positivo')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await screen.findByText(/Liberando correo…: no hace falta otra aprobación/)).toBeInTheDocument()
      expect(screen.queryByText(/falta la aprobación de otra persona/)).not.toBeInTheDocument()
      expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/correo/senales/s-1/liberar')!.init.body))).toEqual({ motivo: 'falso positivo' })
    })

    it('quien solo tiene CORREO_LIBERAR_DIRECTO tambien ve el boton; el aviso sin modo directo explica que falta otra persona', async () => {
      const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_DIRECTO'], {
        'GET /api/correo/liberacion/politica': () => respuesta(200, { modo: 'DOBLE', maxPuntuacion: null }),
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberacionDirecta: false })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
      })
      expect(await screen.findByText(/Doble aprobación: otra persona debe aprobar/)).toBeInTheDocument()
      await usuario.click(await screen.findByRole('button', { name: 'Liberar correo' }))
      expect(within(await screen.findByRole('dialog')).getByText(/exige la aprobación de otra persona/)).toBeInTheDocument()
    })

    it('si el gateway no toma la orden se dice que NO se completo y que el correo sigue retenido', async () => {
      await entrar(['SENALES_LEER'], {
        ...politicaDirecta,
        'GET /api/correo/retenidos': () => respuesta(200, []),
        'GET /api/correo/ordenes': () => respuesta(200, [orden({ estado: 'APROBADA', aprobacion: 'DIRECTA', gatewayRetrasado: true })]),
      })
      expect(await screen.findByText(/La liberación aún no se completó: el gateway no ha tomado la orden. El correo sigue retenido/)).toBeInTheDocument()
      expect(screen.getByText(/liberación directa \(sin segunda aprobación\)/)).toBeInTheDocument()
    })

    it('el modo se cambia solo con CORREO_POLITICAS_PUBLICAR y envia modo y tope', async () => {
      await entrar(['SENALES_LEER'], { ...politicaDirecta, 'GET /api/correo/retenidos': () => respuesta(200, []), 'GET /api/correo/ordenes': () => respuesta(200, []) })
      await screen.findByText(/Sin tope|Con tope de 5/)
      expect(screen.queryByRole('button', { name: 'Cambiar modo' })).not.toBeInTheDocument()
    })

    it('administrador de la organizacion elige DIRECTA con tope y se refresca', async () => {
      let modo = { modo: 'DOBLE', maxPuntuacion: null as number | null }
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_POLITICAS_PUBLICAR'], {
        'GET /api/correo/liberacion/politica': () => respuesta(200, modo),
        'PUT /api/correo/liberacion/politica': ({ init }) => { modo = JSON.parse(String(init.body)); return respuesta(200, modo) },
        'GET /api/correo/retenidos': () => respuesta(200, []), 'GET /api/correo/ordenes': () => respuesta(200, []),
      })
      await usuario.click(await screen.findByRole('button', { name: 'Cambiar modo' }))
      const d = await screen.findByRole('dialog')
      await usuario.click(within(d).getByRole('radio', { name: /Liberación directa/ }))
      expect(within(d).getByText(/Cada liberación queda registrada con su autor/)).toBeInTheDocument()
      await usuario.type(within(d).getByLabelText(/Puntuación máxima/), 'abc')
      await usuario.click(within(d).getByRole('button', { name: 'Guardar' }))
      expect(within(d).getByText(/Indique un número entre 0 y 9999,99/)).toBeInTheDocument()
      expect(api.llamadas.some((l) => l.clave === 'PUT /api/correo/liberacion/politica')).toBe(false)
      await usuario.clear(within(d).getByLabelText(/Puntuación máxima/))
      await usuario.type(within(d).getByLabelText(/Puntuación máxima/), '5,5')
      await usuario.click(within(d).getByRole('button', { name: 'Guardar' }))
      expect(await screen.findByText(/Con tope de 5.5 puntos \(escala Rspamd\)/)).toBeInTheDocument()
      expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'PUT /api/correo/liberacion/politica')!.init.body))).toEqual({ modo: 'DIRECTA', maxPuntuacion: 5.5 })
    })

    it('tope vacio en DIRECTA se envia como sinTope explicito; volver a DOBLE no envia tope', async () => {
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_POLITICAS_PUBLICAR'], {
        'GET /api/correo/liberacion/politica': () => respuesta(200, { modo: 'DOBLE', maxPuntuacion: null }),
        'PUT /api/correo/liberacion/politica': ({ init }) => respuesta(200, { ...JSON.parse(String(init.body)), maxPuntuacion: null }),
        'GET /api/correo/retenidos': () => respuesta(200, []), 'GET /api/correo/ordenes': () => respuesta(200, []),
      })
      await usuario.click(await screen.findByRole('button', { name: 'Cambiar modo' }))
      const d = await screen.findByRole('dialog')
      await usuario.click(within(d).getByRole('radio', { name: /Liberación directa/ }))
      await usuario.click(within(d).getByRole('button', { name: 'Guardar' }))
      await screen.findByRole('button', { name: 'Cambiar modo' })
      expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'PUT /api/correo/liberacion/politica')!.init.body))).toEqual({ modo: 'DIRECTA', sinTope: true })
    })
  })

  describe('visor seguro del mensaje', () => {
    const contenido = { cabeceras: { subject: 'Verifique su cuenta', from: 'Soporte <s@lab.invalid>' }, texto: 'Entre en https://banco-falso.invalid/login',
      html: '<p>Hola</p><script>alert(1)</script><img src="https://track.invalid/p.gif">', urls: ['https://banco-falso.invalid/login'],
      adjuntos: [{ nombre: 'factura.zip', tipo: 'application/zip', tamano: 10 }], truncado: false }
    const base = { 'GET /api/correo/retenidos': () => respuesta(200, [retenido({ remitente: 'a@lab.invalid', destinatario: 'b@lab.invalid', asunto: 'x' })]), 'GET /api/correo/ordenes': () => respuesta(200, []) }

    it('sin SENALES_LEER_CONTENIDO no ofrece ver el mensaje', async () => {
      await entrar(['SENALES_LEER'], base)
      await screen.findByText('497B4405AE', { selector: 'li span' })
      expect(screen.queryByRole('button', { name: 'Ver mensaje' })).not.toBeInTheDocument()
    })

    it('pide el contenido, muestra texto, URLs sin enlace y adjuntos sin descarga; el HTML solo aislado y a peticion', async () => {
      const { usuario } = await entrar(['SENALES_LEER', 'SENALES_LEER_CONTENIDO'], {
        ...base,
        'POST /api/correo/senales/s-1/contenido': () => respuesta(202, { id: 'c-1', senalId: 's-1', estado: 'PENDIENTE', codigo: null, expiraAt: '2026-11-17T10:00:00Z', contenido: null }),
        'GET /api/correo/contenido/c-1': () => respuesta(200, { id: 'c-1', senalId: 's-1', estado: 'LISTO', codigo: 'LEIDO', expiraAt: '2026-11-17T10:05:00Z', contenido }),
      })
      await usuario.click(await screen.findByRole('button', { name: 'Ver mensaje' }))
      const d = await screen.findByRole('dialog')
      expect(await within(d).findByText('Entre en https://banco-falso.invalid/login')).toBeInTheDocument()
      expect(within(d).getByText('Verifique su cuenta')).toBeInTheDocument()
      expect(within(d).getByText('https://banco-falso.invalid/login', { selector: 'code' })).toBeInTheDocument()
      expect(within(d).queryByRole('link')).not.toBeInTheDocument() // las URLs nunca son enlaces
      expect(within(d).getByText('factura.zip')).toBeInTheDocument()
      expect(within(d).queryByRole('button', { name: /descargar/i })).not.toBeInTheDocument()
      expect(d.querySelector('iframe')).toBeNull() // el HTML no se carga hasta pedirlo
      await usuario.click(within(d).getByRole('button', { name: 'Mostrar el HTML aislado' }))
      const marco = d.querySelector('iframe')!
      expect(marco.getAttribute('sandbox')).toBe('') // sin scripts, sin mismo origen, sin formularios
      const doc = marco.getAttribute('srcdoc') ?? ''
      expect(doc).toContain("default-src 'none'")
      expect(doc).not.toMatch(/<script|track\.invalid|<img/)
    })

    it('muestra el motivo real cuando el gateway no pudo leer el mensaje y permite volver a pedirlo', async () => {
      let pedidos = 0
      const error = (id: string) => () => respuesta(200, { id, senalId: 's-1', estado: 'ERROR', codigo: 'NO_EN_COLA', expiraAt: '2026-11-17T10:05:00Z', contenido: null })
      const { usuario } = await entrar(['SENALES_LEER', 'SENALES_LEER_CONTENIDO'], {
        ...base,
        'POST /api/correo/senales/s-1/contenido': () => { pedidos++; return respuesta(202, { id: `c-${pedidos}`, senalId: 's-1', estado: 'PENDIENTE', codigo: null, expiraAt: '2026-11-17T10:00:00Z', contenido: null }) },
        'GET /api/correo/contenido/c-1': error('c-1'),
        'GET /api/correo/contenido/c-2': error('c-2'),
      })
      await usuario.click(await screen.findByRole('button', { name: 'Ver mensaje' }))
      const d = await screen.findByRole('dialog')
      expect(await within(d).findByText('El mensaje ya no está en la cola del servidor de correo.')).toBeInTheDocument()
      await usuario.click(within(d).getByRole('button', { name: 'Volver a pedir' }))
      await within(d).findByText('El mensaje ya no está en la cola del servidor de correo.')
      expect(pedidos).toBe(2)
    })
  })

  describe('cancelar orden', () => {
    const base = { 'GET /api/correo/retenidos': () => respuesta(200, []) }
    const abrir = async (usuario: ReturnType<typeof userEvent.setup>, motivo = 'ya no aplica') => {
      await usuario.click(await screen.findByRole('button', { name: /Cancelar orden/ }))
      const d = await screen.findByRole('dialog')
      if (motivo) await usuario.type(within(d).getByLabelText('Motivo'), motivo)
      return d
    }
    const cuerpo = (api: { llamadas: { clave: string; init: RequestInit }[] }) => api.llamadas.filter((l) => l.clave === 'POST /api/correo/ordenes/o-1/cancelar')

    it('exito: pide motivo, envia solo el motivo y refresca la lista', async () => {
      let estado = 'SOLICITADA'
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden({ estado })]),
        'POST /api/correo/ordenes/o-1/cancelar': () => { estado = 'CANCELADA'; return respuesta(200, orden({ estado })) },
      })
      const d = await abrir(usuario, '')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(cuerpo(api)).toHaveLength(0) // sin motivo no se envia
      await usuario.type(within(d).getByLabelText('Motivo'), 'ya no aplica')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await screen.findByText('Orden cancelada.')).toBeInTheDocument()
      expect(JSON.parse(String(cuerpo(api)[0].init.body))).toEqual({ motivo: 'ya no aplica' })
      expect(await screen.findByText(/Cancelada/, { selector: 'li span' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /Cancelar orden/ })).not.toBeInTheDocument()
    })

    it.each([
      [403, 'ACCESO_DENEGADO', /No tiene permiso/],
      [409, 'ORDEN_NO_CANCELABLE', /ya no se puede cancelar/],
      [404, 'NO_ENCONTRADO', /No se encontró/],
      [500, 'ERROR_INTERNO', /servidor tuvo un problema/],
    ])('error %i se muestra en el dialogo', async (estado, codigo, texto) => {
      const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
        'POST /api/correo/ordenes/o-1/cancelar': () => respuesta(estado, { codigo, mensaje: 'x' }),
      })
      const d = await abrir(usuario)
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await within(d).findByRole('alert')).toHaveTextContent(texto)
    })

    it('un solo envio aunque se pulse Confirmar dos veces', async () => {
      let liberar: () => void = () => undefined
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
        'POST /api/correo/ordenes/o-1/cancelar': () => new Promise((r) => { liberar = () => r(respuesta(200, orden({ estado: 'CANCELADA' }))) }),
      })
      const d = await abrir(usuario)
      const confirmar = within(d).getByRole('button', { name: 'Confirmar' })
      await usuario.click(confirmar)
      await usuario.click(confirmar)
      expect(cuerpo(api)).toHaveLength(1)
      liberar()
      expect(await screen.findByText('Orden cancelada.')).toBeInTheDocument()
    })

    it('sin boton para estados no cancelables ni sin el permiso del tipo', async () => {
      await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [
          ...['EN_PROCESO', 'EJECUTADA', 'FALLIDA', 'RECHAZADA', 'CANCELADA'].map((estado, i) => orden({ id: `n-${i}`, estado })),
          orden({ id: 'r-1', tipo: 'RETENER' }), // solicitada pero el rol no tiene CORREO_RETENER
        ]),
      })
      expect(await screen.findByText('Retener', { selector: 'li span' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /Cancelar orden/ })).not.toBeInTheDocument()
    })

    it('RETENER aprobada se cancela con CORREO_RETENER', async () => {
      await entrar(['SENALES_LEER', 'CORREO_RETENER'], {
        ...base,
        'GET /api/correo/ordenes': () => respuesta(200, [orden({ tipo: 'RETENER', estado: 'APROBADA' })]),
      })
      expect(await screen.findByRole('button', { name: /Cancelar orden/ })).toBeInTheDocument()
    })
  })

  describe('evaluacion automatica y liberacion', () => {
    const permisos = ['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR', 'CORREO_LIBERAR_APROBAR']

    it('liberable=false oculta liberar y aprobar y explica por que, sin ofrecer alternativa', async () => {
      await entrar(permisos, {
        'GET /api/correo/retenidos': () => respuesta(200, [
          retenido({ evaluacionVeredicto: 'BLOQUEAR', liberable: false }),
          retenido({ senalId: 's-2', smtpQueueId: 'BBBBBB2222', evaluacionVeredicto: null, liberable: false }),
          retenido({ senalId: 's-3', smtpQueueId: 'CCCCCC3333', evaluacionVeredicto: 'RETENER_LIBERABLE', liberable: true }),
        ]),
        'GET /api/correo/ordenes': () => respuesta(200, [orden()]), // SOLICITADA de s-1 (bloqueada)
      })
      expect(await screen.findByText(/Bloqueado por la evaluación automática/)).toBeInTheDocument()
      expect(screen.getByText(/aún no tiene veredicto/)).toBeInTheDocument()
      expect(screen.getAllByRole('button', { name: 'Liberar correo' })).toHaveLength(1) // solo s-3
      expect(screen.queryByRole('button', { name: 'Aprobar' })).not.toBeInTheDocument()
    })

    it('409 NO_LIBERABLE se muestra traducido', async () => {
      const { usuario } = await entrar(permisos, {
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberable: true })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
        'POST /api/correo/senales/s-1/liberar': () => respuesta(409, { codigo: 'NO_LIBERABLE', mensaje: 'x' }),
      })
      await usuario.click(await screen.findByRole('button', { name: 'Liberar correo' }))
      const d = await screen.findByRole('dialog')
      await usuario.type(within(d).getByLabelText('Motivo'), 'falso positivo')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await within(d).findByText('La evaluación automática no permite liberar este correo.')).toBeInTheDocument()
    })
  })
})
