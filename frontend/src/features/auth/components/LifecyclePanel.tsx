import { useTranslation } from 'react-i18next'
import { Logo } from '@/shared/components/Logo'

// Los cuatro estados del flujo principal de un incidente (EstadoIncidente en el backend). Sin cifras ni registros de ejemplo.
const ETAPAS = ['NUEVO', 'EN_REVISION', 'EN_TRATAMIENTO', 'CERRADO'] as const

/** Panel de marca del login: el ciclo de vida de un incidente como una traza que se dibuja una sola vez al cargar. */
export function LifecyclePanel() {
  const { t } = useTranslation()
  return (
    <aside className="relative hidden overflow-hidden bg-navy text-white lg:flex lg:flex-col lg:justify-between lg:p-14">
      <div className="flex items-center gap-2.5 text-lg font-semibold tracking-tight">
        <Logo className="size-8 text-[#5eead4]" />
        {t('app.name')}
      </div>

      <div className="max-w-md">
        <h2 className="text-balance text-[2.6rem] font-semibold leading-[1.08] tracking-tight">{t('auth.heroTitle')}</h2>
        <p className="mt-5 text-pretty text-[1.05rem] leading-relaxed text-slate-300">{t('auth.heroText')}</p>

        <p className="mt-14 text-sm text-slate-400">{t('auth.traceLabel')}</p>
        <ol className="mt-4 space-y-0">
          {ETAPAS.map((etapa, i) => (
            <li
              key={etapa}
              className="trace-step relative flex gap-4 pb-7 last:pb-0"
              style={{ animationDelay: `${300 + i * 260}ms` }}
            >
              {i < ETAPAS.length - 1 && <span aria-hidden className="trace-line absolute left-[0.6rem] top-6 h-[calc(100%-1.1rem)] w-px bg-teal-300/50" style={{ animationDelay: `${450 + i * 260}ms` }} />}
              <span aria-hidden className="relative mt-1 grid size-[1.3rem] shrink-0 place-items-center rounded-full border border-teal-300/70 bg-navy">
                <span className="size-2 rounded-full bg-teal-300" />
              </span>
              <div>
                <p className="font-medium">{t(`auth.stages.${etapa}`)}</p>
                <p className="text-sm leading-snug text-slate-400">{t(`auth.stageHints.${etapa}`)}</p>
              </div>
            </li>
          ))}
        </ol>
      </div>

      <p className="text-sm text-slate-400">{t('auth.footer')}</p>
    </aside>
  )
}
