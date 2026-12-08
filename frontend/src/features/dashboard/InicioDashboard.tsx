import { useQuery } from '@tanstack/react-query'
import clsx from 'clsx'
import { CircleCheck } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { NexoIcono } from '@/features/ia/components/NexoIcono'
import { preguntarANexo } from '@/features/ia/lib/preguntarNexo'
import { ApiError } from '@/shared/api/http'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { dashboardApi } from './api'
import { BarrasApiladas, Distribucion, Donut, Indicador, Kpi, SerieLineas, Tarjeta } from './graficos'
import type { Anterior, CodigoPeriodo, Correo, Incidentes, Pendiente, Resumen, Riesgos, Seccion, Wazuh } from './types'

const PERIODOS: CodigoPeriodo[] = ['HOY', 'SEMANA', 'MES', 'PERSONALIZADO']
const PREGUNTAS = ['mail', 'releases', 'incidents', 'attention', 'risks', 'wazuh'] as const
const COLOR_VEREDICTO: Record<string, string> = { ENTREGAR: 'bg-ok', RETENER_LIBERABLE: 'bg-warn', RETENER_NO_LIBERABLE: 'bg-danger', BLOQUEAR: 'bg-danger' }
const COLOR_NIVEL: Record<string, string> = { BAJO: 'bg-ok', MEDIO: 'bg-warn', ALTO: 'bg-danger', CRITICO: 'bg-danger', SIN_EVALUAR: 'bg-fg-muted' }

const ORIGENES = ['TODOS', 'CORREO', 'WAZUH', 'INCIDENTES', 'RIESGOS'] as const
type Origen = (typeof ORIGENES)[number]
const origenValido = (o: string | null): o is Origen => ORIGENES.includes(o as Origen)

const valido = (p: string | null): p is CodigoPeriodo => PERIODOS.includes(p as CodigoPeriodo)
const esFecha = (s: string | null): s is string => !!s && /^\d{4}-\d{2}-\d{2}$/.test(s)

