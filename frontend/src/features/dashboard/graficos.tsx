import clsx from 'clsx'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { Punto } from './types'

/** Graficos propios en HTML/SVG (sin bibliotecas): el color nunca es la unica senal, cada grafico tiene titulo, valores visibles y una tabla equivalente para lectores de pantalla. */

export function Indicador({ titulo, valor, ayuda, tono }: { titulo: string; valor: number | string; ayuda?: string; tono?: 'ok' | 'warn' | 'danger' | 'accent' | 'violet' }) {
  const color = tono === 'ok' ? 'text-ok' : tono === 'warn' ? 'text-warn' : tono === 'danger' ? 'text-danger' : tono === 'accent' ? 'text-accent' : tono === 'violet' ? 'text-violet' : 'text-fg'
  return (
    <div className="rounded-lg border border-line bg-surface p-3" title={ayuda}>
      <p className="text-xs text-fg-muted">{titulo}</p>
      <p className={clsx('mt-1 text-2xl font-semibold tabular-nums', color)}>{valor}</p>
    </div>
  )
}

/**
 * Distribucion como barras horizontales con valor y porcentaje. `etiqueta` traduce cada clave; `colores` asigna una clase de fondo por clave.
 * `base` (opcional): denominador REAL del porcentaje cuando las filas son solo un subconjunto (p. ej. las reglas mas frecuentes sobre TODAS las alertas); sin `base`
 * el porcentaje es sobre la suma de las filas mostradas y la nota lo dice. Los nombres largos se parten en varias lineas (nunca se truncan); el valor no se parte.
 */
export function Distribucion({ titulo, datos, etiqueta, colores, base, nota }: { titulo: string; datos: Record<string, number>; etiqueta: (k: string) => string; colores?: Record<string, string>; base?: number; nota?: string }) {
  const { t } = useTranslation()
  const filas = Object.entries(datos)
  const sumaFilas = filas.reduce((s, [, v]) => s + v, 0)
  const total = base && base > 0 ? base : sumaFilas
  const max = Math.max(1, ...filas.map(([, v]) => v))
  const pct = (v: number) => (total ? Math.round((v / total) * 100) : 0)
  return (
    <figure className="space-y-2">
      <figcaption className="text-sm font-medium">{titulo}</figcaption>
      {filas.length === 0 ? <p className="text-sm text-fg-muted">{t('dash.noData')}</p> : (
        <ul className="space-y-1.5">
          {filas.map(([k, v]) => (
            <li key={k} className="text-sm" title={`${etiqueta(k)}: ${v} (${pct(v)} %)`}>
              <div className="flex items-start justify-between gap-3">
                <span className="min-w-0 break-words [overflow-wrap:anywhere]">{etiqueta(k)}</span>
                <span className="shrink-0 whitespace-nowrap tabular-nums text-fg-muted">{v} · {pct(v)} %</span>
              </div>
              <div className="mt-0.5 h-2 rounded bg-surface-2" aria-hidden>
                <div className={clsx('h-2 rounded', colores?.[k] ?? 'bg-brand')} style={{ width: `${Math.max(2, (v / max) * 100)}%` }} />
              </div>
            </li>
          ))}
        </ul>
      )}
      {nota && filas.length > 0 && <p className="text-xs text-fg-muted">{nota}</p>}
    </figure>
  )
}

export interface SerieDef { clave: 'a' | 'b' | 'c' | 'd'; nombre: string; trazo: string; punto: string }

