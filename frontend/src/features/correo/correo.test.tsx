import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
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

/** La lista de ordenes ahora se pagina en el SERVIDOR: si la prueba solo simula la lista completa, se deriva de ella la ruta paginada (7 por pagina, ?contiene= devuelve la pagina que la contiene). */
function conPaginaDeOrdenes(extra: Rutas): Rutas {
  const base = extra['GET /api/correo/ordenes']
  if (!base || extra['GET /api/correo/ordenes/pagina']) return extra
  return { ...extra, 'GET /api/correo/ordenes/pagina': async (a) => {
    const lista = (await (await base(a)).json()) as { id: string }[]
    const t = Number(a.url.searchParams.get('tamano') ?? 7)
    let p = Number(a.url.searchParams.get('pagina') ?? 0)
    const c = a.url.searchParams.get('contiene')
    if (c) { const i = lista.findIndex((o) => o.id === c); if (i >= 0) p = Math.floor(i / t) }
    return respuesta(200, { contenido: lista.slice(p * t, (p + 1) * t), pagina: p, tamano: t, total: lista.length })
  } }
}

async function entrar(permisos: string[], extra: Rutas) {
  const api = simularApi({ 'POST /api/auth/login': () => respuesta(200, LOGIN_OK), 'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)), ...conPaginaDeOrdenes(extra) })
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
    expect((await screen.findAllByText('497B4405AE', { selector: 'li dd' })).length).toBeGreaterThan(0)
    expect(screen.getByText(/Contenido oculto/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aprobar y liberar correo' })).not.toBeInTheDocument()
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
    expect(screen.getAllByText(/^Análisis del filtro Rspamd \(conexión anterior\)$/)).toHaveLength(1) // solo el mensaje que de verdad trae analisis Rspamd
    expect(screen.getByText(/^Análisis del filtro Rspamd \(conexión anterior\)$/).nextElementSibling).toHaveTextContent('quarantine · 9.5')
    expect(screen.getAllByText(/^Tratamiento aplicado por el servidor de correo$/)).toHaveLength(2)
    expect(screen.getByText(/^Indicadores técnicos del mensaje$/).nextElementSibling).toHaveTextContent('Puntuación ISC 2 · ISC_SIN_DATE, ISC_SIN_MESSAGE_ID')
    expect(screen.queryByText(/Postfix/)).toBeNull()
    expect(screen.getByText('lab-hold:1 ACCION_SOLICITADA')).toBeInTheDocument()
    expect(screen.getAllByText(/^Política aplicada$/)).toHaveLength(1) // la segunda fila no trae politica: no se inventa
  })

  it('ejecutada no se presenta como entregada hasta que el servidor de correo lo confirma', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, []),
      'GET /api/correo/ordenes': () => respuesta(200, [orden({ estado: 'EJECUTADA', resultadoCodigo: 'LIBERADA' }), orden({ id: 'o-2', estado: 'EJECUTADA', entregaConfirmada: true })]),
    })
    expect(await screen.findByText(/Liberado. Entrega al buzón aún no confirmada/)).toBeInTheDocument()
    expect(screen.getAllByText(/Entrega confirmada por el servidor de correo/)).toHaveLength(1)
  })

  it('solicitar liberacion exige motivo y envia solo el motivo', async () => {
    const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
      'POST /api/correo/senales/s-1/liberar': () => respuesta(201, orden()),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Solicitar liberación' }))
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
  it('muestra la fase real tras liberar: diferido, entrega fallida y entregado, sin confundir liberar con entregar', async () => {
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
    expect(screen.getByText('Liberado. Entrega diferida: el servidor de correo reintentará')).toBeInTheDocument()
    expect(screen.getByText('Liberado, pero la entrega falló o rebotó')).toBeInTheDocument()
    expect(screen.getAllByText('Entrega confirmada por el servidor de correo')).toHaveLength(1)
    expect(screen.getByText('Fallida en el gateway (NO_EN_HOLD)')).toBeInTheDocument()
    expect(screen.getByText('Vencida sin ejecutarse')).toBeInTheDocument()
  })

  it('no usa tablas anchas ni scroll horizontal: tarjetas que se ajustan al ancho', async () => {
    const { container } = await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    await screen.findByText('497B4405AE', { selector: 'li dd' })
    expect(container.querySelector('table')).toBeNull()
    expect(container.querySelector('.overflow-x-auto')).toBeNull()
  })

  it('el boton Solicitar liberacion pide confirmacion con aviso y motivo obligatorio', async () => {
    const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido()]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    await usuario.click(await screen.findByRole('button', { name: 'Solicitar liberación' }))
    const d = await screen.findByRole('dialog')
    expect(within(d).getByText(/«liberado» no significa «entregado»/)).toBeInTheDocument()
    await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
    expect(within(d).getByLabelText('Motivo')).toBeInvalid() // sin motivo no se envia
  })

  it('plazo de 24 h: antes de vencer muestra el limite y ofrece liberar', async () => {
    await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberableHasta: '2099-01-02T12:00:00Z', plazoVencido: false })]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    expect(await screen.findByTestId('plazo')).toHaveTextContent(/Se puede liberar hasta/)
    expect(screen.getByRole('button', { name: 'Solicitar liberación' })).toBeInTheDocument()
  })

  it('plazo de 24 h vencido: muestra «Plazo de liberacion vencido» y no ofrece liberar', async () => {
    await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberableHasta: '2020-01-02T12:00:00Z', plazoVencido: true })]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    expect(await screen.findByTestId('plazo')).toHaveTextContent(/Plazo de liberación vencido/)
    expect(screen.queryByRole('button', { name: 'Solicitar liberación' })).not.toBeInTheDocument()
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
      await usuario.click(await screen.findByRole('button', { name: 'Aprobar y liberar correo' }))
      expect(screen.queryByRole('button', { name: 'Solicitar liberación' })).not.toBeInTheDocument()
      expect(screen.queryByText(/Modo de liberación/)).not.toBeInTheDocument() // la configuracion global no se muestra en la operacion diaria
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

    it('con DIRECTO y SOLICITAR se ofrecen «Aprobar y liberar correo» y «Delegar liberación»; delegar manda delegar=true y no libera', async () => {
      const { api, usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_DIRECTO', 'CORREO_LIBERAR_SOLICITAR'], {
        'GET /api/correo/liberacion/politica': () => respuesta(200, { modo: 'DOBLE', maxPuntuacion: null }),
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberacionDirecta: true })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
        'POST /api/correo/senales/s-1/liberar': () => respuesta(201, orden({ estado: 'SOLICITADA', aprobacion: 'DOBLE' })),
      })
      expect(await screen.findByRole('button', { name: 'Aprobar y liberar correo' })).toBeInTheDocument()
      await usuario.click(await screen.findByRole('button', { name: 'Delegar liberación' }))
      const d = await screen.findByRole('dialog')
      expect(within(d).getByText(/bandeja de quienes pueden aprobar/)).toBeInTheDocument()
      await usuario.type(within(d).getByLabelText('Motivo'), 'que lo revise el encargado')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await screen.findByText(/Liberación delegada/)).toBeInTheDocument()
      expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'POST /api/correo/senales/s-1/liberar')!.init.body))).toEqual({ motivo: 'que lo revise el encargado', delegar: true })
    })

    it('solo con DIRECTO no se ofrece delegar (no puede solicitar)', async () => {
      await entrar(['SENALES_LEER', 'CORREO_LIBERAR_DIRECTO'], {
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberacionDirecta: true })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
      })
      expect(await screen.findByRole('button', { name: 'Aprobar y liberar correo' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Delegar liberación' })).not.toBeInTheDocument()
    })

    it('quien solo tiene CORREO_LIBERAR_DIRECTO con la organizacion en doble aprobacion solo puede solicitar y se le explica por que', async () => {
      const { usuario } = await entrar(['SENALES_LEER', 'CORREO_LIBERAR_DIRECTO'], {
        'GET /api/correo/liberacion/politica': () => respuesta(200, { modo: 'DOBLE', maxPuntuacion: null }),
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberacionDirecta: false })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
      })
      expect(await screen.findByText(/Su organización exige que otra persona apruebe la liberación/)).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Aprobar y liberar correo' })).not.toBeInTheDocument() // con DOBLE obligatoria solo puede solicitar
      await usuario.click(await screen.findByRole('button', { name: 'Solicitar liberación' }))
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

    const sinCorreo = { 'GET /api/integraciones/fuentes': () => respuesta(200, []), 'GET /api/correo/retenidos': () => respuesta(200, []), 'GET /api/correo/ordenes': () => respuesta(200, []) }

    it('el modo vive en Politicas del correo (no en la operacion diaria) y solo se cambia con CORREO_POLITICAS_PUBLICAR', async () => {
      const { router } = await entrar(['SENALES_LEER', 'FUENTES_LEER'], { ...politicaDirecta, ...sinCorreo })
      expect(screen.queryByText(/Modo de liberación/)).not.toBeInTheDocument()
      await router.navigate('/correo/politicas')
      expect(await screen.findByText(/Modo de liberación/)).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Cambiar modo' })).not.toBeInTheDocument()
    })

    it('administrador elige DIRECTA: no hay campo de puntuacion Rspamd y sin tope historico se envia sinTope explicito; volver a DOBLE no envia tope', async () => {
      let modo = { modo: 'DOBLE', maxPuntuacion: null as number | null }
      const { api, usuario, router } = await entrar(['SENALES_LEER', 'FUENTES_LEER', 'CORREO_POLITICAS_PUBLICAR'], {
        ...sinCorreo,
        'GET /api/correo/liberacion/politica': () => respuesta(200, modo),
        'PUT /api/correo/liberacion/politica': ({ init }) => { const b = JSON.parse(String(init.body)); modo = { modo: b.modo, maxPuntuacion: b.maxPuntuacion ?? null }; return respuesta(200, modo) },
      })
      await router.navigate('/correo/politicas')
      await usuario.click(await screen.findByRole('button', { name: 'Cambiar modo' }))
      const d = await screen.findByRole('dialog')
      await usuario.click(within(d).getByRole('radio', { name: /Liberación directa/ }))
      expect(within(d).getByText(/Cada liberación queda registrada con su autor/)).toBeInTheDocument()
      expect(within(d).queryByLabelText(/Puntuación máxima/)).not.toBeInTheDocument() // el servidor propio no emite puntuacion Rspamd
      expect(within(d).queryByText(/Rspamd/)).not.toBeInTheDocument()
      await usuario.click(within(d).getByRole('button', { name: 'Guardar' }))
      await screen.findByRole('button', { name: 'Cambiar modo' })
      expect(JSON.parse(String(api.llamadas.find((l) => l.clave === 'PUT /api/correo/liberacion/politica')!.init.body))).toEqual({ modo: 'DIRECTA', sinTope: true })
      await usuario.click(screen.getByRole('button', { name: 'Cambiar modo' }))
      const d2 = await screen.findByRole('dialog')
      await usuario.click(within(d2).getByRole('radio', { name: /Doble aprobación/ }))
      await usuario.click(within(d2).getByRole('button', { name: 'Guardar' }))
      await screen.findByRole('button', { name: 'Cambiar modo' })
      expect(JSON.parse(String(api.llamadas.filter((l) => l.clave === 'PUT /api/correo/liberacion/politica')[1].init.body))).toEqual({ modo: 'DOBLE' })
    })

    it('un tope historico se conserva al guardar y solo se quita si la persona lo pide expresamente', async () => {
      const { api, usuario, router } = await entrar(['SENALES_LEER', 'FUENTES_LEER', 'CORREO_POLITICAS_PUBLICAR'], {
        ...sinCorreo,
        'GET /api/correo/liberacion/politica': () => respuesta(200, { modo: 'DIRECTA', maxPuntuacion: 5 }),
        'PUT /api/correo/liberacion/politica': ({ init }) => respuesta(200, { modo: 'DIRECTA', maxPuntuacion: JSON.parse(String(init.body)).maxPuntuacion ?? null }),
      })
      await router.navigate('/correo/politicas')
      expect(await screen.findByText(/conserva un tope histórico de 5 puntos de Rspamd/)).toBeInTheDocument()
      await usuario.click(await screen.findByRole('button', { name: 'Cambiar modo' }))
      const d = await screen.findByRole('dialog')
      await usuario.click(within(d).getByRole('button', { name: 'Guardar' })) // sin marcar: NO se borra en silencio
      await screen.findByRole('button', { name: 'Cambiar modo' })
      const puts = () => api.llamadas.filter((l) => l.clave === 'PUT /api/correo/liberacion/politica')
      expect(JSON.parse(String(puts()[0].init.body))).toEqual({ modo: 'DIRECTA', maxPuntuacion: 5 })
      await usuario.click(screen.getByRole('button', { name: 'Cambiar modo' }))
      const d2 = await screen.findByRole('dialog')
      await usuario.click(within(d2).getByRole('checkbox', { name: /Quitar el tope histórico/ }))
      await usuario.click(within(d2).getByRole('button', { name: 'Guardar' }))
      await screen.findByRole('button', { name: 'Cambiar modo' })
      expect(JSON.parse(String(puts()[1].init.body))).toEqual({ modo: 'DIRECTA', sinTope: true })
    })
  })

  describe('visor seguro del mensaje', () => {
    const contenido = { cabeceras: { subject: 'Verifique su cuenta', from: 'Soporte <s@lab.invalid>' }, texto: 'Entre en https://banco-falso.invalid/login',
      html: '<p>Hola</p><script>alert(1)</script><img src="https://track.invalid/p.gif">', urls: ['https://banco-falso.invalid/login'],
      adjuntos: [{ nombre: 'factura.zip', tipo: 'application/zip', tamano: 10 }], truncado: false }
    const base = { 'GET /api/correo/retenidos': () => respuesta(200, [retenido({ remitente: 'a@lab.invalid', destinatario: 'b@lab.invalid', asunto: 'x' })]), 'GET /api/correo/ordenes': () => respuesta(200, []) }

    it('sin SENALES_LEER_CONTENIDO no ofrece ver el mensaje', async () => {
      await entrar(['SENALES_LEER'], base)
      await screen.findByText('497B4405AE', { selector: 'li dd' })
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
      expect(screen.getAllByRole('button', { name: 'Solicitar liberación' })).toHaveLength(1) // solo s-3
      expect(screen.queryByRole('button', { name: 'Aprobar' })).not.toBeInTheDocument()
    })

    it('409 NO_LIBERABLE se muestra traducido', async () => {
      const { usuario } = await entrar(permisos, {
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberable: true })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
        'POST /api/correo/senales/s-1/liberar': () => respuesta(409, { codigo: 'NO_LIBERABLE', mensaje: 'x' }),
      })
      await usuario.click(await screen.findByRole('button', { name: 'Solicitar liberación' }))
      const d = await screen.findByRole('dialog')
      await usuario.type(within(d).getByLabelText('Motivo'), 'falso positivo')
      await usuario.click(within(d).getByRole('button', { name: 'Confirmar' }))
      expect(await within(d).findByText('La evaluación automática no permite liberar este correo.')).toBeInTheDocument()
    })
  })
  describe('tarjeta del correo retenido y roles', () => {
    it('muestra primero asunto, remitente, destinatario, clasificacion y motivo; lo tecnico queda en Detalles avanzados', async () => {
      await entrar(['SENALES_LEER', 'SENALES_LEER_CONTENIDO'], {
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ remitente: 'ventas@mi-prueba.test', destinatario: 'buzon@lab.invalid', asunto: 'Cotizacion de sillas',
          evaluacionVeredicto: 'RETENER_LIBERABLE', liberable: true, evaluacionCategoria: 'LEGITIMO', evaluacionMotivos: ['POLITICA_RETENER'], motivoTecnico: 'motor=incidesec-smtp/0.8.0-F8; puntuacionIsc=2; indicadores=ISC_SIN_DATE' })]),
        'GET /api/correo/ordenes': () => respuesta(200, []),
      })
      expect(await screen.findByText('Cotizacion de sillas')).toBeInTheDocument()
      expect(screen.getByText(/ventas@mi-prueba.test → buzon@lab.invalid/)).toBeInTheDocument()
      expect(screen.getByText('Legítimo')).toBeInTheDocument()
      expect(screen.getByText('La política de su organización pide retener este mensaje.')).toBeInTheDocument()
      expect(screen.getByText('Sin solicitud')).toBeInTheDocument()
      const avanzado = screen.getByText('Detalles avanzados').closest('details')!
      expect(avanzado).not.toHaveAttribute('open')
      expect(within(avanzado).getByText('497B4405AE')).toBeInTheDocument() // la cola y los indicadores no se pierden
      expect(within(avanzado).getAllByText(/ISC_SIN_DATE/).length).toBeGreaterThan(0)
    })

    it('solo cinco mensajes por pagina, con total y navegacion; ninguno se oculta', async () => {
      const siete = Array.from({ length: 7 }, (_, i) => retenido({ senalId: 's-' + (i + 1), smtpQueueId: 'COLA00000' + (i + 1) }))
      const { usuario } = await entrar(['SENALES_LEER'], { 'GET /api/correo/retenidos': () => respuesta(200, siete), 'GET /api/correo/ordenes': () => respuesta(200, []) })
      expect(await screen.findAllByRole('link', { name: 'Ver señal' })).toHaveLength(5)
      expect(screen.getAllByText(/Mostrando 1–5 de 7/)).toHaveLength(2) // paginacion ARRIBA y ABAJO, mismo estado
      expect(screen.getAllByRole('button', { name: 'Anterior' })).toHaveLength(2)
      screen.getAllByRole('button', { name: 'Anterior' }).forEach((b) => expect(b).toBeDisabled())
      await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' })[0]) // el de arriba
      expect(await screen.findAllByRole('link', { name: 'Ver señal' })).toHaveLength(2)
      expect(screen.getAllByText(/Mostrando 6–7 de 7/)).toHaveLength(2) // el de abajo quedo sincronizado
      screen.getAllByRole('button', { name: 'Siguiente' }).forEach((b) => expect(b).toBeDisabled())
      await usuario.click(screen.getAllByRole('button', { name: 'Anterior' })[1]) // y se puede volver desde el de abajo
      expect(await screen.findAllByRole('link', { name: 'Ver señal' })).toHaveLength(5)
    })

    it('quien solo tiene lectura ve los mensajes pero ningun boton de liberar, solicitar ni aprobar', async () => {
      await entrar(['SENALES_LEER'], {
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ liberable: true, liberacionDirecta: false })]),
        'GET /api/correo/ordenes': () => respuesta(200, [orden()]),
      })
      expect((await screen.findAllByText('497B4405AE', { selector: 'li dd' })).length).toBeGreaterThan(0)
      for (const nombre of ['Aprobar y liberar correo', 'Solicitar liberación', 'Aprobar', 'Rechazar']) {
        expect(screen.queryByRole('button', { name: nombre })).not.toBeInTheDocument()
      }
    })

    it('una solicitud propia no se aprueba a si misma: no se ofrece Aprobar y se explica; otra persona si la ve', async () => {
      const permisos = ['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR', 'CORREO_LIBERAR_APROBAR']
      const datos = (solicitante: string) => ({
        'GET /api/correo/retenidos': () => respuesta(200, [retenido({ ordenId: 'o-1', ordenTipo: 'LIBERAR', ordenEstado: 'SOLICITADA', liberable: true })]),
        'GET /api/correo/ordenes': () => respuesta(200, [orden({ solicitadaPor: solicitante })]),
      })
      const propia = await entrar(permisos, datos('u-1')) // u-1 es la persona de la sesion de prueba
      expect(await screen.findByText(/Usted pidió esta liberación: debe aprobarla otra persona/)).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Aprobar' })).not.toBeInTheDocument()
      propia.unmount()
      await entrar(permisos, datos('u-2'))
      expect(await screen.findByRole('button', { name: 'Aprobar' })).toBeInTheDocument()
    })
  })

})

