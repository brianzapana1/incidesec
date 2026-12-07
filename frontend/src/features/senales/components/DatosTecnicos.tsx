import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'

const FECHAS = new Set(['procesadaAt', 'registradaAt', 'indexadaAt', 'fechaEvento', 'recibidaAt'])
/** Instante ISO-8601 con zona (el servidor siempre envia UTC): se muestra en hora local, nunca como «2026-12-06T04:44:00Z». */
const INSTANTE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?(Z|[+-]\d{2}:?\d{2})$/

function valor(clave: string, v: unknown): string {
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'string' && (FECHAS.has(clave) || INSTANTE.test(v))) return fechaHora(v)
  if (typeof v === 'object') return JSON.stringify(v)
  return String(v)
}

/**
 * Lista de pares clave/valor del detalle tecnico. Los valores se muestran como TEXTO (React los escapa): el contenido de un correo o
 * de una alerta es dato no confiable y jamas se interpreta como HTML ni como instruccion.
 */
export function DatosTecnicos({ datos }: { datos: Record<string, unknown> }) {
  const { t } = useTranslation()
  return (
    <dl className="grid gap-x-6 gap-y-2 text-sm sm:grid-cols-[minmax(10rem,14rem)_1fr]">
      {Object.keys(datos).map((k) => (
        <div key={k} className="contents">
          <dt className="text-fg-muted">{t(`senales.fields.${k}`, { defaultValue: k })}</dt>
          <dd className="min-w-0 break-words font-mono text-xs sm:text-sm">{valor(k, datos[k])}</dd>
        </div>
      ))}
    </dl>
  )
}
