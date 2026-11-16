import { RefreshCw } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { Button } from './Button'

/** Relee el listado del servidor (no sincroniza fuentes externas) y muestra cuándo se leyó por última vez. Filtros y formularios no se tocan. */
export function Actualizar({ alPulsar, cargando, actualizadoEn }: { alPulsar: () => void; cargando: boolean; actualizadoEn: number }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-wrap items-center gap-3">
      {actualizadoEn > 0 && <span className="text-xs text-fg-muted">{t('common.updatedAt', { fecha: fechaHora(new Date(actualizadoEn).toISOString()) })}</span>}
      <Button variante="secondary" onClick={alPulsar} cargando={cargando}>
        <RefreshCw className="size-4" aria-hidden />
        {t('common.refresh')}
      </Button>
    </div>
  )
}