describe('notificacion -> registro exacto (resaltado de fila)', () => {
  const ocho = Array.from({ length: 8 }, (_, i) => retenido({ senalId: `s-${i + 1}`, smtpQueueId: `COLA000${i + 1}` }))
  const rutas = { 'GET /api/correo/retenidos': () => respuesta(200, ocho), 'GET /api/correo/ordenes': () => respuesta(200, [orden({ id: 'o-9', senalId: 's-3' })]) }

  Element.prototype.scrollIntoView = vi.fn() // jsdom no lo implementa
  it('localiza el mensaje por identificador aunque este en la pagina 2, resalta SOLO esa fila y la retira a los ~2 s; repetir la navegacion la resalta de nuevo', async () => {
    const { router } = await entrar(['SENALES_LEER'], rutas)
    await screen.findAllByText('COLA0001', { selector: 'li dd' })
    expect(document.getElementById('retenido-s-7')).toBeNull() // esta en la pagina 2: no se ve todavia
    await router.navigate('/correo/retenidos?senal=s-7')
    const fila = await screen.findByText('COLA0007', { selector: 'li dd' }).then(() => document.getElementById('retenido-s-7')!)
    await vi.waitFor(() => expect(document.getElementById('retenido-s-7')).toHaveClass('fila-resaltada'))
    expect(document.querySelectorAll('.fila-resaltada')).toHaveLength(1)
    expect(fila).toBeTruthy()
    await vi.waitFor(() => expect(Element.prototype.scrollIntoView).toHaveBeenCalled()) // desplazamiento automatico hasta la fila
    await vi.waitFor(() => expect(document.querySelectorAll('.fila-resaltada')).toHaveLength(0), { timeout: 3500 }) // retirada automatica, sin temporizadores colgados
    await router.navigate('/correo/retenidos?senal=s-7')
    await vi.waitFor(() => expect(document.getElementById('retenido-s-7')).toHaveClass('fila-resaltada'))
  })

  it('una orden de liberacion se resalta en su lista; un identificador inexistente solo muestra un aviso y no resalta nada', async () => {
    const { router } = await entrar(['SENALES_LEER'], rutas)
    await screen.findAllByText('COLA0001', { selector: 'li dd' })
    await router.navigate('/correo/retenidos?orden=o-9')
    await vi.waitFor(() => expect(document.getElementById('orden-o-9')).toHaveClass('fila-resaltada'))
    await router.navigate('/correo/retenidos?senal=no-existe')
    expect(await screen.findByText(/ya no está disponible o no tiene acceso/)).toBeInTheDocument()
    await vi.waitFor(() => expect(document.querySelectorAll('.fila-resaltada')).toHaveLength(0), { timeout: 3500 })
  })
})

