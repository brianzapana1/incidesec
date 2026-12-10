import { BackButton } from '@/shared/ui/BackButton'
import { useQueries } from '@tanstack/react-query'
import { Printer } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { useConfiguracionOrg, useLogoOrg } from '@/features/organizacion/hooks/useOrganizacion'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { riesgosApi } from '../api/riesgosApi'
import { NivelBadge } from '../components/NivelBadge'
import { useMatriz } from '../hooks/useRiesgos'
import { NIVELES, type Evaluacion, type IncidenteRiesgo } from '../types'
import { CabeceraInforme, DesarrolloIncidente, FormularioInforme, hayEdicionManual, limpiarBorrador, MatrizYPlanes, NarrativaInforme, referenciaInforme, tieneTexto, useBorrador } from './InformeGerencial'

const ESCALA = [1, 2, 3, 4, 5]
// Matriz a COLOR (tambien al imprimir): el color nunca es la unica senal, cada celda lleva su valor y nivel en texto.
const CLASE_NIVEL: Record<string, string> = { BAJO: 'bg-ok/25', MEDIO: 'bg-warn/30', ALTO: 'bg-danger/25', CRITICO: 'bg-danger/50' }
const COLOR_IMPRESION = { printColorAdjust: 'exact', WebkitPrintColorAdjust: 'exact' } as React.CSSProperties
// shortcut: la lista oficial pagina de a 20 por nivel; el consolidado ofrece los 20 mas recientes de cada nivel, subir si hacen falta mas.
const POR_NIVEL = 20
const MAXIMO = 12

/**
 * Evaluacion consolidada de varios incidentes ya evaluados e informe imprimible (impresion del navegador). Solo usa endpoints existentes y el valor oficial del
 * servidor: no suma ni promedia puntuaciones, no calcula P e I y no muestra datos que el sistema no tiene (residual, objetivo, controles, planes). Nunca lee el
 * cuestionario organizacional.
 */
