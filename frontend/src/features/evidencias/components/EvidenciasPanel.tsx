import clsx from 'clsx'
import type { TFunction } from 'i18next'
import { Archive, Download, FileUp, Lock, ShieldCheck } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { fechaHora } from '@/shared/lib/format'
import { ApiError } from '@/shared/api/http'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { evidenciasApi } from '../api/evidenciasApi'
import { useEstadoEvidencia, useEvidencias, useSubirEvidencia } from '../hooks/useEvidencias'
import type { EstadoEvidencia, Evidencia } from '../types'

const MAX_BYTES = 10 * 1024 * 1024

type Aviso = { tipo: 'ok' | 'error' | 'info'; texto: string; referencia?: string }

/** H-EVI-02: estos codigos tambien los usa el logotipo (`errors.*`, 512 KB, solo imagenes); para evidencias hay textos propios. */
const CODIGOS_SUBIDA = ['ARCHIVO_INVALIDO', 'TIPO_NO_PERMITIDO', 'ARCHIVO_DEMASIADO_GRANDE', 'ALMACENAMIENTO_FALLIDO']

function mensajeSubida(e: unknown, t: TFunction): { texto: string; referencia?: string } {
  if (e instanceof ApiError && CODIGOS_SUBIDA.includes(e.codigo)) return { texto: t(`evid.err.${e.codigo}`), referencia: e.correlacion }
  return mensajeDeError(e, t)
}

function tamano(bytes: number, idioma: string) {
  const nf = (n: number) => new Intl.NumberFormat(idioma, { maximumFractionDigits: 1 }).format(n)
  return bytes < 1024 ? `${bytes} B` : bytes < 1024 * 1024 ? `${nf(bytes / 1024)} KB` : `${nf(bytes / (1024 * 1024))} MB`
}

async function huella(blob: Blob): Promise<string | null> {
  try {
    if (!globalThis.crypto?.subtle) return null
    const digest = await globalThis.crypto.subtle.digest('SHA-256', await blob.arrayBuffer())
    return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, '0')).join('')
  } catch {
    return null
  }
}

/**
 * Evidencias de un incidente (solo lo que devuelve la API). Lectura: EVIDENCIAS_LEER; alta y estado: EVIDENCIAS_GESTIONAR.
 * Los permisos solo muestran u ocultan acciones: la autorizacion real la impone el backend. Al descargar se recalcula el
 * SHA-256 en el navegador y se compara con el registrado.
 */
export function EvidenciasPanel({ incidenteId, cerrado }: { incidenteId: string; cerrado: boolean }) {
  const { t, i18n } = useTranslation()
  const { tienePermiso } = useAuth()
  const lee = tienePermiso('EVIDENCIAS_LEER')
  const gestiona = tienePermiso('EVIDENCIAS_GESTIONAR')
  const q = useEvidencias(incidenteId, lee)
  const subir = useSubirEvidencia(incidenteId)
  const archivo = useRef<HTMLInputElement>(null)
  const [aviso, setAviso] = useState<Aviso | null>(null)
  if (!lee) return null

  const elegir = async (f: File | undefined) => {
    if (archivo.current) archivo.current.value = ''
    if (!f) return
    setAviso(null)
    // Comodidad: el servidor valida el CONTENIDO real y el tamano.
    if (f.size === 0) return setAviso({ tipo: 'error', texto: t('evid.badEmpty') })
    if (f.size > MAX_BYTES) return setAviso({ tipo: 'error', texto: t('evid.badSize') })
    try {
      await subir.mutateAsync(f)
      setAviso({ tipo: 'ok', texto: t('evid.uploaded') })
    } catch (e) {
      const m = mensajeSubida(e, t)
      setAviso({ tipo: 'error', texto: m.texto, referencia: m.referencia })
    }
  }

  return (
    <section aria-labelledby="evid-titulo" className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="evid-titulo" className="font-semibold">{t('evid.title')}{q.data ? ` (${q.data.length})` : ''}</h2>
        {gestiona && !cerrado && (
          <>
            <input ref={archivo} type="file" className="sr-only" tabIndex={-1} aria-label={t('evid.add')} data-testid="evid-input"
              onChange={(e) => void elegir(e.target.files?.[0])} />
            <Button type="button" variante="secondary" cargando={subir.isPending} onClick={() => archivo.current?.click()}>
              <FileUp className="size-4" aria-hidden />{t('evid.add')}
            </Button>
          </>
        )}
      </div>
      {gestiona && !cerrado && <p className="text-sm text-fg-muted">{t('evid.help')}</p>}
      {gestiona && cerrado && <p className="text-sm text-fg-muted">{t('evid.closedNote')}</p>}
      {aviso && <Alert tipo={aviso.tipo} referencia={aviso.referencia}>{aviso.texto}</Alert>}

      {q.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {q.isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(q.error, t).referencia}>{mensajeDeError(q.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void q.refetch()}>{t('common.retry')}</Button>
        </div>
      )}
      {q.data?.length === 0 && <p className="rounded-xl border border-dashed border-line py-8 text-center text-fg-muted">{t('evid.empty')}</p>}
      {q.data && q.data.length > 0 && (
        <ul className="space-y-3">
          {q.data.map((e) => (
            <li key={e.id}><Tarjeta evidencia={e} incidenteId={incidenteId} gestiona={gestiona} idioma={i18n.language} /></li>
          ))}
        </ul>
      )}
    </section>
  )
}

