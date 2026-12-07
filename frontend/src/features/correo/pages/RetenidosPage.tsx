import { keepPreviousData } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { useLocation, useSearchParams } from 'react-router-dom'
import { useResaltado } from '@/shared/hooks/useResaltado'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { MotivoDialog } from '@/features/senales/components/MotivoDialog'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { correoApi } from '../api/correoApi'
import { RetenidoCard } from '../components/RetenidoCard'
import { VisorCorreoDialog } from '../components/VisorCorreoDialog'
import { faseAbierta, faseLiberacion, tonoDeFase } from '../lib/faseLiberacion'
import type { OrdenCorreo, RetenidoCorreo } from '../types'

type Accion = { tipo: 'liberar'; r: RetenidoCorreo } | { tipo: 'delegar'; r: RetenidoCorreo } | { tipo: 'aprobar' | 'rechazar' | 'cancelar'; o: OrdenCorreo }

/** Cinco mensajes por pagina; la lista completa sigue cargada (no se oculta ninguno). */
const POR_PAGINA = 5
/** Ordenes por pagina (paginacion REAL en el servidor; mas recientes primero). */
const POR_PAGINA_ORDENES = 7
const COLOR = { ok: 'text-ok', warn: 'text-warn', danger: 'text-danger', neutro: 'text-fg' } as const

/**
 * Correos retenidos y ordenes de liberacion o retencion (H-13). El estado es el del servidor y se refresca solo mientras algo siga pendiente:
 * «liberado de HOLD» (Postfix acepto postsuper) NO es «entregado» (evento status=sent del registro de Postfix). Los botones se ocultan sin
 * permiso, pero quien decide es el backend (403/409 se muestran tal cual). Sin tablas anchas: tarjetas que se ajustan al ancho disponible.
 */
