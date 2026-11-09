import { zodResolver } from '@hookform/resolvers/zod'
import { ImagePlus, Trash2 } from 'lucide-react'
import { useMemo, useRef, useState, type CSSProperties } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { useTheme } from '@/shared/theme/themeContext'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { LogoOrg } from '../components/LogoOrg'
import { useConfiguracionOrg, useGuardarConfiguracion, useQuitarLogo, useSubirLogo } from '../hooks/useOrganizacion'
import { COLOR_HEX, IDIOMAS_ORG, ZONAS_ORG, colorAplicable, contrasteSobreFondos, temaDeOrg, textoSobre } from '../lib/identidad'
import { configuracionSchema, type ConfiguracionForm } from '../schemas/organizacionSchema'
import type { Configuracion } from '../types'

const TIPOS_LOGO = ['image/png', 'image/jpeg', 'image/webp']
const MAX_LOGO = 512 * 1024
const selector = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px] text-fg disabled:cursor-not-allowed disabled:opacity-60'

const formDe = (c: Configuracion): ConfiguracionForm => ({
  nombreVisible: c.nombreVisible,
  colorPrimario: c.colorPrimario,
  colorSecundario: c.colorSecundario,
  // SISTEMA (valor historico de la BD) se muestra como el tema que resuelve hoy; la interfaz solo ofrece claro y oscuro.
  modoInterfaz: temaDeOrg(c.modoInterfaz) === 'dark' ? 'OSCURO' : 'CLARO',
  idioma: c.idioma,
  zonaHoraria: c.zonaHoraria,
})

export default function OrganizacionPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const edita = tienePermiso('ORGANIZACION_CONFIGURAR')
  const q = useConfiguracionOrg()

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">{t('org.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('org.subtitle')}</p>
      </div>
      {q.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {q.isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(q.error, t).referencia}>{mensajeDeError(q.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void q.refetch()}>{t('common.retry')}</Button>
        </div>
      )}
      {q.data && <Formulario config={q.data} edita={edita} />}
    </div>
  )
}