describe('IA 1 abstenida + politica de retener (S96)', () => {
  it('con V14 (DECIDIDA / INCIERTO / RETENER_LIBERABLE) la tarjeta tambien dice «Retenido por politica» y conserva Solicitar liberacion', async () => {
    await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido({ evaluacionVeredicto: 'RETENER_LIBERABLE', evaluacionCategoria: 'INCIERTO', liberable: true, evaluacionMotivos: ['ABSTENCION', 'POLITICA_RETENER'] })]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    expect(await screen.findByText(/coincide con una política de correo configurada por su organización/)).toBeInTheDocument()
    expect(screen.getAllByText('Retenido por política').length).toBeGreaterThan(0)
    expect(screen.queryByText(/El clasificador no tuvo certeza/)).toBeNull()
    expect(screen.getByRole('button', { name: 'Solicitar liberación' })).toBeInTheDocument() // los botones de liberacion no cambian
  })

  it('la tarjeta explica que la politica retiene aunque la IA no tuviera certeza (no «sin decision»)', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido({ evaluacionVeredicto: null, evaluacionCategoria: 'INCIERTO', liberable: true, evaluacionMotivos: ['ABSTENCION', 'POLITICA_RETENER'] })]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    expect(await screen.findByText(/coincide con una política de correo configurada por su organización/)).toBeInTheDocument()
    expect(screen.getAllByText('Retenido por política').length).toBeGreaterThan(0)
    expect(screen.queryByText(/no se entrega solo ni se considera/)).toBeNull()
    expect(screen.queryByText(/El clasificador no tuvo certeza/)).toBeNull() // la abstencion queda en Evaluacion automatica, no como causa principal
    expect(screen.queryByText(/Sin veredicto/)).toBeNull()
  })
})

