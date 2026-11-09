import { useTranslation } from 'react-i18next'
import type { CeldaMatriz } from '../types'
import { NivelBadge } from './NivelBadge'

const ESCALA = [1, 2, 3, 4, 5]

/** Matriz 5x5 como tabla: filas = probabilidad (5 arriba), columnas = impacto. Cada celda dice valor y nivel en texto. */
export function MatrizRiesgo({ celdas }: { celdas: CeldaMatriz[] }) {
  const { t } = useTranslation()
  const celda = (p: number, i: number) => celdas.find((c) => c.probabilidad === p && c.impacto === i)
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[34rem] border-collapse text-center text-sm">
        <caption className="pb-2 text-left text-sm text-fg-muted">{t('risk.matrix.caption')}</caption>
        <thead>
          <tr>
            <th scope="col" className="p-2 text-left font-medium text-fg-muted">{t('risk.matrix.corner')}</th>
            {ESCALA.map((i) => <th key={i} scope="col" className="p-2 font-medium">{t('risk.matrix.impact', { n: i })}</th>)}
          </tr>
        </thead>
        <tbody>
          {[...ESCALA].reverse().map((p) => (
            <tr key={p}>
              <th scope="row" className="p-2 text-left font-medium">{t('risk.matrix.probability', { n: p })}</th>
              {ESCALA.map((i) => {
                const c = celda(p, i)
                return (
                  <td key={i} className="border border-line bg-surface p-2 align-middle">
                    {c ? (
                      <div className="flex flex-col items-center gap-1">
                        <span className="font-semibold">{c.valor}</span>
                        <NivelBadge nivel={c.nivel} />
                      </div>
                    ) : <span className="text-fg-muted">{t('common.none')}</span>}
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