function Formulario({ config, edita }: { config: Configuracion; edita: boolean }) {
  const { t } = useTranslation()
  const { preferencia: tema } = useTheme()
  const guardar = useGuardarConfiguracion()
  const subir = useSubirLogo()
  const quitar = useQuitarLogo()
  const [aviso, setAviso] = useState<{ tipo: 'ok' | 'error'; texto: string; referencia?: string } | null>(null)
  const [confirmarQuitar, setConfirmarQuitar] = useState(false)
  const archivo = useRef<HTMLInputElement>(null)
  const valores = useMemo(() => formDe(config), [config])
  const { register, handleSubmit, control, setValue, reset, formState: { errors, isDirty } } = useForm<ConfiguracionForm>({
    resolver: zodResolver(configuracionSchema),
    values: valores,
    resetOptions: { keepDirtyValues: true }, // una recarga de la configuracion no pisa lo que la persona esta escribiendo
  })
  const v = { ...valores, ...useWatch({ control }) } as ConfiguracionForm
  const msg = (e?: { message?: string }) => (e?.message ? t(e.message) : undefined)
  const ocupado = guardar.isPending || subir.isPending || quitar.isPending

  const enviar = handleSubmit(async (d) => {
    setAviso(null)
    try {
      await guardar.mutateAsync({ ...d, nombreVisible: d.nombreVisible.trim() || null })
      setAviso({ tipo: 'ok', texto: t('org.saved') })
    } catch (e) {
      const m = mensajeDeError(e, t)
      setAviso({ tipo: 'error', texto: m.texto, referencia: m.referencia })
    }
  })

  const elegirArchivo = async (f: File | undefined) => {
    if (archivo.current) archivo.current.value = ''
    if (!f) return
    setAviso(null)
    // Comprobaciones solo de comodidad: el servidor valida el CONTENIDO real y es quien decide.
    if (!TIPOS_LOGO.includes(f.type)) return setAviso({ tipo: 'error', texto: t('org.logoBadType') })
    if (f.size > MAX_LOGO) return setAviso({ tipo: 'error', texto: t('org.logoTooBig') })
    try {
      await subir.mutateAsync(f)
      setAviso({ tipo: 'ok', texto: t('org.logoUploaded') })
    } catch (e) {
      const m = mensajeDeError(e, t)
      setAviso({ tipo: 'error', texto: m.texto, referencia: m.referencia })
    }
  }

  const retirar = async () => {
    setAviso(null)
    setConfirmarQuitar(false)
    try {
      await quitar.mutateAsync(undefined)
      setAviso({ tipo: 'ok', texto: t('org.logoRemoved') })
      setTimeout(() => document.getElementById('org-subir')?.focus(), 0) // el boton de quitar ya no existe: el foco pasa a "Subir"
    } catch (e) {
      const m = mensajeDeError(e, t)
      setAviso({ tipo: 'error', texto: m.texto, referencia: m.referencia })
    }
  }

  // Vista previa: mismos criterios que la aplicacion real (contraste AA en el tema actual), pero aislada en este contenedor.
  const primarioOk = COLOR_HEX.test(v.colorPrimario) && colorAplicable(v.colorPrimario, tema)
  const secundarioOk = COLOR_HEX.test(v.colorSecundario) && colorAplicable(v.colorSecundario, tema)
  const estiloPrevia = {
    ...(primarioOk ? { '--brand': v.colorPrimario, '--brand-fg': textoSobre(v.colorPrimario)! } : {}),
    ...(secundarioOk ? { '--accent': v.colorSecundario } : {}),
  } as CSSProperties
  const nombrePrevio = v.nombreVisible.trim() || config.nombreVisible

  return (
    <form onSubmit={enviar} noValidate className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_20rem]">
      <div className="min-w-0 space-y-6">
        {!edita && <Alert tipo="info">{t('org.readOnly')}</Alert>}
        {!config.personalizada && <Alert tipo="info">{t('org.notCustomized')}</Alert>}
        {aviso && <Alert tipo={aviso.tipo} referencia={aviso.referencia}>{aviso.texto}</Alert>}

        <section aria-labelledby="org-id" className="space-y-4 rounded-xl border border-line bg-surface p-5">
          <h2 id="org-id" className="font-semibold">{t('org.identity')}</h2>
          <Field etiqueta={t('org.name')} ayuda={t('org.nameHelp')} placeholder={t('org.namePlaceholder')} disabled={!edita || ocupado}
            autoComplete="off" error={msg(errors.nombreVisible)} {...register('nombreVisible')} />

          <div className="space-y-2">
            <p className="text-sm font-medium" id="org-logo">{t('org.logo')}</p>
            <div className="flex flex-wrap items-center gap-4">
              <div className="grid size-20 place-items-center overflow-hidden rounded-lg border border-line bg-surface-2">
                {config.tieneLogo ? <LogoOrg version={config.logoVersion} className="size-full" /> : <span className="px-1 text-center text-xs text-fg-muted">{t('org.logoNone')}</span>}
              </div>
              {edita && (
                <div className="flex flex-wrap gap-2">
                  <input ref={archivo} type="file" accept={TIPOS_LOGO.join(',')} className="sr-only" tabIndex={-1} aria-labelledby="org-logo"
                    onChange={(e) => void elegirArchivo(e.target.files?.[0])} data-testid="logo-input" />
                  <Button id="org-subir" type="button" variante="secondary" cargando={subir.isPending} disabled={ocupado} onClick={() => archivo.current?.click()}>
                    <ImagePlus className="size-4" aria-hidden />{t(config.tieneLogo ? 'org.logoReplace' : 'org.logoUpload')}
                  </Button>
                  {config.tieneLogo && !confirmarQuitar && (
                    <Button id="org-quitar" type="button" variante="ghost" disabled={ocupado} onClick={() => setConfirmarQuitar(true)}>
                      <Trash2 className="size-4" aria-hidden />{t('org.logoRemove')}
                    </Button>
                  )}
                </div>
              )}
            </div>
            {confirmarQuitar && (
              <div role="alertdialog" aria-label={t('org.logoRemove')} className="flex flex-wrap items-center gap-3 rounded-lg border border-line bg-surface-2 p-3 text-sm">
                <span>{t('org.logoRemoveConfirm')}</span>
                <Button type="button" variante="danger" className="h-9" cargando={quitar.isPending} onClick={() => void retirar()}>{t('org.logoRemoveYes')}</Button>
                {/* Foco inicial en la opcion segura; al cancelar vuelve a "Quitar logotipo". */}
                <Button type="button" variante="secondary" className="h-9" autoFocus
                  onClick={() => { setConfirmarQuitar(false); setTimeout(() => document.getElementById('org-quitar')?.focus(), 0) }}>{t('common.cancel')}</Button>
              </div>
            )}
            <p className="text-sm text-fg-muted">{t('org.logoHelp')}</p>
          </div>
        </section>

        <section aria-labelledby="org-col" className="space-y-4 rounded-xl border border-line bg-surface p-5">
          <h2 id="org-col" className="font-semibold">{t('org.colors')}</h2>
          <div className="grid gap-4 sm:grid-cols-2">
            {([['colorPrimario', 'org.primary'], ['colorSecundario', 'org.secondary']] as const).map(([campo, clave]) => {
              const hex = v[campo]
              const valido = COLOR_HEX.test(hex)
              const ratio = valido ? contrasteSobreFondos(hex, tema) : 0
              const cumple = valido && colorAplicable(hex, tema)
              return (
                <div key={campo} className="space-y-1.5">
                  <label htmlFor={`org-${campo}`} className="block text-sm font-medium">{t(clave)}</label>
                  <div className="flex items-center gap-2">
                    <input type="color" aria-label={t('org.pick', { name: t(clave) })} disabled={!edita || ocupado}
                      value={valido ? hex.toLowerCase() : '#000000'} onChange={(e) => setValue(campo, e.target.value, { shouldDirty: true, shouldValidate: true })}
                      className="size-11 shrink-0 cursor-pointer rounded-lg border border-line-strong bg-surface p-1 disabled:cursor-not-allowed" />
                    <input id={`org-${campo}`} maxLength={7} spellCheck={false} autoComplete="off" disabled={!edita || ocupado}
                      aria-invalid={errors[campo] ? true : undefined} aria-describedby={`org-${campo}-info`}
                      className="h-11 min-w-0 flex-1 rounded-lg border border-line-strong bg-surface px-3 font-mono text-[15px] uppercase disabled:opacity-60" {...register(campo)} />
                  </div>
                  <p id={`org-${campo}-info`} className={cumple || !valido ? 'text-sm text-fg-muted' : 'text-sm text-warn'}>
                    {errors[campo] ? <span role="alert" className="text-danger">{msg(errors[campo])}</span>
                      : t(cumple ? 'org.contrastOk' : 'org.contrastBad', { ratio: ratio.toFixed(1) })}
                  </p>
                </div>
              )
            })}
          </div>
          <p className="text-sm text-fg-muted">{t('org.colorsNote')}</p>
        </section>

        <section aria-labelledby="org-def" className="space-y-4 rounded-xl border border-line bg-surface p-5">
          <h2 id="org-def" className="font-semibold">{t('org.defaults')}</h2>
          <p className="text-sm text-fg-muted">{t('org.defaultsInfo')}</p>
          <div className="grid gap-4 sm:grid-cols-3">
            <label className="block space-y-1.5 text-sm font-medium">{t('org.language')}
              <select className={selector} disabled={!edita || ocupado} {...register('idioma')}>
                {[...IDIOMAS_ORG.map((i) => i.valor), ...(IDIOMAS_ORG.some((i) => i.valor === v.idioma) ? [] : [v.idioma])].map((c) => (
                  <option key={c} value={c}>{c === 'es-BO' ? t('org.langEs') : c === 'en-US' ? t('org.langEn') : c}</option>
                ))}
              </select>
            </label>
            <label className="block space-y-1.5 text-sm font-medium">{t('org.mode')}
              <select className={selector} disabled={!edita || ocupado} {...register('modoInterfaz')}>
                <option value="CLARO">{t('prefs.themeLight')}</option>
                <option value="OSCURO">{t('prefs.themeDark')}</option>
              </select>
            </label>
            <label className="block space-y-1.5 text-sm font-medium">{t('org.timezone')}
              <select className={selector} disabled={!edita || ocupado} {...register('zonaHoraria')}>
                {[...ZONAS_ORG, ...(ZONAS_ORG.includes(v.zonaHoraria) ? [] : [v.zonaHoraria])].map((z) => <option key={z} value={z}>{z}</option>)}
              </select>
            </label>
          </div>
        </section>

        {edita && (
          <div className="flex flex-wrap items-center gap-3">
            <Button type="submit" cargando={guardar.isPending} disabled={!isDirty || ocupado}>{guardar.isPending ? t('org.saving') : t('org.save')}</Button>
            <Button type="button" variante="secondary" disabled={!isDirty || ocupado} onClick={() => { reset(valores); setAviso(null) }}>{t('org.discard')}</Button>
            {isDirty && <span className="text-sm text-fg-muted" role="status">{t('org.unsaved')}</span>}
          </div>
        )}
      </div>

      <aside aria-labelledby="org-prev" className="lg:sticky lg:top-20 lg:self-start">
        <div style={estiloPrevia} className="overflow-hidden rounded-xl border border-line bg-surface">
          <h2 id="org-prev" className="border-b border-line px-4 py-3 text-sm font-semibold">{t('org.preview')}</h2>
          <div className="space-y-4 p-4">
            <div className="flex items-center gap-3 rounded-lg border border-line bg-bg p-3">
              {config.tieneLogo && <LogoOrg version={config.logoVersion} className="size-9" />}
              <span className="min-w-0 truncate font-semibold text-brand">{nombrePrevio}</span>
            </div>
            <div className="flex flex-wrap items-center gap-3">
              <span className="inline-flex h-10 items-center rounded-lg bg-brand px-4 text-sm font-semibold text-brand-fg">{t('org.previewButton')}</span>
              <span className="text-sm font-medium text-accent underline">{t('org.previewLink')}</span>
            </div>
            <div>
              <p className="mb-1.5 text-xs text-fg-muted">{t('org.previewSemantic')}</p>
              <div className="flex flex-wrap gap-2 text-xs font-medium">
                <span className="rounded-md border border-danger/40 bg-danger-bg px-2 py-0.5 text-danger">{t('org.previewError')}</span>
                <span className="rounded-md border border-line bg-surface-2 px-2 py-0.5 text-warn">{t('org.previewWarn')}</span>
                <span className="rounded-md border border-line bg-surface-2 px-2 py-0.5 text-ok">{t('org.previewOk')}</span>
              </div>
            </div>
          </div>
        </div>
      </aside>
    </form>
  )
}