/** Inicio: indicadores descriptivos de la organizacion de la sesion. Todo sale de GET /api/dashboard/resumen (agregados de PostgreSQL); las secciones sin permiso no se muestran. */
export default function InicioDashboard() {
  const { t } = useTranslation()
  const { perfil, tienePermiso } = useAuth()
  const [params, setParams] = useSearchParams()
  const periodo = valido(params.get('periodo')) ? (params.get('periodo') as CodigoPeriodo) : 'MES'
  const desde = esFecha(params.get('desde')) ? params.get('desde')! : undefined
  const hasta = esFecha(params.get('hasta')) ? params.get('hasta')! : undefined
  const origen: Origen = origenValido(params.get('origen')) ? (params.get('origen') as Origen) : 'TODOS'
  const [borrador, setBorrador] = useState({ desde: desde ?? '', hasta: hasta ?? '' })
  const listo = periodo !== 'PERSONALIZADO' || (!!desde && !!hasta)
  const q = useQuery({ queryKey: ['dashboard', periodo, desde, hasta], queryFn: () => dashboardApi.resumen(periodo, desde, hasta), enabled: listo, retry: false, refetchInterval: 60_000 })
  if (!perfil) return null
  const conOrigen = (o: Record<string, string>) => (origen === 'TODOS' ? o : { ...o, origen })
  const elegir = (p: CodigoPeriodo) => setParams(conOrigen(p === 'PERSONALIZADO' ? { periodo: p, ...(desde && hasta ? { desde, hasta } : {}) } : { periodo: p }))
  const elegirOrigen = (o: Origen) => { const base: Record<string, string> = { periodo }; if (desde && hasta && periodo === 'PERSONALIZADO') { base.desde = desde; base.hasta = hasta } setParams(o === 'TODOS' ? base : { ...base, origen: o }) }

  const periodoControles = (
      <section aria-labelledby="dash-periodo" className="flex flex-wrap items-end gap-3">
        <h2 id="dash-periodo" className="sr-only">{t('dash.period.label')}</h2>
        <div role="radiogroup" aria-label={t('dash.period.label')} className="inline-flex overflow-hidden rounded-lg border border-line-strong">
          {PERIODOS.map((p) => (
            <button key={p} type="button" role="radio" aria-checked={periodo === p} onClick={() => elegir(p)}
              className={clsx('h-9 px-3 text-sm font-medium', periodo === p ? 'bg-brand text-brand-fg' : 'bg-surface hover:bg-surface-2')}>{t(`dash.period.${p}`)}</button>
          ))}
        </div>
        {periodo === 'PERSONALIZADO' && (
          <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); if (borrador.desde && borrador.hasta) setParams(conOrigen({ periodo, desde: borrador.desde, hasta: borrador.hasta })) }}>
            <label className="text-sm">{t('dash.period.from')}<input type="date" value={borrador.desde} max={borrador.hasta || undefined} onChange={(e) => setBorrador((b) => ({ ...b, desde: e.target.value }))} className="mt-1 block h-9 rounded-lg border border-line-strong bg-surface px-2" /></label>
            <label className="text-sm">{t('dash.period.to')}<input type="date" value={borrador.hasta} min={borrador.desde || undefined} onChange={(e) => setBorrador((b) => ({ ...b, hasta: e.target.value }))} className="mt-1 block h-9 rounded-lg border border-line-strong bg-surface px-2" /></label>
            <Button type="submit" variante="secondary" disabled={!borrador.desde || !borrador.hasta}>{t('dash.period.apply')}</Button>
          </form>
        )}
        <div role="radiogroup" aria-label={t('dash.filter.label')} className="inline-flex flex-wrap overflow-hidden rounded-lg border border-line-strong">
          {ORIGENES.map((o) => (
            <button key={o} type="button" role="radio" aria-checked={origen === o} onClick={() => elegirOrigen(o)}
              className={clsx('h-9 px-3 text-sm font-medium', origen === o ? 'bg-brand text-brand-fg' : 'bg-surface hover:bg-surface-2')}>{t(`dash.filter.${o}`)}</button>
          ))}
        </div>
        {q.data && <p className="text-xs text-fg-muted">{t('dash.period.zone', { zona: q.data.periodo.zona })} · {t('dash.updated', { fecha: fechaHora(q.data.generadoAt) })}</p>}
      </section>
  )

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-x-6 gap-y-3">
        <div className="min-w-0">
          <h1 className="text-2xl font-semibold tracking-tight">{t('shell.welcome', { name: perfil.nombre })}</h1>
          <p className="mt-0.5 text-sm text-fg-muted">{t('dash.subtitle', { org: perfil.organizacion })}</p>
        </div>
        {periodoControles}
      </div>

      {tienePermiso('IA_USAR') && tienePermiso('INCIDENTES_LEER') && <SaludoNexo />}



      {!listo && <Alert tipo="info">{t('dash.period.pickDates')}</Alert>}
      {q.isPending && listo && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {q.isError && (
        <div className="space-y-3">
          <Alert tipo="error">{q.error instanceof ApiError && q.error.codigo === 'PERIODO_INVALIDO' ? q.error.message : t('dash.loadError')}</Alert>
          <Button variante="secondary" onClick={() => void q.refetch()} cargando={q.isFetching}>{t('common.retry')}</Button>
        </div>
      )}

      {q.data && (
        <>
          <FranjaKpi d={q.data} origen={origen} />
          {/* Secciones horizontales independientes y de ancho completo (S101): sin columnas laterales de alturas distintas, por eso no quedan huecos verticales. */}
          <div className="space-y-4">
            {(origen === 'TODOS' || origen === 'CORREO') && <SeccionCorreo s={q.data.correo} granularidad={q.data.periodo.granularidad} />}
            {origen === 'TODOS' && <Atencion items={q.data.atencion} />}
            {(origen === 'TODOS' || origen === 'INCIDENTES') && <SeccionIncidentes s={q.data.incidentes} granularidad={q.data.periodo.granularidad} />}
            {(origen === 'TODOS' || origen === 'WAZUH') && <SeccionWazuh s={q.data.wazuh} granularidad={q.data.periodo.granularidad} />}
            {(origen === 'TODOS' || origen === 'RIESGOS') && <SeccionRiesgos s={q.data.riesgos} />}
          </div>
          {[q.data.correo, q.data.incidentes, q.data.riesgos, q.data.wazuh].every((s) => s.estado === 'SIN_PERMISO') && <Alert tipo="info">{t('shell.noPermissions')}</Alert>}
        </>
      )}
    </div>
  )
}