export default function RetenidosPage() {
  const { t } = useTranslation()
  const { tienePermiso, perfil } = useAuth()
  const qc = useQueryClient()
  const [accion, setAccion] = useState<Accion | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const [ver, setVer] = useState<RetenidoCorreo | null>(null)
  const [pagina, setPagina] = useState(1)
  const [params, setParams] = useSearchParams()
  const loc = useLocation()
  const { id: resaltadoId, resaltar } = useResaltado(2000)
  const [noDisponible, setNoDisponible] = useState(false)
  const [paginaOrd, setPaginaOrd] = useState(0)
  const ordenes = useQuery({
    queryKey: ['correo', 'ordenes'], queryFn: () => correoApi.ordenes(),
    // 4 s con algo en curso (aprobar, ejecutar, entregar); 20 s en reposo para ver mensajes nuevos
    refetchInterval: (q) => (q.state.data?.some((o) => faseAbierta(faseLiberacion(o))) ? 4000 : 20000),
  })
  // Lista de ORDENES que se muestra: pagina del servidor (7). La consulta de arriba (hasta 100) solo sirve para asociar cada tarjeta con su orden y para el refresco.
  const ordenesPag = useQuery({
    queryKey: ['correo', 'ordenes-pagina', paginaOrd], queryFn: () => correoApi.ordenesPagina(paginaOrd, POR_PAGINA_ORDENES), placeholderData: keepPreviousData,
    refetchInterval: () => (ordenes.data?.some((o) => faseAbierta(faseLiberacion(o))) ? 4000 : 20000),
  })
  const retenidos = useQuery({
    queryKey: ['correo', 'retenidos'], queryFn: correoApi.retenidos,
    refetchInterval: () => (ordenes.data?.some((o) => faseAbierta(faseLiberacion(o))) ? 4000 : 20000),
  })
  const puedeSolicitar = tienePermiso('CORREO_LIBERAR_SOLICITAR') || tienePermiso('CORREO_LIBERAR_DIRECTO')
  const puedeAprobar = tienePermiso('CORREO_LIBERAR_APROBAR')
  const puedeRetener = tienePermiso('CORREO_RETENER')
  const puedeVerContenido = tienePermiso('SENALES_LEER_CONTENIDO')
  const puedeCancelar = (o: OrdenCorreo) =>
    ['SOLICITADA', 'APROBADA'].includes(o.estado) && (o.tipo === 'RETENER' ? puedeRetener : puedeSolicitar || puedeAprobar)
  const refrescar = () => void qc.invalidateQueries({ queryKey: ['correo'] })
  const lista = retenidos.data ?? []
  const totalPaginas = Math.max(1, Math.ceil(lista.length / POR_PAGINA))
  const pag = Math.min(pagina, totalPaginas)
  const desde = (pag - 1) * POR_PAGINA
  const visibles = lista.slice(desde, desde + POR_PAGINA)
  const fallo = retenidos.error ?? ordenes.error
  // Llegada desde una notificacion (?senal=<id> o ?orden=<id>): se localiza el registro por identificador (en la pagina que toque), se desplaza y se resalta la fila entera 2 s.
  // El parametro se consume (replace) para que una nueva pulsacion de la misma notificacion vuelva a disparar el efecto. Si ya no existe o no es visible para esta persona, solo un aviso.
  const idSenal = params.get('senal'), idOrden = params.get('orden')
  useEffect(() => {
    if (!idSenal && !idOrden) return
    if (!retenidos.data || !ordenes.data) return
    const datos = retenidos.data
    const f = window.setTimeout(() => { // fuera del cuerpo del efecto: sincroniza la URL con el estado de la pantalla
      let clave: string | null = null
      if (idSenal) {
        const i = datos.findIndex((r) => r.senalId === idSenal)
        if (i >= 0) { setPagina(Math.floor(i / POR_PAGINA) + 1); clave = `retenido-${idSenal}` }
      } else if (idOrden) { // la orden puede estar en cualquier pagina: el servidor devuelve la pagina que la contiene (una orden ajena o inexistente no se revela)
        void correoApi.ordenesPagina(0, POR_PAGINA_ORDENES, idOrden).then((r) => {
          const hay = r.contenido.some((o) => o.id === idOrden)
          if (hay) { setPaginaOrd(r.pagina); resaltar(`orden-${idOrden}`) }
          setNoDisponible(!hay)
        }).catch(() => setNoDisponible(true))
        setParams({}, { replace: true })
        return
      }
      setNoDisponible(clave === null)
      if (clave) resaltar(clave)
      setParams({}, { replace: true })
    }, 0)
    return () => window.clearTimeout(f)
  }, [loc.key, idSenal, idOrden, retenidos.data, ordenes.data]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    if (!resaltadoId) return
    const f = window.setTimeout(() => document.getElementById(resaltadoId)?.scrollIntoView?.({ block: 'center', behavior: window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' }), 60)
    return () => window.clearTimeout(f)
  }, [resaltadoId, pag])
  // El servidor decide si se puede liberar; la interfaz solo lo refleja y nunca ofrece una via alternativa.
  const noLiberable = (senalId: string) => retenidos.data?.find((r) => r.senalId === senalId)?.liberable === false
  const ordenDe = (r: RetenidoCorreo) => ordenes.data?.find((o) => o.id === r.ordenId) ?? null

  const confirmar = async (motivo: string) => {
    if (!accion) return
    let hecho: string = accion.tipo
    if (accion.tipo === 'liberar' || accion.tipo === 'delegar') {
      const o = await correoApi.liberar(accion.r.senalId, motivo, accion.tipo === 'delegar')
      hecho = o.aprobacion === 'DIRECTA' ? 'liberarDirecta' : accion.tipo
    } else if (accion.tipo === 'aprobar') await correoApi.aprobar(accion.o.id, motivo)
    else if (accion.tipo === 'cancelar') await correoApi.cancelar(accion.o.id, motivo)
    else await correoApi.rechazar(accion.o.id, motivo)
    setAviso(t(`mail.done.${hecho}`))
    refrescar()
  }

  const fase = (o: OrdenCorreo) => {
    const f = faseLiberacion(o)
    if (!f) return <span>{t(`mail.states.${o.estado}`)}</span>
    return (
      <span className={`block font-medium ${COLOR[tonoDeFase(f)]}`}>
        {t(`mail.flow.${f}`, { codigo: o.resultadoCodigo ?? '' })}
        {o.atascada && <span className="block text-xs font-normal text-warn">{t('mail.flow.stuck')}</span>}
        {o.aprobacion === 'DIRECTA' && <span className="block text-xs font-normal text-fg-muted">{t('mail.direct')}</span>}
      </span>
    )
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight">{t('mail.title')}<AyudaNexo tema="correoRetenido" /></h1>
          <p className="mt-1 text-fg-muted">{t('mail.subtitle')}</p>
        </div>
        <Button variante="secondary" onClick={refrescar} cargando={retenidos.isFetching || ordenes.isFetching}>{t('mail.refresh')}</Button>
      </div>
      {aviso && <Alert tipo="ok">{aviso}</Alert>}
      {noDisponible && <Alert tipo="info">{t('mail.highlightGone')}</Alert>}
      {fallo != null && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}

      <section aria-labelledby="rt-titulo" className="space-y-2">
        <h2 id="rt-titulo" className="text-lg font-semibold">{t('mail.held')}</h2>
        {retenidos.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
        {retenidos.data?.length === 0 && <p className="text-sm text-fg-muted">{t('mail.noHeld')}</p>}
        <ul className="grid gap-3">
          {visibles.map((r) => {
            const o = ordenDe(r)
            const yaPedida = r.ordenTipo === 'LIBERAR' && ['SOLICITADA', 'APROBADA', 'EN_PROCESO', 'EJECUTADA'].includes(r.ordenEstado ?? '')
            return (
              <RetenidoCard key={r.senalId} r={r} elementoId={`retenido-${r.senalId}`} resaltado={resaltadoId === `retenido-${r.senalId}`} orden={o} yaPedida={yaPedida} miId={perfil?.usuarioId}
                estadoSolicitud={o ? <>{fase(o)}{faseAbierta(faseLiberacion(o)) && <span className="block text-xs text-fg-muted">{t('mail.autoRefresh')}</span>}</> : null}
                puedeSolicitar={puedeSolicitar} puedeDelegar={tienePermiso('CORREO_LIBERAR_SOLICITAR')} tieneDirecto={tienePermiso('CORREO_LIBERAR_DIRECTO')} puedeAprobar={puedeAprobar} puedeVerContenido={puedeVerContenido}
                onLiberar={() => { setAviso(null); setAccion({ tipo: 'liberar', r }) }} onDelegar={() => { setAviso(null); setAccion({ tipo: 'delegar', r }) }} onVer={() => setVer(r)} />
            )
          })}
        </ul>
        {lista.length > POR_PAGINA && (
          <nav aria-label={t('mail.pager.range', { desde: desde + 1, hasta: Math.min(desde + POR_PAGINA, lista.length), total: lista.length })} className="flex flex-wrap items-center justify-between gap-2 text-sm">
            <span className="text-fg-muted">{t('mail.pager.range', { desde: desde + 1, hasta: Math.min(desde + POR_PAGINA, lista.length), total: lista.length })} · {t('mail.pager.page', { n: pag, total: totalPaginas })}</span>
            <span className="flex gap-2">
              <Button variante="secondary" className="h-8 px-2" disabled={pag <= 1} onClick={() => setPagina(pag - 1)}>{t('mail.pager.prev')}</Button>
              <Button variante="secondary" className="h-8 px-2" disabled={pag >= totalPaginas} onClick={() => setPagina(pag + 1)}>{t('mail.pager.next')}</Button>
            </span>
          </nav>
        )}
      </section>

      <section aria-labelledby="or-titulo" className="space-y-2">
        <h2 id="or-titulo" className="flex items-center gap-2 text-lg font-semibold">{t('mail.orders')}<AyudaNexo tema="liberaciones" /></h2>
        <p className="text-sm text-fg-muted">{t('mail.ordersHelp')}</p>
        {ordenesPag.data?.total === 0 && <p className="text-sm text-fg-muted">{t('mail.noOrders')}</p>}
        <ul className="space-y-2 text-sm">
          {ordenesPag.data?.contenido.map((o) => (
            <li key={o.id} id={`orden-${o.id}`} className={`flex flex-wrap items-start justify-between gap-2 rounded-lg border border-line px-3 py-2${resaltadoId === `orden-${o.id}` ? ' fila-resaltada' : ''}`}>
              <span className="min-w-0 flex-1 break-words">
                <span className="font-medium">{t(`mail.types.${o.tipo}`)}</span>{' · '}<span className="font-mono text-xs">{o.smtpQueueId}</span>{' · '}
                {fase(o)}
                <span className="block text-xs text-fg-muted">
                  {o.motivo}
                  {o.resultadoCodigo ? ` · ${t('mail.result', { codigo: o.resultadoCodigo })}` : ''}
                  {o.motivoDecision ? ` · ${o.motivoDecision}` : ''}
                </span>
              </span>
              <time dateTime={o.solicitadaAt} className="order-last ml-auto shrink-0 whitespace-nowrap text-right text-xs text-fg-muted sm:order-none" title={t('mail.requestedAt', { fecha: fechaHora(o.solicitadaAt, true) })}>{fechaHora(o.solicitadaAt)}</time>
              {puedeCancelar(o) && (
                <Button variante="danger" className="h-8 px-2" aria-label={t('mail.cancelOrderFor', { cola: o.smtpQueueId })}
                  onClick={() => { setAviso(null); setAccion({ tipo: 'cancelar', o }) }}>{t('mail.cancelOrder')}</Button>
              )}
              {puedeAprobar && o.tipo === 'LIBERAR' && o.estado === 'SOLICITADA' && !noLiberable(o.senalId) && o.solicitadaPor !== perfil?.usuarioId && (
                <span className="flex gap-2">
                  <Button className="h-8 px-2" onClick={() => { setAviso(null); setAccion({ tipo: 'aprobar', o }) }}>{t('mail.approve')}</Button>
                  <Button variante="danger" className="h-8 px-2" onClick={() => { setAviso(null); setAccion({ tipo: 'rechazar', o }) }}>{t('mail.reject')}</Button>
                </span>
              )}
            </li>
          ))}
        </ul>
        {ordenesPag.data && ordenesPag.data.total > POR_PAGINA_ORDENES && (() => {
          const total = ordenesPag.data.total, paginas = Math.max(1, Math.ceil(total / POR_PAGINA_ORDENES)), actual = Math.min(ordenesPag.data.pagina, paginas - 1)
          const desdeO = actual * POR_PAGINA_ORDENES + 1, hastaO = Math.min(total, desdeO + POR_PAGINA_ORDENES - 1)
          return (
            <nav aria-label={t('mail.ordersPager', { desde: desdeO, hasta: hastaO, total })} className="flex flex-wrap items-center justify-between gap-2 text-sm">
              <span className="text-fg-muted">{t('mail.pager.range', { desde: desdeO, hasta: hastaO, total })} · {t('mail.pager.page', { n: actual + 1, total: paginas })}</span>
              <span className="flex gap-2">
                <Button variante="secondary" className="h-8 px-2" disabled={actual <= 0} onClick={() => setPaginaOrd(actual - 1)}>{t('mail.pager.prev')}</Button>
                <Button variante="secondary" className="h-8 px-2" disabled={actual >= paginas - 1} onClick={() => setPaginaOrd(actual + 1)}>{t('mail.pager.next')}</Button>
              </span>
            </nav>
          )
        })()}
      </section>

      {accion && (
        <MotivoDialog titulo={t(`mail.dialog.${accion.tipo}`)} etiqueta={t('mail.reason')} obligatorio={accion.tipo !== 'aprobar'}
          confirmar={t('mail.confirm')} onConfirmar={confirmar} alCerrar={() => setAccion(null)}>
          {accion.tipo === 'delegar' && <Alert tipo="info">{t('mail.delegateWarning', { cola: accion.r.smtpQueueId })}</Alert>}
          {accion.tipo === 'liberar' && <Alert tipo="info">{t(accion.r.liberacionDirecta ? 'mail.releaseWarningDirect' : 'mail.releaseWarning', { cola: accion.r.smtpQueueId })}</Alert>}
        </MotivoDialog>
      )}
      {ver && <VisorCorreoDialog retenido={ver} alCerrar={() => setVer(null)} />}
    </div>
  )
}