function Tarjeta({ evidencia: e, incidenteId, gestiona, idioma }: { evidencia: Evidencia; incidenteId: string; gestiona: boolean; idioma: string }) {
  const { t } = useTranslation()
  const [aviso, setAviso] = useState<Aviso | null>(null)
  const [descargando, setDescargando] = useState(false)
  const [estado, setEstado] = useState<EstadoEvidencia>(e.estado)
  const [hasta, setHasta] = useState('')
  const cambiar = useEstadoEvidencia(incidenteId)
  const Icono = e.estado === 'ARCHIVADA' ? Archive : e.estado === 'RETENIDA' ? Lock : ShieldCheck

  const descargar = async () => {
    setAviso(null)
    setDescargando(true)
    try {
      const blob = await evidenciasApi.descargar(incidenteId, e.id)
      const calculada = await huella(blob)
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = e.nombreOriginal
      a.rel = 'noopener'
      document.body.appendChild(a)
      a.click()
      a.remove()
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
      setAviso(calculada === null ? { tipo: 'info', texto: t('evid.notVerified') }
        : calculada === e.sha256.toLowerCase() ? { tipo: 'ok', texto: t('evid.verified') } : { tipo: 'error', texto: t('evid.mismatch') })
    } catch (err) {
      const m = mensajeDeError(err, t)
      setAviso({ tipo: 'error', texto: m.texto, referencia: m.referencia })
    } finally {
      setDescargando(false)
    }
  }

  const aplicar = async () => {
    setAviso(null)
    try {
      await cambiar.mutateAsync({ id: e.id, estado, retencionHasta: estado === 'RETENIDA' && hasta ? new Date(`${hasta}T23:59:59`).toISOString() : undefined })
      setAviso({ tipo: 'ok', texto: t('evid.stateChanged') })
    } catch (err) {
      const m = mensajeDeError(err, t)
      setAviso({ tipo: 'error', texto: m.texto, referencia: m.referencia })
    }
  }

  return (
    <article aria-label={e.nombreOriginal} className="space-y-3 rounded-xl border border-line bg-surface p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="break-words font-medium">{e.nombreOriginal}</p>
          <p className="mt-0.5 flex items-center gap-1.5 text-sm text-fg-muted">
            <Icono className="size-4" aria-hidden />{t(`evid.states.${e.estado}`)}
            {e.retencionHasta && <span> · {t('evid.retention')} {fechaHora(e.retencionHasta)}</span>}
          </p>
        </div>
        <Button type="button" variante="secondary" className="h-9" cargando={descargando} onClick={() => void descargar()} aria-label={t('evid.downloadOf', { name: e.nombreOriginal })}>
          <Download className="size-4" aria-hidden />{t('evid.download')}
        </Button>
      </div>
      <dl className="grid gap-x-6 gap-y-2 text-sm sm:grid-cols-2">
        <div><dt className="text-fg-muted">{t('evid.size')}</dt><dd>{tamano(e.tamanoBytes, idioma)}</dd></div>
        <div><dt className="text-fg-muted">{t('evid.type')}</dt><dd className="break-all font-mono text-xs">{e.mime ?? t('common.none')}</dd></div>
        <div><dt className="text-fg-muted">{t('evid.date')}</dt><dd>{fechaHora(e.creadaAt)} · {t('evid.uploadedBy', { name: e.subidaPorNombre ?? t('evid.unknownUser') })}</dd></div>
        <div className="sm:col-span-2"><dt className="text-fg-muted">{t('evid.sha')}</dt><dd className="break-all font-mono text-xs">{e.sha256}</dd></div>
      </dl>
      {gestiona && (
        <div className="flex flex-wrap items-end gap-3 border-t border-line pt-3">
          <label className="text-sm font-medium">{t('evid.setState')}
            <select value={estado} onChange={(ev) => setEstado(ev.target.value as EstadoEvidencia)}
              className="mt-1 block h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm">
              {(['VIGENTE', 'RETENIDA', 'ARCHIVADA'] as const).map((s) => <option key={s} value={s}>{t(`evid.states.${s}`)}</option>)}
            </select>
          </label>
          {estado === 'RETENIDA' && (
            <label className="text-sm font-medium">{t('evid.retentionDate')}
              <input type="date" value={hasta} min={new Date().toISOString().slice(0, 10)} onChange={(ev) => setHasta(ev.target.value)}
                className="mt-1 block h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm" aria-describedby={`ret-${e.id}`} />
              <span id={`ret-${e.id}`} className="block text-xs font-normal text-fg-muted">{t('evid.retentionHelp')}</span>
            </label>
          )}
          <Button type="button" variante="secondary" className={clsx('h-10')} cargando={cambiar.isPending}
            disabled={estado === e.estado && (estado !== 'RETENIDA' || !hasta)} onClick={() => void aplicar()}>{t('evid.apply')}</Button>
        </div>
      )}
      {aviso && <Alert tipo={aviso.tipo} referencia={aviso.referencia}>{aviso.texto}</Alert>}
    </article>
  )
}