/** Saludo y sugerencias deterministas: NO llama al modelo al cargar. Al elegir una, se abre Nexo y recien entonces se envia la pregunta. */
function SaludoNexo() {
  const { t } = useTranslation()
  return (
    <section aria-label="Nexo" className="flex flex-wrap items-center gap-x-4 gap-y-2 rounded-xl border border-line bg-surface px-4 py-2.5">
      <p className="flex items-center gap-2 text-sm font-semibold"><NexoIcono className="size-5 shrink-0 text-brand" />{t('dash.nexo.greeting')}</p>
      <ul className="flex flex-wrap gap-1.5">
        {PREGUNTAS.map((k) => (
          <li key={k}>
            <button type="button" onClick={() => preguntarANexo(t(`dash.nexo.q.${k}`))} className="inline-flex rounded-full border border-line-strong px-2.5 py-0.5 text-xs hover:bg-surface-2">{t(`dash.nexo.q.${k}`)}</button>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** Franja superior: los indicadores principales de cada seccion con permiso, en una fila compacta. Cada cifra aparece UNA vez (no se repite en su seccion). */
function FranjaKpi({ d, origen }: { d: Resumen; origen: Origen }) {
  const { t } = useTranslation()
  const ver = (o: Origen) => origen === 'TODOS' || origen === o
  const a: Anterior | undefined = d.anterior
  const c = ver('CORREO') ? d.correo.datos : null, i = ver('INCIDENTES') ? d.incidentes.datos : null, w = ver('WAZUH') ? d.wazuh.datos : null
  const kpis = [
    c && <Kpi key="rec" titulo={t('dash.mail.k.received')} valor={c.recibidos} previo={a?.correoRecibidos} ayuda={t('dash.mail.h.received')} />,
    c && <Kpi key="ret" titulo={t('dash.mail.k.heldNow')} valor={c.retenidosAhora} tono="warn" ayuda={t('dash.mail.h.heldNow')} />,
    i && <Kpi key="abi" titulo={t('dash.inc.k.openedPeriod')} valor={i.abiertosPeriodo} previo={a?.incidentesAbiertos} />,
    i && <Kpi key="abt" titulo={t('dash.inc.k.open')} valor={i.abiertos} />,
    i && <Kpi key="cri" titulo={t('dash.inc.k.critical')} valor={i.criticosAbiertos} tono="danger" />,
    w && <Kpi key="ale" titulo={t('dash.wazuh.k.alerts')} valor={w.alertasPeriodo} previo={a?.wazuhAlertas} />,
    w && <Kpi key="pen" titulo={t('dash.wazuh.k.pending')} valor={w.pendientesRevision} tono="warn" ayuda={t('dash.wazuh.h.pending')} />,
  ].filter(Boolean)
  if (kpis.length === 0) return null
  return <section aria-label={t('dash.kpiStrip')} className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-7">{kpis}</section>
}

function Atencion({ items, className }: { items: Pendiente[]; className?: string }) {
  const { t } = useTranslation()
  const pendientes = items.filter((i) => i.cantidad === null || i.cantidad > 0)
  const personales = pendientes.filter((i) => i.ambito === 'PERSONAL')
  const generales = pendientes.filter((i) => i.ambito !== 'PERSONAL')
  const fila = (i: Pendiente) => (
    <li key={i.codigo}>
      <Link to={i.ruta} className="flex items-center justify-between gap-3 rounded-lg border border-line px-3 py-2 text-sm hover:bg-surface-2">
        <span>{t(`dash.attention.item.${i.codigo}`)}</span>
        {i.cantidad === null ? <span className="text-xs text-fg-muted">{t('dash.attention.failed')}</span> : <span className="rounded-md bg-warn/15 px-2 py-0.5 font-semibold tabular-nums text-warn">{i.cantidad}</span>}
      </Link>
    </li>
  )
  return (
    <Tarjeta id="dash-atencion" titulo={t('dash.attention.title')} className={className}>
      {items.length === 0 ? <p className="text-sm text-fg-muted">{t('dash.attention.noneAvailable')}</p> : pendientes.length === 0 ? (
        <p className="flex items-center gap-2 text-sm text-ok"><CircleCheck className="size-4" aria-hidden />{t('dash.attention.allClear')}</p>
      ) : (
        <div className="space-y-4">
          {personales.length > 0 && <div><h3 className="mb-2 text-sm font-medium">{t('dash.attention.personal')}</h3><ul className="grid gap-2 sm:grid-cols-2 xl:grid-cols-4">{personales.map(fila)}</ul></div>}
          {generales.length > 0 && <div><h3 className="mb-2 text-sm font-medium">{t('dash.attention.org')}</h3><ul className="grid gap-2 sm:grid-cols-2 xl:grid-cols-4">{generales.map(fila)}</ul></div>}
        </div>
      )}
    </Tarjeta>
  )
}

function Estado({ s, titulo, id, children, className }: { s: Seccion<unknown>; titulo: string; id: string; children: React.ReactNode; className?: string }) {
  const { t } = useTranslation()
  if (s.estado === 'SIN_PERMISO') return null
  if (s.estado === 'ERROR') return <Tarjeta id={id} titulo={titulo} className={className}><Alert tipo="error">{t('dash.sectionError')}</Alert></Tarjeta>
  return <>{children}</>
}

function SeccionCorreo({ s, granularidad, className }: { s: Seccion<Correo>; granularidad: string; className?: string }) {
  const { t } = useTranslation()
  const c = s.datos
  return (
    <Estado s={s} titulo={t('dash.mail.title')} id="dash-correo" className={className}>
      {c && (
        <Tarjeta id="dash-correo" titulo={t('dash.mail.title')} pie={t('dash.mail.overlap')} className={className}>
          <div>
            <h3 className="mb-2 text-sm font-medium">{t('dash.mail.periodTitle')}</h3>
            <div className="grid grid-cols-2 gap-3 md:grid-cols-3 2xl:grid-cols-5">
              <Indicador titulo={t('dash.mail.k.direct')} valor={c.entregadosDirectos} tono="ok" ayuda={t('dash.mail.h.direct')} />
              <Indicador titulo={t('dash.mail.k.warned')} valor={c.advertencias} ayuda={t('dash.mail.h.warned')} />
              <Indicador titulo={t('dash.mail.k.held')} valor={c.retenciones} tono="warn" ayuda={t('dash.mail.h.held')} />
              <Indicador titulo={t('dash.mail.k.released')} valor={c.liberados} tono="accent" ayuda={t('dash.mail.h.released')} />
              <Indicador titulo={t('dash.mail.k.deliveredAfter')} valor={c.entregadosTrasLiberacion} tono="accent" ayuda={t('dash.mail.h.deliveredAfter')} />
              <Indicador titulo={t('dash.mail.k.blocked')} valor={c.bloqueados} tono="danger" ayuda={t('dash.mail.h.blocked')} />
              <Indicador titulo={t('dash.mail.k.notReleasable')} valor={c.noLiberables} tono="danger" ayuda={t('dash.mail.h.notReleasable')} />
              <Indicador titulo={t('dash.mail.k.uncertain')} valor={c.inciertos} tono="violet" ayuda={t('dash.mail.h.uncertain')} />
              <Indicador titulo={t('dash.mail.k.errors')} valor={c.errores} ayuda={t('dash.mail.h.errors')} />
            </div>
          </div>
          <div>
            <h3 className="mb-2 text-sm font-medium">{t('dash.mail.nowTitle')}</h3>
            <div className="grid grid-cols-2 gap-3 md:grid-cols-3">
              <Indicador titulo={t('dash.mail.k.pendingEval')} valor={c.pendientesEvaluacionAhora} tono="violet" ayuda={t('dash.mail.h.pendingEval')} />
            </div>
          </div>
          <SerieLineas titulo={t('dash.mail.series')} puntos={c.serie} unidad={t(granularidad === 'HORA' ? 'dash.perHour' : 'dash.perDay')}
            series={[
              { clave: 'a', nombre: t('dash.mail.k.received'), trazo: 'stroke-fg-muted', punto: 'bg-fg-muted' },
              { clave: 'b', nombre: t('dash.mail.k.held'), trazo: 'stroke-warn', punto: 'bg-warn' },
              { clave: 'c', nombre: t('dash.mail.k.released'), trazo: 'stroke-accent', punto: 'bg-accent' },
              { clave: 'd', nombre: t('dash.mail.k.blocked'), trazo: 'stroke-danger', punto: 'bg-danger' },
            ]} />
          <div className="grid gap-5 lg:grid-cols-2 xl:grid-cols-3">
            <Distribucion titulo={t('dash.mail.releaseFlow')} datos={{ LIBERADOS: c.liberados, ENTREGADOS_TRAS_LIBERACION: c.entregadosTrasLiberacion, ERRORES: c.errores }} etiqueta={(k) => t(`dash.mail.flow.${k}`)}
              colores={{ LIBERADOS: 'bg-accent', ENTREGADOS_TRAS_LIBERACION: 'bg-ok', ERRORES: 'bg-danger' }} />
            <Distribucion titulo={t('dash.mail.treatments')} datos={c.tratamientos} etiqueta={(k) => t(`mail.eval.verdicts.${k}`, { defaultValue: k })} colores={COLOR_VEREDICTO} />
            <Donut titulo={t('dash.mail.categories')} datos={c.categorias} etiqueta={(k) => t(`mail.eval.categories.${k}`, { defaultValue: k })} />
          </div>
        </Tarjeta>
      )}
    </Estado>
  )
}

function SeccionIncidentes({ s, granularidad, className }: { s: Seccion<Incidentes>; granularidad: string; className?: string }) {
  const { t } = useTranslation()
  const i = s.datos
  return (
    <Estado s={s} titulo={t('dash.inc.title')} id="dash-incidentes" className={className}>
      {i && (
        <Tarjeta id="dash-incidentes" titulo={t('dash.inc.title')} pie={t('dash.inc.snapshot')} className={className}>
          <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
            <Indicador titulo={t('dash.inc.k.openedPeriod')} valor={i.abiertosPeriodo} />
            <Indicador titulo={t('dash.inc.k.closedPeriod')} valor={i.cerradosPeriodo} tono="ok" />
            <Indicador titulo={t('dash.inc.k.unassigned')} valor={i.sinResponsable} tono="warn" />
            <Indicador titulo={t('dash.inc.k.mine')} valor={i.mios} tono="accent" />
          </div>
          <div className="grid gap-5 lg:grid-cols-2">
            <SerieLineas titulo={t('dash.inc.series')} puntos={i.serie} unidad={t(granularidad === 'HORA' ? 'dash.perHour' : 'dash.perDay')}
              series={[{ clave: 'a', nombre: t('dash.inc.k.openedPeriod'), trazo: 'stroke-warn', punto: 'bg-warn' }, { clave: 'b', nombre: t('dash.inc.k.closedPeriod'), trazo: 'stroke-ok', punto: 'bg-ok' }]} />
            <Donut titulo={t('dash.inc.byState')} datos={i.porEstado} etiqueta={(k) => t(`incidents.states.${k}`, { defaultValue: k })} />
          </div>
          <div className="grid gap-5 lg:grid-cols-3">
            <Distribucion titulo={t('dash.inc.byCriticality')} datos={i.porCriticidad} etiqueta={(k) => (k === 'SIN_EVALUAR' ? t('dash.inc.notRated') : t(`risk.levels.${k}`, { defaultValue: k }))} colores={COLOR_NIVEL} />
            <Distribucion titulo={t('dash.inc.byCategory')} datos={i.porCategoria} etiqueta={(k) => (k === 'SIN_CATEGORIA' ? t('dash.inc.noCategory') : k)} />
            <Distribucion titulo={t('dash.inc.byOrigin')} datos={i.porProcedencia} etiqueta={(k) => t(`dash.origin.${k}`, { defaultValue: k })} />
          </div>
          <div>
            <h3 className="mb-2 text-sm font-medium">{t('dash.inc.serious')}</h3>
            {i.graves.length === 0 ? <p className="text-sm text-fg-muted">{t('dash.inc.noSerious')}</p> : (
              <ul className="grid gap-2 lg:grid-cols-2">
                {i.graves.map((g) => (
                  <li key={g.id}>
                    <Link to={`/incidentes/${g.id}`} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-line px-3 py-2 text-sm hover:bg-surface-2">
                      <span className="min-w-0 truncate"><span className="font-mono text-xs">{g.codigo}</span> {g.titulo}</span>
                      <span className="text-xs text-fg-muted">{t(`risk.levels.${g.nivel}`, { defaultValue: g.nivel })} · {t(`incidents.states.${g.estado}`, { defaultValue: g.estado })}{g.sinResponsable ? ` · ${t('dash.inc.k.unassigned')}` : ''}</span>
                    </Link>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </Tarjeta>
      )}
    </Estado>
  )
}

function SeccionRiesgos({ s, className }: { s: Seccion<Riesgos>; className?: string }) {
  const { t } = useTranslation()
  const r = s.datos
  return (
    <Estado s={s} titulo={t('dash.risk.title')} id="dash-riesgos" className={className}>
      {r && (
        <Tarjeta id="dash-riesgos" titulo={t('dash.risk.title')} pie={t('dash.risk.note')} className={className}>
          <div>
            <h3 className="mb-2 text-sm font-medium">{t('dash.risk.incidentTitle')}</h3>
            <div className="grid grid-cols-2 gap-3 md:grid-cols-3">
              <Indicador titulo={t('dash.risk.k.unrated')} valor={r.sinEvaluar} tono="warn" ayuda={t('dash.risk.h.unrated')} />
              <Indicador titulo={t('dash.risk.k.ratedPeriod')} valor={r.evaluadosPeriodo} />
              <Distribucion titulo={t('dash.risk.byLevel')} datos={r.porNivel} etiqueta={(k) => t(`risk.levels.${k}`, { defaultValue: k })} colores={COLOR_NIVEL} />
            </div>
          </div>
          {/* La matriz 5x5 vive solo en el modulo Riesgos (decision 2026-12-04). */}
          <div>
            <h3 className="mb-2 text-sm font-medium">{t('dash.risk.registryTitle')}</h3>
            {!r.registro ? <p className="text-sm text-fg-muted">{t('dash.risk.registryUnavailable')}</p> : (
              <div className="space-y-4">
                <div className="grid grid-cols-2 gap-3 md:grid-cols-4 xl:grid-cols-8">
                  <Indicador titulo={t('dash.risk.k.approved')} valor={r.registro.aprobados} ayuda={t('dash.risk.h.approved')} />
                  <Indicador titulo={t('dash.risk.k.proposed')} valor={r.registro.propuestos} tono="warn" ayuda={t('dash.risk.h.proposed')} />
                  <Indicador titulo={t('dash.risk.k.withResidual')} valor={r.registro.conResidual} tono="ok" ayuda={t('dash.risk.h.withResidual')} />
                  <Indicador titulo={t('dash.risk.k.withTarget')} valor={r.registro.conObjetivo} ayuda={t('dash.risk.h.withTarget')} />
                  <Indicador titulo={t('dash.risk.k.controls')} valor={r.registro.controles} />
                  <Indicador titulo={t('dash.risk.k.verified')} valor={r.registro.controlesVerificados} tono="ok" ayuda={t('dash.risk.h.verified')} />
                  <Indicador titulo={t('dash.risk.k.plans')} valor={r.registro.planesPendientes} tono="warn" ayuda={t('dash.risk.h.plans')} />
                  <Indicador titulo={t('dash.risk.k.followUp')} valor={r.registro.necesitanSeguimiento} tono="danger" ayuda={t('dash.risk.h.followUp')} />
                </div>
                {r.registro.planesVencidos > 0 && <p className="text-sm text-danger">{t('dash.risk.overdue', { count: r.registro.planesVencidos })}</p>}
                <div className="grid gap-5 lg:grid-cols-2">
                  <Distribucion titulo={t('dash.risk.inherentByLevel')} datos={r.registro.inherentePorNivel} etiqueta={(k) => t(`risk.levels.${k}`, { defaultValue: k })} colores={COLOR_NIVEL} />
                  <Distribucion titulo={t('dash.risk.residualByLevel')} datos={r.registro.residualPorNivel} etiqueta={(k) => t(`risk.levels.${k}`, { defaultValue: k })} colores={COLOR_NIVEL} />
                </div>
              </div>
            )}
          </div>
        </Tarjeta>
      )}
    </Estado>
  )
}

function SeccionWazuh({ s, granularidad, className }: { s: Seccion<Wazuh>; granularidad: string; className?: string }) {
  const { t } = useTranslation()
  const w = s.datos
  return (
    <Estado s={s} titulo={t('dash.wazuh.title')} id="dash-wazuh" className={className}>
      {w && (
        <Tarjeta id="dash-wazuh" titulo={t('dash.wazuh.title')} pie={t('dash.wazuh.note')} className={className}>
          <div className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6">
            <Indicador titulo={t('dash.wazuh.k.agents')} valor={w.agentesTotal} />
            <Indicador titulo={t('dash.wazuh.k.lastSync')} valor={w.ultimaSincronizacion ? fechaHora(w.ultimaSincronizacion) : t('dash.wazuh.never')} />
            {w.porSospecha && <Indicador titulo={t('dash.wazuh.suspicion.INFORMATIVA')} valor={w.porSospecha.INFORMATIVA ?? 0} />}
            {w.porSospecha && <Indicador titulo={t('dash.wazuh.suspicion.SOSPECHOSA')} valor={w.porSospecha.SOSPECHOSA ?? 0} />}
            {w.porSospecha && <Indicador titulo={t('dash.wazuh.suspicion.ALTA')} valor={w.porSospecha.ALTA ?? 0} />}
            {w.porSospecha && <Indicador titulo={t('dash.wazuh.k.incidents')} valor={w.incidentesDerivados ?? 0} />}
          </div>
          {w.serieSospecha ? (
            <BarrasApiladas titulo={t('dash.wazuh.suspicionSeries')} puntos={w.serieSospecha} unidad={t(granularidad === 'HORA' ? 'dash.perHour' : 'dash.perDay')}
              series={[{ clave: 'a', nombre: t('dash.wazuh.suspicion.INFORMATIVA'), relleno: 'fill-fg-muted', punto: 'bg-fg-muted' }, { clave: 'b', nombre: t('dash.wazuh.suspicion.SOSPECHOSA'), relleno: 'fill-warn', punto: 'bg-warn' },
                { clave: 'c', nombre: t('dash.wazuh.suspicion.ALTA'), relleno: 'fill-danger', punto: 'bg-danger' }]} />
          ) : (
            <SerieLineas titulo={t('dash.wazuh.series')} puntos={w.serie} unidad={t(granularidad === 'HORA' ? 'dash.perHour' : 'dash.perDay')}
              series={[{ clave: 'a', nombre: t('dash.wazuh.k.alerts'), trazo: 'stroke-accent', punto: 'bg-accent' }]} />
          )}
          <div className="grid gap-5 lg:grid-cols-2 xl:grid-cols-3">
            {w.porSospecha && <Donut titulo={t('dash.wazuh.bySuspicion')} datos={w.porSospecha} etiqueta={(k) => t(`dash.wazuh.suspicion.${k}`, { defaultValue: k })} />}
            <Donut titulo={t('dash.wazuh.bySeverity')} datos={w.porSeveridad} etiqueta={(k) => (k === 'SIN_DATO' ? t('dash.noSeverity') : t('dash.wazuh.severityRange', { rango: k }))} />
            <Distribucion titulo={t('dash.wazuh.agentsTitle')} datos={w.agentes} etiqueta={(k) => k} />
          </div>
          {w.reglas && Object.keys(w.reglas).length > 0 && (
            <Distribucion titulo={t('dash.wazuh.topRules')} datos={w.reglas} etiqueta={(k) => k} base={w.alertasPeriodo}
              nota={t('dash.wazuh.rulesNote', { total: w.alertasPeriodo, mostradas: Object.values(w.reglas).reduce((a, b) => a + b, 0) })} />
          )}
        </Tarjeta>
      )}
    </Estado>
  )
}
