import clsx from 'clsx'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { Celda, Punto } from './types'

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

/** Distribucion como barras horizontales con valor y porcentaje. `etiqueta` traduce cada clave; `colores` asigna una clase de fondo por clave. */
export function Distribucion({ titulo, datos, etiqueta, colores }: { titulo: string; datos: Record<string, number>; etiqueta: (k: string) => string; colores?: Record<string, string> }) {
  const { t } = useTranslation()
  const filas = Object.entries(datos)
  const total = filas.reduce((s, [, v]) => s + v, 0)
  const max = Math.max(1, ...filas.map(([, v]) => v))
  return (
    <figure className="space-y-2">
      <figcaption className="text-sm font-medium">{titulo}</figcaption>
      {filas.length === 0 ? <p className="text-sm text-fg-muted">{t('dash.noData')}</p> : (
        <ul className="space-y-1.5">
          {filas.map(([k, v]) => (
            <li key={k} className="text-sm">
              <div className="flex items-baseline justify-between gap-3">
                <span className="min-w-0 truncate">{etiqueta(k)}</span>
                <span className="tabular-nums text-fg-muted">{v} · {total ? Math.round((v / total) * 100) : 0} %</span>
              </div>
              <div className="mt-0.5 h-2 rounded bg-surface-2" aria-hidden>
                <div className={clsx('h-2 rounded', colores?.[k] ?? 'bg-brand')} style={{ width: `${Math.max(2, (v / max) * 100)}%` }} />
              </div>
            </li>
          ))}
        </ul>
      )}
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

/** Mapa de calor 5x5 con la cantidad de incidentes en cada (probabilidad, impacto); la celda dice el numero y el nivel con texto. */
export function MapaCalor({ celdas, etiquetaNivel }: { celdas: Celda[]; etiquetaNivel: (n: string) => string }) {
  const { t } = useTranslation()
  const E = [1, 2, 3, 4, 5]
  const fondo: Record<string, string> = { BAJO: 'bg-ok/15', MEDIO: 'bg-warn/15', ALTO: 'bg-danger/15', CRITICO: 'bg-danger/35' }
  const celda = (p: number, i: number) => celdas.find((c) => c.probabilidad === p && c.impacto === i)
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[22rem] border-collapse text-center text-xs">
        <caption className="pb-1 text-left text-sm font-medium">{t('dash.heat.title')}</caption>
        <thead>
          <tr><th scope="col" className="p-1 text-left font-medium text-fg-muted">{t('risk.matrix.corner')}</th>{E.map((i) => <th key={i} scope="col" className="p-1 font-medium">{i}</th>)}</tr>
        </thead>
        <tbody>
          {[...E].reverse().map((p) => (
            <tr key={p}>
              <th scope="row" className="p-1 text-left font-medium">{p}</th>
              {E.map((i) => {
                const c = celda(p, i)
                return (
                  <td key={i} className={clsx('h-10 border border-line p-1', c ? fondo[c.nivel] ?? 'bg-surface-2' : 'bg-surface')} title={c ? `${etiquetaNivel(c.nivel)}: ${c.cantidad}` : undefined}>
                    {c ? <><span className="font-semibold tabular-nums">{c.cantidad}</span><span className="block text-[10px] text-fg-muted">{etiquetaNivel(c.nivel)}</span></> : ''}
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export function Tarjeta({ id, titulo, children, pie }: { id: string; titulo: string; children: ReactNode; pie?: ReactNode }) {
  return (
    <section aria-labelledby={id} className="space-y-4 rounded-xl border border-line bg-surface p-5">
      <h2 id={id} className="font-semibold">{titulo}</h2>
      {children}
      {pie && <div className="text-xs text-fg-muted">{pie}</div>}
    </section>
  )
}
