import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Alert } from '@/shared/ui/Alert'
import { capacidadesApi } from '../api'

/** Verdad sobre lo que este despliegue incluye (config del servidor; sin llamadas a servicios externos). */
/** conTitulo=false cuando un contenedor (p. ej. un desplegable) ya muestra el mismo encabezado: sin repetirlo. */
export function Capacidades({ conTitulo = true }: { conTitulo?: boolean }) {
  const { t } = useTranslation()
  const q = useQuery({ queryKey: ['capacidades'], queryFn: capacidadesApi.obtener, retry: false, staleTime: 5 * 60_000 })
  if (q.isError) return <Alert tipo="info">{t('capabilities.error')}</Alert>
  if (!q.data) return null
  return (
    <section aria-labelledby={conTitulo ? 'capacidades' : undefined} aria-label={conTitulo ? undefined : t('capabilities.title')} className="rounded-xl border border-line bg-surface p-5">
      {conTitulo && <h2 id="capacidades" className="font-semibold">{t('capabilities.title')}</h2>}
      <p className="mt-1 text-sm text-fg-muted">{t(`capabilities.env.${q.data.entorno}`)}. {t('capabilities.intro')}</p>
      <ul className="mt-3 grid gap-x-8 text-sm sm:grid-cols-2">
        {q.data.capacidades.map((c) => (
          <li key={c.codigo} className="flex items-center justify-between gap-3 py-1.5">
            <span>{t(`capabilities.item.${c.codigo}`)}</span>
            <Estado texto={t(`capabilities.state.${c.estado}`)} ok={c.estado === 'CONFIGURADO'} />
          </li>
        ))}
      </ul>
    </section>
  )
}

function Estado({ texto, ok }: { texto: string; ok: boolean }) {
  return <span className={ok ? 'text-ok' : 'text-fg-muted'}>{texto}</span>
}