/** Serie temporal con una linea por serie. Eje X: etiquetas inicial, media y final; eje Y: 0 y maximo. Sin datos en todo el periodo se dice, no se dibuja una linea plana. */
export function SerieLineas({ titulo, puntos, series, unidad }: { titulo: string; puntos: Punto[]; series: SerieDef[]; unidad: string }) {
  const { t } = useTranslation()
  const W = 560
  const H = 150
  const m = { l: 30, r: 8, t: 8, b: 20 }
  const max = Math.max(1, ...puntos.flatMap((p) => series.map((s) => p[s.clave])))
  const total = puntos.reduce((acc, p) => acc + series.reduce((a, s) => a + p[s.clave], 0), 0)
  const x = (i: number) => m.l + (puntos.length <= 1 ? 0 : (i / (puntos.length - 1)) * (W - m.l - m.r))
  const y = (v: number) => m.t + (1 - v / max) * (H - m.t - m.b)
  const marcas = puntos.length ? [0, Math.floor((puntos.length - 1) / 2), puntos.length - 1] : []
  const corto = (e: string) => (e.includes('T') ? e.slice(11) : e.slice(5))
  return (
    <figure className="space-y-2">
      <figcaption className="flex flex-wrap items-center justify-between gap-2 text-sm font-medium">
        <span>{titulo}</span>
        <span className="flex flex-wrap gap-3 text-xs font-normal text-fg-muted">
          {series.map((s) => <span key={s.clave} className="inline-flex items-center gap-1"><span className={clsx('inline-block size-2.5 rounded-full', s.punto)} aria-hidden />{s.nombre}</span>)}
        </span>
      </figcaption>
      {total === 0 ? <p className="text-sm text-fg-muted">{t('dash.noEvents')}</p> : (
        <svg viewBox={`0 0 ${W} ${H}`} className="h-auto w-full" role="img" aria-label={`${titulo}: ${series.map((s) => `${s.nombre} ${puntos.reduce((a, p) => a + p[s.clave], 0)}`).join(', ')}`}>
          <line x1={m.l} y1={y(0)} x2={W - m.r} y2={y(0)} className="stroke-line-strong" />
          <line x1={m.l} y1={y(max)} x2={W - m.r} y2={y(max)} className="stroke-line" strokeDasharray="3 3" />
          <text x={m.l - 4} y={y(max) + 4} textAnchor="end" className="fill-fg-muted text-[10px]">{max}</text>
          <text x={m.l - 4} y={y(0) + 4} textAnchor="end" className="fill-fg-muted text-[10px]">0</text>
          {marcas.map((i) => <text key={i} x={x(i)} y={H - 4} textAnchor={i === 0 ? 'start' : i === puntos.length - 1 ? 'end' : 'middle'} className="fill-fg-muted text-[10px]">{corto(puntos[i].etiqueta)}</text>)}
          {series.map((s) => (
            <polyline key={s.clave} fill="none" strokeWidth="2" strokeLinejoin="round" className={s.trazo} points={puntos.map((p, i) => `${x(i)},${y(p[s.clave])}`).join(' ')} />
          ))}
        </svg>
      )}
      <p className="text-xs text-fg-muted">{unidad}</p>
      <table className="sr-only">
        <caption>{titulo}</caption>
        <thead><tr><th>{t('dash.when')}</th>{series.map((s) => <th key={s.clave}>{s.nombre}</th>)}</tr></thead>
        <tbody>{puntos.map((p) => <tr key={p.etiqueta}><td>{p.etiqueta}</td>{series.map((s) => <td key={s.clave}>{p[s.clave]}</td>)}</tr>)}</tbody>
      </table>
    </figure>
  )
}

export function Tarjeta({ id, titulo, children, pie, className }: { id: string; titulo: string; children: ReactNode; pie?: ReactNode; className?: string }) {
  return (
    <section aria-labelledby={id} className={clsx('space-y-4 rounded-xl border border-line bg-surface p-4', className)}>
      <h2 id={id} className="font-semibold">{titulo}</h2>
      {children}
      {pie && <div className="text-xs text-fg-muted">{pie}</div>}
    </section>
  )
}

/** Variacion frente al periodo anterior (neutra: subir no siempre es malo). previo null = sin dato para comparar. */
export function Variacion({ actual, previo }: { actual: number; previo: number | null | undefined }) {
  const { t } = useTranslation()
  if (previo == null) return null
  if (previo === 0) return <span className="text-[11px] text-fg-muted">{actual === 0 ? t('dash.compare.same') : t('dash.compare.noBase')}</span>
  const pct = Math.round(((actual - previo) / previo) * 100)
  return <span className="text-[11px] tabular-nums text-fg-muted" title={t('dash.compare.tooltip', { previo })}>{pct > 0 ? '▲' : pct < 0 ? '▼' : '•'} {Math.abs(pct)} % {t('dash.compare.vs')}</span>
}

