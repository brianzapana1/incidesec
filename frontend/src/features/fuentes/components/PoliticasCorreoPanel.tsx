import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus, FlaskConical } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { ListaPaginada } from '@/shared/ui/ListaPaginada'
import { fuentesApi } from '../api/fuentesApi'
import { AyudaCampo } from './AyudaCampo'
import type { CandidataSimulacion, Fuente, PoliticaCorreo } from '../types'
import { AsistentePolitica } from './AsistentePolitica'
import { Interruptor } from './Interruptor'
import { Modal } from './Modal'
import { Conflictos, ProbarRegla } from './SimuladorPoliticas'

type Cambio = { p: PoliticaCorreo; tipo: 'activar' | 'desactivar' | 'publicar' }
const AUTENTICACION = ['spf', 'dkim', 'dmarc'] as const
const POR_PAGINA_POLITICAS = 5
const ordenar = (a: PoliticaCorreo, b: PoliticaCorreo) => a.prioridad - b.prioridad || (a.codigo < b.codigo ? -1 : a.codigo > b.codigo ? 1 : 0)

/** Codigo que el gateway informo al fallar un despliegue (p. ej. CARGA_DISTINTA, FALLO:rspamadm configtest) en lenguaje comprensible. */
function ErrorGateway({ fuenteId, p }: { fuenteId: string; p: PoliticaCorreo }) {
  const { t, i18n } = useTranslation()
  const q = useQuery({ queryKey: ['fuentes', fuenteId, 'politicas', p.id, 'ultimo-error'], queryFn: () => fuentesApi.desplieguesPolitica(fuenteId, p.id), retry: false })
  const d = q.data?.filter((x) => x.estado === 'FALLIDO').sort((a, b) => b.solicitadaAt.localeCompare(a.solicitadaAt))[0]
  if (!d?.error) return null
  const [base, ...resto] = d.error.split(':')
  const detalle = resto.join(':').trim()
  const clave = `sources.protect.gwError.${base}`
  const texto = i18n.exists(clave) ? t(clave, { cmd: detalle }) : t('sources.protect.gwError.other', { codigo: d.error })
  return (
    <div role="alert" className="rounded-lg border border-danger/40 bg-danger-bg px-3 py-2 text-xs text-danger">
      <p className="font-medium">{t('sources.protect.gwError.title')}: <span className="font-mono">{d.error}</span> · {t('sources.policies.version', { version: d.version })}</p>
      <p>{texto}</p>
      <p className="text-fg-muted">{t('sources.protect.gwError.retryHint')}</p>
    </div>
  )
}

function Tarjeta({ titulo, valor, detalle, ayuda }: { titulo: string; valor: string; detalle?: string; ayuda?: React.ReactNode }) {
  return (
    <div className="rounded-lg border border-line px-3 py-2">
      <p className="flex items-center gap-2 text-xs text-fg-muted">{titulo}{ayuda}</p>
      <p className="text-lg font-semibold">{valor}</p>
      {detalle && <p className="text-xs text-fg-muted">{detalle}</p>}
    </div>
  )
}

/**
 * «Proteccion del correo» de una fuente CORREO. Todo sale del servidor: estado de la politica, sincronizacion, version que el gateway aplica de verdad.
 * El interruptor NO publica por si solo: abre una confirmacion y solo entonces llama a publicar o desactivar. Una politica figura como aplicada
 * unicamente si el gateway lo confirmo. Borradores: CORREO_POLITICAS_GESTIONAR; publicar y desactivar: CORREO_POLITICAS_PUBLICAR (el servidor lo exige).
 */
