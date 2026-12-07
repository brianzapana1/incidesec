import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'

/** Proxima consulta automatica estimada (ultima correcta + intervalo). Vencida o sin consulta previa: se hara en el proximo ciclo del servidor (cada 2 min). */
export function ProximaConsulta({ ultimo, intervalo }: { ultimo: string | null; intervalo: number }) {
  const { t } = useTranslation()
  const [ahora] = useState(() => Date.now())
  const proxima = ultimo ? new Date(ultimo).getTime() + intervalo * 1000 : 0
  return <span className="mt-0.5 block text-xs text-fg-muted">{proxima > ahora ? t('sources.adjust.next', { fecha: fechaHora(new Date(proxima).toISOString()) }) : t('sources.adjust.nextDue')}</span>
}