/** Indicador compacto de la franja superior: titulo pequeno, cifra grande y variacion opcional frente al periodo anterior. */
export function Kpi({ titulo, valor, tono, ayuda, previo }: { titulo: string; valor: number | string; tono?: 'ok' | 'warn' | 'danger' | 'accent' | 'violet'; ayuda?: string; previo?: number | null }) {
  const color = tono === 'ok' ? 'text-ok' : tono === 'warn' ? 'text-warn' : tono === 'danger' ? 'text-danger' : tono === 'accent' ? 'text-accent' : tono === 'violet' ? 'text-violet' : 'text-fg'
  return (
    <div className="min-w-0 rounded-lg border border-line bg-surface px-3 py-2" title={ayuda}>
      <p className="truncate text-xs text-fg-muted">{titulo}</p>
      <p className={clsx('text-xl font-semibold leading-tight tabular-nums', color)}>{valor}</p>
      {typeof valor === 'number' && <Variacion actual={valor} previo={previo} />}
    </div>
  )
}

const PALETA_DONUT = ['stroke-brand', 'stroke-accent', 'stroke-warn', 'stroke-danger', 'stroke-violet', 'stroke-ok', 'stroke-fg-muted']
const PUNTO_DONUT = ['bg-brand', 'bg-accent', 'bg-warn', 'bg-danger', 'bg-violet', 'bg-ok', 'bg-fg-muted']