export default function ConsolidadoPage() {
  const { t } = useTranslation()
  const { tienePermiso, perfil } = useAuth()
  const puedeIncidentes = tienePermiso('INCIDENTES_LEER')
  const org = useConfiguracionOrg()
  const logo = useLogoOrg(org.data?.logoVersion)
  const matriz = useMatriz()
  const listas = useQueries({
    queries: NIVELES.map((n) => ({ queryKey: ['riesgos', 'lista', n, 0, 'consolidado'], queryFn: () => riesgosApi.porNivel(n, 0, POR_NIVEL), enabled: puedeIncidentes, retry: false })),
  })
  const [marcados, setMarcados] = useState<string[]>([])
  const [borrador, setBorrador, descartarBorrador] = useBorrador(perfil?.usuarioId ?? '')
  // Salir de la pantalla (p. ej. «Volver a Riesgos») descarta el borrador temporal: al volver a entrar la elaboracion empieza de cero.
  useEffect(() => () => limpiarBorrador(), [])
  const disponibles = useMemo(
    () => listas.flatMap((l) => l.data?.contenido ?? []).sort((a, b) => b.valor - a.valor || a.codigo.localeCompare(b.codigo)),
    [listas],
  )
  const evals = useQueries({
    queries: marcados.map((id) => ({ queryKey: ['riesgos', 'vigente', id], queryFn: () => riesgosApi.vigente(id), retry: false })),
  })
  const vigentes = new Map<string, Evaluacion>(evals.flatMap((e) => (e.data ? [[e.data.incidenteId, e.data] as const] : [])))
  const elegidos: IncidenteRiesgo[] = disponibles.filter((d) => marcados.includes(d.incidenteId))
  const nivelCelda = (p: number, i: number) => matriz.data?.celdas.find((c) => c.probabilidad === p && c.impacto === i)
  const modelos = [...new Set([...vigentes.values()].map((e) => `${e.modeloCodigo} v${e.versionModelo}`))]
  const alternar = (id: string) => {
    const nuevo = marcados.includes(id) ? marcados.filter((x) => x !== id) : marcados.length < MAXIMO ? [...marcados, id] : marcados
    if (nuevo === marcados) return
    // el borrador describe SOLO la seleccion actual: al cambiarla se descarta (con confirmacion si hay texto manual) y se elabora de nuevo
    if (tieneTexto(borrador)) {
      if (hayEdicionManual() && !window.confirm(t('risk.report.confirmSelection'))) return
      descartarBorrador()
    }
    setMarcados(nuevo)
  }
  const niveles = NIVELES.filter((n) => matriz.data?.celdas.some((c) => c.nivel === n))

  return (
    <div className="space-y-8">
      <div className="print:hidden">
        <h1 className="text-2xl font-semibold tracking-tight">{t('risk.consolidated.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('risk.consolidated.subtitle', { max: MAXIMO })}</p>
        <div className="mt-3"><BackButton fallback="/riesgos">{t('risk.backToRisks')}</BackButton></div>
      </div>

      {!puedeIncidentes && <p className="text-fg-muted">{t('risk.list.needIncidents')}</p>}
      {listas.some((l) => l.isError) && <Alert tipo="error">{t('risk.loadError')}</Alert>}

      {puedeIncidentes && (
        <section aria-labelledby="sel-titulo" className="space-y-3 print:hidden">
          <h2 id="sel-titulo" className="font-semibold">{t('risk.consolidated.select')}</h2>
          {disponibles.length === 0 && !listas.some((l) => l.isPending) && <p className="text-fg-muted">{t('risk.list.empty')}</p>}
          <ul className="grid gap-2 sm:grid-cols-2">
            {disponibles.map((d) => (
              <li key={d.incidenteId}>
                <label className="flex cursor-pointer items-start gap-3 rounded-lg border border-line bg-surface p-3 text-sm">
                  <input type="checkbox" className="mt-1" checked={marcados.includes(d.incidenteId)} onChange={() => alternar(d.incidenteId)}
                    disabled={!marcados.includes(d.incidenteId) && marcados.length >= MAXIMO} />
                  <span className="min-w-0 flex-1">
                    <span className="font-mono text-xs">{d.codigo}</span> <NivelBadge nivel={d.nivel} />
                    <span className="block truncate">{d.titulo}</span>
                  </span>
                </label>
              </li>
            ))}
          </ul>
          <div className="flex items-center gap-3">
            <Button onClick={() => window.print()} disabled={elegidos.length === 0 || evals.some((e) => e.isPending)}><Printer className="size-4" aria-hidden /> {t('risk.consolidated.print')}</Button>
            <span className="text-sm text-fg-muted" aria-live="polite">{t('risk.consolidated.selected', { count: marcados.length })}</span>
          </div>
        </section>
      )}

      {elegidos.length > 0 && <FormularioInforme key={marcados.join('|')} b={borrador} onB={setBorrador} descartar={descartarBorrador} incidentes={elegidos.map((e) => ({ id: e.incidenteId, codigo: e.codigo }))} />}

      {elegidos.length > 0 && (
        <article aria-label={t('risk.consolidated.report')} className="informe-impresion space-y-6 rounded-xl border border-line bg-surface p-6 print:border-0 print:p-0">
          <header className="flex items-center gap-4 border-b border-line pb-4">
            {logo.data && <img src={logo.data} alt="" className="h-12 w-auto" />}
            <div>
              <p className="text-lg font-semibold">{org.data?.nombreVisible ?? ''}</p>
              <h2 className="text-xl font-semibold">{t('risk.consolidated.report')}</h2>
            </div>
          </header>

          <CabeceraInforme referencia={referenciaInforme(elegidos.map((e) => e.codigo), new Date())} titulo={t('risk.report.autoTitle', { org: org.data?.nombreVisible ?? '' })}
            autor={perfil?.nombre ?? ''} fecha={fechaHora(new Date().toISOString())} organizacion={org.data?.nombreVisible ?? ''} />
          <NarrativaInforme b={borrador} clave="antecedentes" numero={1} />
          <NarrativaInforme b={borrador} clave="alcance" numero={2} />
          <NarrativaInforme b={borrador} clave="objetivo" numero={3} />

          <section className="space-y-3">
            <h3 className="font-semibold [break-after:avoid]">4. {t('risk.report.development')}</h3>
            {elegidos.map((e, n) => <DesarrolloIncidente key={e.incidenteId} id={e.incidenteId} b={borrador} n={`4.${n + 1}`} />)}
          </section>

          <section className="space-y-2">
            <h3 className="font-semibold [break-after:avoid]">5. {t('risk.consolidated.s.matrix')}</h3>
            <div className="overflow-x-auto print:overflow-visible">
              <table className="tabla-incidentes w-full min-w-[40rem] text-left text-sm print:min-w-0 print:table-fixed">
                <thead className="border-b border-line text-fg-muted">
                  <tr>
                    {['code', 'name', 'state', 'prob', 'imp', 'value', 'level', 'when', 'just'].map((k) => <th key={k} scope="col" className="px-2 py-2 font-medium">{t(`risk.consolidated.col.${k}`)}</th>)}
                  </tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {elegidos.map((e) => (
                    <tr key={e.incidenteId} className="align-top">
                      <td className="px-2 py-2 font-mono text-xs">{e.codigo}</td>
                      <td className="px-2 py-2">{e.titulo}</td>
                      <td className="px-2 py-2">{t(`incidents.states.${e.estado}`, { defaultValue: e.estado })}</td>
                      <td className="px-2 py-2">{e.probabilidad}</td>
                      <td className="px-2 py-2">{e.impacto}</td>
                      <td className="px-2 py-2 font-semibold">{e.valor}</td>
                      <td className="px-2 py-2"><NivelBadge nivel={e.nivel} /></td>
                      <td className="whitespace-nowrap px-2 py-2">{fechaHora(e.evaluadaAt)}</td>
                      <td className="px-2 py-2">{vigentes.get(e.incidenteId)?.justificacion ?? ''}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>

          <section className="heat-seccion space-y-2">
            <h3 className="font-semibold">{t('risk.consolidated.s.heat')}</h3>
            <table className="heat w-full table-fixed border-collapse text-center text-xs">
              <caption className="pb-2 text-left text-fg-muted">{t('risk.consolidated.heatNote')}</caption>
              <thead>
                <tr>
                  <th scope="col" className="p-1 text-left font-medium text-fg-muted">{t('risk.matrix.corner')}</th>
                  {ESCALA.map((i) => <th key={i} scope="col" className="p-1 font-medium">{t('risk.matrix.impact', { n: i })}</th>)}
                </tr>
              </thead>
              <tbody>
                {[...ESCALA].reverse().map((p) => (
                  <tr key={p}>
                    <th scope="row" className="p-1 text-left font-medium">{t('risk.matrix.probability', { n: p })}</th>
                    {ESCALA.map((i) => {
                      const aqui = elegidos.filter((e) => e.probabilidad === p && e.impacto === i)
                      const c = nivelCelda(p, i)
                      return (
                        <td key={i} data-celda={`${p}-${i}`} data-nivel={c?.nivel} className={`h-16 border border-line p-1 align-top ${c ? CLASE_NIVEL[c.nivel] ?? '' : ''}`} style={COLOR_IMPRESION}>
                          <div className="text-fg-muted">{c ? `${c.valor} · ${t(`risk.levels.${c.nivel}`, { defaultValue: c.nivel })}` : ''}</div>
                          {aqui.map((e) => <div key={e.incidenteId} className="font-mono font-semibold">{e.codigo}</div>)}
                        </td>
                      )
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
            <ul className="flex flex-wrap gap-4 text-xs" aria-label={t('risk.consolidated.legend')}>
              {niveles.map((n) => <li key={n} className="flex items-center gap-1"><span data-nivel={n} className={`inline-block size-3 border border-fg ${CLASE_NIVEL[n] ?? ''}`} style={COLOR_IMPRESION} aria-hidden /> {t(`risk.levels.${n}`, { defaultValue: n })}</li>)}
            </ul>
          </section>

          <section className="space-y-1 text-sm">
            <h3 className="font-semibold [break-after:avoid]">6. {t('risk.report.plans')}</h3>
            <MatrizYPlanes ids={elegidos.map((e) => e.incidenteId)} celdas={matriz.data?.celdas} />
          </section>
          <NarrativaInforme b={borrador} clave="recomendaciones" numero={7} />
          <p className="border-t border-line pt-2 text-xs text-fg-muted">{t('risk.consolidated.model', { modelos: modelos.join(', ') || t('common.none') })} {t('risk.consolidated.method')}</p>
        </article>
      )}
    </div>
  )
}