describe('ordenes: paginacion de 7 desde el servidor y fecha a la derecha (S97)', () => {
  const doce = Array.from({ length: 12 }, (_, i) => orden({ id: `o-${i + 1}`, senalId: `s-${i + 1}`, smtpQueueId: `COLAORD${String(i + 1).padStart(2, '0')}`, solicitadaAt: `2026-12-07T20:${String(59 - i).padStart(2, '0')}:00Z` }))
  const rutas = { 'GET /api/correo/retenidos': () => respuesta(200, []), 'GET /api/correo/ordenes': () => respuesta(200, doce) }

  it('muestra 7 por pagina, el total y navega a la segunda; la hora sale en 12 h con AM/PM a la derecha', async () => {
    const { usuario, api } = await entrar(['SENALES_LEER'], rutas)
    expect(await screen.findByText('COLAORD01')).toBeInTheDocument()
    expect(screen.queryByText('COLAORD08')).toBeNull()
    expect(screen.getAllByText(/Mostrando 1–7 de 12/)).toHaveLength(2)
    expect(document.querySelectorAll('li time').length).toBe(7)
    expect(document.querySelector('li time')!.textContent).toBe('7 dic 2026, 04:59 PM')
    await usuario.click(screen.getAllByRole('button', { name: 'Siguiente' }).at(-1)!)
    expect(await screen.findByText('COLAORD08')).toBeInTheDocument()
    expect(screen.queryByText('COLAORD01')).toBeNull()
    expect(screen.getAllByText(/Mostrando 8–12 de 12/)).toHaveLength(2)
    expect(api.llamadas.some((l) => l.clave === 'GET /api/correo/ordenes/pagina' && l.url.searchParams.get('pagina') === '1')).toBe(true) // paginacion real, no recorte en React
  })

  it('una notificacion ?orden= lleva a la pagina que contiene la orden y la resalta', async () => {
    const { router } = await entrar(['SENALES_LEER'], rutas)
    await screen.findByText('COLAORD01')
    await router.navigate('/correo/retenidos?orden=o-10')
    expect(await screen.findByText('COLAORD10')).toBeInTheDocument()
    await vi.waitFor(() => expect(document.getElementById('orden-o-10')).toHaveClass('fila-resaltada'))
  })
})