/** Distribucion como donut con leyenda (cifra y porcentaje por clave). El color nunca es la unica senal: la leyenda trae los valores. Sin datos se dice, no se dibuja. */
export function Donut({ titulo, datos, etiqueta }: { titulo: string; datos: Record<string, number>; etiqueta: (k: string) => string }) {
  const { t } = useTranslation()
  const filas = Object.entries(datos).filter(([, v]) => v > 0)
  const total = filas.reduce((s, [, v]) => s + v, 0)
  const R0 = 38
  const C = 2 * Math.PI * R0
  let acumulado = 0
  return (
    <figure className="space-y-2">
      <figcaption className="text-sm font-medium">{titulo}</figcaption>
      {total === 0 ? <p className="text-sm text-fg-muted">{t('dash.noData')}</p> : (
        <div className="flex items-center gap-4">
          <div className="relative size-24 shrink-0">
          <svg viewBox="0 0 100 100" className="size-24 -rotate-90" role="img" aria-label={`${titulo}: ${filas.map(([k, v]) => `${etiqueta(k)} ${v}`).join(', ')}`}>
            <circle cx="50" cy="50" r={R0} fill="none" strokeWidth="14" className="stroke-surface-2" />
            {filas.map(([k, v], i) => {
              const largo = (v / total) * C
              const el = <circle key={k} cx="50" cy="50" r={R0} fill="none" strokeWidth="14" className={PALETA_DONUT[i % PALETA_DONUT.length]} strokeDasharray={`${largo} ${C - largo}`} strokeDashoffset={-acumulado}><title>{`${etiqueta(k)}: ${v} (${Math.round((v / total) * 100)} %)`}</title></circle>
              acumulado += largo
              return el
            })}
          </svg>
          <span className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center leading-tight"><span className="text-lg font-semibold tabular-nums">{total}</span><span className="text-[10px] text-fg-muted">{t('dash.chart.total')}</span></span>
          </div>
          <ul className="min-w-0 flex-1 space-y-1 text-sm">
            {filas.map(([k, v], i) => (
              <li key={k} className="flex items-start justify-between gap-2">
                <span className="flex min-w-0 items-start gap-1.5"><span className={clsx('mt-1.5 inline-block size-2.5 shrink-0 rounded-full', PUNTO_DONUT[i % PUNTO_DONUT.length])} aria-hidden /><span className="min-w-0 break-words [overflow-wrap:anywhere]">{etiqueta(k)}</span></span>
                <span className="shrink-0 whitespace-nowrap tabular-nums text-fg-muted">{v} · {Math.round((v / total) * 100)} %</span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </figure>
  )
}

export interface BarraDef { clave: 'a' | 'b' | 'c' | 'd'; nombre: string; relleno: string; punto: string }

/** Barras VERTICALES apiladas por cubo de tiempo (solo hasta ahora: el servidor no envia cubos futuros). Cada barra lleva tooltip con sus valores; el color nunca es la unica senal (leyenda y tabla equivalente). */
export function BarrasApiladas({ titulo, puntos, series, unidad }: { titulo: string; puntos: Punto[]; series: BarraDef[]; unidad: string }) {
  const { t } = useTranslation()
  const W = 560, H = 150, m = { l: 30, r: 8, t: 8, b: 20 }
  const totalDe = (p: Punto) => series.reduce((a, s) => a + p[s.clave], 0)
  const max = Math.max(1, ...puntos.map(totalDe))
  const total = puntos.reduce((a, p) => a + totalDe(p), 0)
  const ancho = (W - m.l - m.r) / Math.max(1, puntos.length)
  const alto = (v: number) => (v / max) * (H - m.t - m.b)
  const corto = (e: string) => (e.includes('T') ? e.slice(11) : e.slice(5))
  const marcas = [0, Math.floor((puntos.length - 1) / 2), puntos.length - 1].filter((i, k, a) => a.indexOf(i) === k && puntos[i])
  return (
    <figure className="space-y-2">
      <figcaption className="flex flex-wrap items-center justify-between gap-2 text-sm font-medium">
        <span>{titulo}</span>
        <span className="flex flex-wrap gap-3 text-xs font-normal text-fg-muted">
          {series.map((s) => <span key={s.clave} className="inline-flex items-center gap-1"><span className={clsx('inline-block size-2.5 rounded-sm', s.punto)} aria-hidden />{s.nombre}</span>)}
        </span>
      </figcaption>
      {total === 0 ? <p className="text-sm text-fg-muted">{t('dash.noEvents')}</p> : (
        <svg viewBox={`0 0 ${W} ${H}`} className="h-auto w-full" role="img" aria-label={`${titulo}: ${series.map((s) => `${s.nombre} ${puntos.reduce((a, p) => a + p[s.clave], 0)}`).join(', ')}`}>
          <line x1={m.l} y1={H - m.b} x2={W - m.r} y2={H - m.b} className="stroke-line-strong" />
          <text x={m.l - 4} y={m.t + 4} textAnchor="end" className="fill-fg-muted text-[10px]">{max}</text>
          <text x={m.l - 4} y={H - m.b + 4} textAnchor="end" className="fill-fg-muted text-[10px]">0</text>
          {puntos.map((p, i) => {
            let base = H - m.b
            return (
              <g key={p.etiqueta}>
                <title>{`${p.etiqueta}: ${series.map((s) => `${s.nombre} ${p[s.clave]}`).join(', ')}`}</title>
                {series.map((s) => {
                  const h = alto(p[s.clave])
                  base -= h
                  return h > 0 ? <rect key={s.clave} x={m.l + i * ancho + ancho * 0.12} y={base} width={ancho * 0.76} height={h} className={s.relleno} /> : null
                })}
              </g>
            )
          })}
          {marcas.map((i) => <text key={i} x={m.l + i * ancho + ancho / 2} y={H - 4} textAnchor={i === 0 ? 'start' : i === puntos.length - 1 ? 'end' : 'middle'} className="fill-fg-muted text-[10px]">{corto(puntos[i].etiqueta)}</text>)}
        </svg>
      )}
      <p className="text-xs text-fg-muted">{unidad}</p>
      <table className="sr-only">
        <caption>{titulo}</caption>
        <thead><tr><th>{t('dash.when')}</th>{series.map((s) => <th key={s.clave}>{s.nombre}</th>)}</tr></thead>
        <tbody>{puntos.map((p) => <tr key={p.etiqueta}><td>{p.etiqueta}</td>{series.map((s) => <td key={s.clave}>{p[s.clave]}</td>)}</tr>)}</tbody>
      </table>
    </figure>
  )
}