export function PoliticasCorreoPanel({ fuente, puedeGestionar, puedePublicar }: { fuente: Fuente; puedeGestionar: boolean; puedePublicar: boolean }) {
  const { t } = useTranslation()
  const qc = useQueryClient()
  const clave = ['fuentes', fuente.id, 'politicas']
  // mientras alguna politica espera al gateway se relee sola: el cambio a Aplicada o Error aparece sin recargar
  const politicas = useQuery({ queryKey: clave, queryFn: () => fuentesApi.politicas(fuente.id), retry: false,
    refetchInterval: (q) => (q.state.data?.some((p) => p.estado === 'PENDIENTE') ? 5000 : false) })
  const [asistente, setAsistente] = useState<{ editar?: PoliticaCorreo; duplicar?: PoliticaCorreo } | null>(null)
  const [probar, setProbar] = useState<{ candidata?: CandidataSimulacion } | null>(null)
  const [cambio, setCambio] = useState<Cambio | null>(null)
  const [historial, setHistorial] = useState<string | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const [paginaPol, setPaginaPol] = useState(0) // solo presentacion: el motor y el gateway aplican TODAS las politicas vigentes
  const despliegues = useQuery({ queryKey: [...clave, historial], queryFn: () => fuentesApi.desplieguesPolitica(fuente.id, historial!), enabled: historial != null })
  const refrescar = () => void qc.invalidateQueries({ queryKey: clave })
  const aplicar = useMutation({
    mutationFn: (c: Cambio) => (c.tipo === 'desactivar' ? fuentesApi.desactivarPolitica(fuente.id, c.p.id) : fuentesApi.publicarPolitica(fuente.id, c.p.id)),
    onSuccess: (_, c) => { setAviso(t(c.tipo === 'desactivar' ? 'sources.policies.deactivated' : 'sources.policies.published')); refrescar() },
    onSettled: () => setCambio(null),
  })
  const lista = [...(politicas.data ?? [])].sort(ordenar)
  const activas = lista.filter((p) => p.activaDeseada && p.estado !== 'INACTIVA')
  const aplicadas = activas.filter((p) => p.sincronizacion === 'SINCRONIZADA')
  const conError = lista.filter((p) => p.estado === 'ERROR' || p.sincronizacion === 'ERROR')
  const ultima = lista.map((p) => p.aplicadaConfirmadaAt).filter((x): x is string => !!x).sort().at(-1)
  const fallo = aplicar.error ?? politicas.error

  const resumen = (p: PoliticaCorreo): string[] => {
    const c = p.condiciones
    return [
      c.remitentes && t('sources.protect.criteria.senders', { v: c.remitentes.join(', ') }),
      c.sospechaIa && t('sources.protect.criteria.ia', { v: c.sospechaIa.map((n) => t(`sources.protect.ia.levelName.${n}`)).join(', ') }),
      c.dominiosDestino && t('sources.protect.criteria.recipients', { v: c.dominiosDestino.join(', ') }),
      c.simbolos && t('sources.protect.criteria.symbols', { v: c.simbolos.join(', ') }),
      c.puntuacionMinima != null && t('sources.protect.criteria.score', { v: c.puntuacionMinima }),
      ...AUTENTICACION.map((k) => c[k] && t(`sources.protect.criteria.${k}`, { v: c[k]!.join(', ') })),
      c.adjuntosSha256 && t('sources.protect.criteria.attachments', { n: c.adjuntosSha256.length }),
    ].filter((x): x is string => typeof x === 'string')
  }
  const cerrarMenu = (e: { currentTarget: HTMLElement }) => e.currentTarget.closest('details')?.removeAttribute('open')

  return (
    <div className="space-y-4">
      <p className="text-sm text-fg-muted">{t('sources.policies.help')}</p>
      {fallo != null && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}
      {aviso && <Alert tipo="ok">{aviso}</Alert>}
      {politicas.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}

      {politicas.data && (
        <section aria-label={t('sources.protect.summary.title')} className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
          <Tarjeta titulo={t('sources.protect.summary.source')} valor={t(fuente.activa ? 'sources.protect.summary.sourceActive' : 'sources.protect.summary.sourceInactive')}
            detalle={t('sources.protect.summary.sourceHelp')} />
          <Tarjeta titulo={t('sources.protect.summary.policies')} valor={String(lista.length)} detalle={t('sources.protect.summary.policiesDetail', { activas: activas.length, inactivas: lista.length - activas.length })} />
          <Tarjeta titulo={t('sources.protect.summary.applied')} valor={`${aplicadas.length}/${activas.length}`} detalle={t('sources.protect.summary.appliedDetail')} ayuda={<AyudaCampo campo="sincronizacion" />} />
          <Tarjeta titulo={t('sources.protect.summary.lastConfirm')} valor={ultima ? fechaHora(ultima) : t('sources.protect.summary.none')} />
        </section>
      )}
      {conError.length > 0 && <Alert tipo="error">{t('sources.protect.summary.errors', { count: conError.length })}</Alert>}

      <div className="flex flex-wrap justify-end gap-2">
        {puedeGestionar && (
          <>
            <Button type="button" variante="secondary" onClick={() => setProbar({})}><FlaskConical className="size-4" aria-hidden />{t('sources.protect.test.open')}</Button>
            <Button type="button" onClick={() => { setAviso(null); setAsistente({}) }}><Plus className="size-4" aria-hidden />{t('sources.protect.create')}</Button>
          </>
        )}
      </div>

      {politicas.data?.length === 0 && <p className="rounded-xl border border-dashed border-line py-8 text-center text-sm text-fg-muted">{t('sources.protect.empty')}</p>}
      <Conflictos fuenteId={fuente.id} clave={clave} politicas={lista} />
      {lista.length > 1 && <p className="text-xs text-fg-muted">{t('sources.protect.orderHelp')}</p>}

      <ListaPaginada total={lista.length} pagina={paginaPol} porPagina={POR_PAGINA_POLITICAS} onPagina={setPaginaPol} remPorElemento={7} etiqueta={t('sources.protect.title', { defaultValue: 'Politicas' })}>
      <ul className="space-y-2">
        {lista.slice(Math.min(paginaPol, Math.max(0, Math.ceil(lista.length / POR_PAGINA_POLITICAS) - 1)) * POR_PAGINA_POLITICAS).slice(0, POR_PAGINA_POLITICAS).map((p, k) => {
          const i = Math.min(paginaPol, Math.max(0, Math.ceil(lista.length / POR_PAGINA_POLITICAS) - 1)) * POR_PAGINA_POLITICAS + k // posicion GLOBAL por prioridad
          const pendiente = p.estado === 'PENDIENTE'
          const sinPublicar = p.estado === 'BORRADOR' && p.versionVigente != null
          const criterios = resumen(p)
          return (
            <li key={p.id} className="space-y-2 rounded-lg border border-line px-3 py-3 text-sm">
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div className="min-w-0 space-y-1">
                  <p>
                    <span className="mr-2 rounded bg-surface-2 px-1.5 py-0.5 text-xs text-fg-muted">{t('sources.protect.order', { n: i + 1 })}</span>
                    <span className="font-semibold">{p.nombre}</span>{' · '}<span className="font-medium">{t(`sources.protect.actionName.${p.accion}`)}</span>
                  </p>
                  <ul className="list-disc pl-5 text-fg-muted">{criterios.map((c) => <li key={c}>{c}</li>)}</ul>
                  <p className="text-xs text-fg-muted">
                    {t(`sources.policies.states.${p.estado}`)}{' · '}
                    <span className={p.sincronizacion === 'SINCRONIZADA' ? 'font-medium text-ok' : p.sincronizacion === 'DESINCRONIZADA' || p.sincronizacion === 'ERROR' || !p.sincronizacion ? 'font-medium text-danger' : ''}>{t(`sources.policies.sync.${p.sincronizacion ?? 'DESCONOCIDA'}`)}</span>{' · '}
                    {t('sources.policies.version', { version: p.version })}{' · '}
                    {p.versionVigente != null ? t('sources.policies.inGateway', { version: p.versionVigente }) : t('sources.policies.notInGateway')}
                    {p.aplicadaConfirmadaAt ? ` · ${t('sources.protect.confirmedAt', { fecha: fechaHora(p.aplicadaConfirmadaAt) })}` : ''}
                  </p>
                  {sinPublicar && <p className="text-xs font-medium text-warn">{t('sources.protect.pendingChanges')}</p>}
                  {(p.estado === 'ERROR' || p.sincronizacion === 'ERROR') && <ErrorGateway fuenteId={fuente.id} p={p} />}
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {puedePublicar ? (
                    <Interruptor marcado={p.activaDeseada && p.estado !== 'INACTIVA'} etiqueta={`${t('sources.protect.switchLabel')}: ${p.nombre}`} disabled={pendiente || aplicar.isPending}
                      texto={t(p.activaDeseada && p.estado !== 'INACTIVA' ? 'sources.protect.on' : 'sources.protect.off')}
                      alCambiar={() => { setAviso(null); aplicar.reset(); setCambio({ p, tipo: p.activaDeseada && p.estado !== 'INACTIVA' ? 'desactivar' : 'activar' }) }} />
                  ) : <span className="text-xs text-fg-muted">{t(p.activaDeseada && p.estado !== 'INACTIVA' ? 'sources.protect.on' : 'sources.protect.off')}</span>}
                  {puedePublicar && (sinPublicar || p.estado === 'ERROR') && (
                    <Button type="button" className="h-8 px-2" disabled={pendiente || aplicar.isPending}
                      onClick={() => { setAviso(null); aplicar.reset(); setCambio({ p, tipo: 'publicar' }) }}>
                      {t(p.estado === 'ERROR' ? 'sources.protect.retry' : 'sources.protect.publishChanges')}
                    </Button>
                  )}
                  {puedeGestionar && (
                    <Button type="button" variante="secondary" className="h-8 px-2" disabled={pendiente} title={pendiente ? t('sources.protect.lockedPending') : undefined}
                      aria-label={`${t('sources.policies.edit')}: ${p.nombre}`} onClick={() => { setAviso(null); setAsistente({ editar: p }) }}>{t('sources.policies.edit')}</Button>
                  )}
                  <details className="relative">
                    <summary className="flex h-8 cursor-pointer list-none items-center rounded-lg border border-line px-2 text-sm font-semibold hover:bg-surface-2" aria-label={`${t('sources.protect.more')}: ${p.nombre}`}>
                      {t('sources.protect.more')}
                    </summary>
                    <div className="absolute right-0 z-10 mt-1 flex min-w-40 flex-col gap-1 rounded-lg border border-line bg-surface p-1 shadow-lg">
                      {puedeGestionar && (
                        <Button type="button" variante="ghost" className="h-8 justify-start px-2" aria-label={`${t('sources.protect.duplicate')}: ${p.nombre}`}
                          onClick={(e) => { cerrarMenu(e); setAviso(null); setAsistente({ duplicar: p }) }}>{t('sources.protect.duplicate')}</Button>
                      )}
                      <Button type="button" variante="ghost" className="h-8 justify-start px-2" aria-label={`${t('sources.policies.history')}: ${p.nombre}`}
                        onClick={(e) => { cerrarMenu(e); setHistorial(historial === p.id ? null : p.id) }}>{t('sources.policies.history')}</Button>
                    </div>
                  </details>
                </div>
              </div>
              {historial === p.id && (
                <ul className="space-y-1 border-t border-line pt-2 text-xs text-fg-muted">
                  {despliegues.data?.length === 0 && <li>{t('sources.policies.noHistory')}</li>}
                  {despliegues.data?.map((d) => (
                    <li key={d.id}>
                      {t(`sources.policies.deployment.${d.tipo}`)}{' · '}{t('sources.policies.version', { version: d.version })}{' · '}
                      {t(`sources.policies.deployment.${d.estado}`)}{' · '}{fechaHora(d.solicitadaAt)}{d.error ? ` · ${d.error}` : ''}
                    </li>
                  ))}
                </ul>
              )}
            </li>
          )
        })}
      </ul>
      </ListaPaginada>

      {cambio && (
        <Modal titulo={t(`sources.protect.confirm.${{ activar: 'activate', desactivar: 'deactivate', publicar: 'publish' }[cambio.tipo]}Title`, { nombre: cambio.p.nombre })} ocupado={aplicar.isPending} alCerrar={() => setCambio(null)}>
          <p className="text-sm">{t(cambio.tipo === 'desactivar' ? 'sources.protect.confirm.deactivate' : 'sources.protect.confirm.activate', { nombre: cambio.p.nombre })}</p>
          {cambio.tipo !== 'desactivar' && <p className="text-sm text-fg-muted">{t(`sources.protect.effect.${cambio.p.accion}`)}</p>}
          <div className="flex justify-end gap-2">
            <Button type="button" variante="secondary" disabled={aplicar.isPending} onClick={() => setCambio(null)}>{t('sources.gw.cancel')}</Button>
            <Button type="button" variante={cambio.tipo === 'desactivar' ? 'danger' : 'primary'} cargando={aplicar.isPending} onClick={() => aplicar.mutate(cambio)}>{t('sources.gw.confirm')}</Button>
          </div>
        </Modal>
      )}
      {asistente && (
        <AsistentePolitica fuente={fuente} politicas={lista} editar={asistente.editar} duplicar={asistente.duplicar} puedePublicar={puedePublicar}
          alProbar={(candidata) => setProbar({ candidata })} alCerrar={() => setAsistente(null)} alGuardar={(m) => { setAviso(m); refrescar() }} />
      )}
      {probar && <ProbarRegla fuente={fuente} politicas={lista} candidata={probar.candidata} alCerrar={() => setProbar(null)} />}
    </div>
  )
}