describe('Sospecha de IA 1 en Correo retenido (S107.12)', () => {
  it('V15: DECIDIDA / INCIERTO / RETENER_LIBERABLE con IA1 PHISHING muestra «Sospecha de phishing» (no «Incierto») y conserva liberar', async () => {
    await entrar(['SENALES_LEER', 'CORREO_LIBERAR_SOLICITAR'], {
      'GET /api/correo/retenidos': () => respuesta(200, [retenido({ evaluacionVeredicto: 'RETENER_LIBERABLE', evaluacionCategoria: 'INCIERTO', liberable: true, evaluacionMotivos: ['IA1_PHISHING_PILOTO'], evaluacionClasificacionIa: 'PHISHING' })]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    expect(await screen.findByTestId('sospecha')).toHaveTextContent('Sospecha de phishing')
    expect(screen.queryByText('Incierto')).toBeNull()
    expect(screen.getByText(/retuvo de forma preventiva para revisión humana/)).toBeInTheDocument() // el motivo sigue visible
    expect(screen.getByRole('button', { name: 'Solicitar liberación' })).toBeInTheDocument()
  })

  it('SPAM y abstencion usan su propia etiqueta; un mensaje interno no verificable no se presenta como amenaza', async () => {
    await entrar(['SENALES_LEER'], {
      'GET /api/correo/retenidos': () => respuesta(200, [
        retenido({ senalId: 's-spam', smtpQueueId: 'SPAMSPAMSPAMSPAMSPAM', evaluacionVeredicto: 'RETENER_LIBERABLE', evaluacionCategoria: 'INCIERTO', liberable: true, evaluacionMotivos: ['IA1_SPAM_PILOTO'], evaluacionClasificacionIa: 'SPAM' }),
        retenido({ senalId: 's-abs', smtpQueueId: 'ABSABSABSABSABSABSAB', evaluacionVeredicto: null, evaluacionCategoria: 'INCIERTO', liberable: true, evaluacionMotivos: ['ABSTENCION'], evaluacionClasificacionIa: 'ABSTIENE' }),
        retenido({ senalId: 's-int', smtpQueueId: 'INTINTINTINTINTINTIN', evaluacionVeredicto: null, evaluacionCategoria: 'INCIERTO', liberable: false, evaluacionMotivos: ['INTERNO_NO_VERIFICABLE'], evaluacionClasificacionIa: null }),
      ]),
      'GET /api/correo/ordenes': () => respuesta(200, []),
    })
    const etiquetas = (await screen.findAllByTestId('sospecha')).map((x) => x.textContent?.trim())
    expect(etiquetas).toEqual(expect.arrayContaining(['Sospecha de correo no deseado', 'Clasificación no concluyente', 'Mensaje interno no verificable']))
    expect(etiquetas.join(' ')).not.toMatch(/confirmad/i)
  })
})
