import { descripcionVisible } from '../lib/descripcionVisible'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { tituloSenal } from '../lib/tituloSenal'
import { accionAuditoria } from '@/shared/lib/accionAuditoria'
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { incidentsApi } from '@/features/incidents/api/incidentsApi'
import { BackButton } from '@/shared/ui/BackButton'
import { mensajeDeError } from '@/shared/lib/errores'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { DatosTecnicos } from '../components/DatosTecnicos'
import { EstadoSenalBadge } from '../components/EstadoSenalBadge'
import { MotivoDialog } from '../components/MotivoDialog'
import { correoApi } from '@/features/correo/api/correoApi'
import { EvaluacionCorreoPanel } from '@/features/correo/components/EvaluacionCorreoPanel'
import { useAsociar, useDesasociar, useDescartar, useFalsoPositivo, useReabrir, useRevisar, useSenal } from '../hooks/useSenales'
import type { Asociacion } from '../types'

type Accion = 'revisar' | 'descartar' | 'falso' | 'reabrir' | 'asociar' | { desasociar: Asociacion }
const FINALES = ['CERRADO', 'FALSO_POSITIVO']

function Seccion({ titulo, ayuda, recurso, datos, children }: { titulo: string; ayuda?: string; recurso?: string; datos?: Record<string, unknown>; children: React.ReactNode }) {
  return (
    <section className="space-y-3 rounded-xl border border-line bg-surface p-5">
      <h2 className="flex items-center gap-2 text-base font-semibold">{titulo}{ayuda && <AyudaNexo tema={ayuda} tipoRecurso="SENAL" recursoId={recurso} datos={datos} />}</h2>
      {children}
    </section>
  )
}

export default function SenalDetailPage() {
  const { t } = useTranslation()
  const { id = '' } = useParams()
  const { tienePermiso } = useAuth()
  const { data: s, isPending, isError, error, refetch, isFetching } = useSenal(id)
  const [accion, setAccion] = useState<Accion | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const [incidenteId, setIncidenteId] = useState('')
  const [retener, setRetener] = useState(false)
  const revisar = useRevisar()
  const descartar = useDescartar()
  const falso = useFalsoPositivo()
  const reabrir = useReabrir()
  const asociar = useAsociar()
  const desasociar = useDesasociar()

  const puedeRevisar = tienePermiso('SENALES_REVISAR')
  const puedeAsociar = tienePermiso('SENALES_ASOCIAR') && tienePermiso('INCIDENTES_LEER') && tienePermiso('INCIDENTES_SEGUIMIENTO')
  const puedeVerIncidente = tienePermiso('INCIDENTES_LEER')

  // Incidentes elegibles: solo se consulta al abrir el dialogo de asociar (y solo con los permisos para hacerlo).
  const eligiendo = accion === 'asociar'
  const incidentes = useQuery({
    queryKey: ['incidentes', 'selector'], enabled: eligiendo && puedeAsociar,
    queryFn: () => incidentsApi.listar({ pagina: 0, tamano: 100 }),
  })

  if (isPending) return <p className="text-fg-muted" role="status">{t('common.loading')}</p>
  if (isError || !s) {
    return (
      <div className="space-y-3">
        <BackButton fallback="/senales">{t('senales.detail.back')}</BackButton>
        <Alert tipo="error" referencia={mensajeDeError(error, t).referencia}>{t('senales.detail.loadError')} {mensajeDeError(error, t).texto}</Alert>
        <Button variante="secondary" onClick={() => void refetch()} cargando={isFetching}>{t('common.retry')}</Button>
      </div>
    )
  }

  const asociados = new Set(s.asociaciones.map((a) => a.incidenteId))
  const elegibles = (incidentes.data?.contenido ?? []).filter((i) => !FINALES.includes(i.estado) && !asociados.has(i.id))
  const cerrar = () => { setAccion(null); setIncidenteId('') }
  const hecho = (clave: string) => { setAviso(t(clave)) }
  const abrir = (a: Accion) => { setAviso(null); setAccion(a) } // un aviso de exito anterior no debe persistir ante una accion nueva
  const procedencia = { identificadorExterno: s.identificadorExterno, fechaEvento: s.fechaEvento, recibidaAt: s.recibidaAt, severidadTecnica: s.severidadTecnica, hashOrigen: s.hashOrigen }
  const correoVisible = s.correo ? Object.fromEntries(Object.entries(s.correo).filter(([k, v]) => !(k.endsWith('Rspamd') && (v == null || (Array.isArray(v) && v.length === 0))))) : undefined
  const estado = s.estado
  const puedeAsociarAhora = puedeAsociar && estado !== 'DESCARTADA' && estado !== 'FALSO_POSITIVO'
  const hayAcciones = (puedeRevisar && estado !== 'ASOCIADA') || puedeAsociarAhora
  // H-13: retener un correo aceptado que sigue en la cola del gateway (el servidor vuelve a comprobar permiso, estado y entrega)
  const accionSmtp = (s.correo as { accionSmtp?: string } | null)?.accionSmtp
  const puedeRetener = s.fuenteTipo === 'CORREO' && tienePermiso('CORREO_RETENER') && !!accionSmtp && !['RECHAZAR', 'DESCARTAR', 'RETENER'].includes(accionSmtp)

  return (
    <div className="space-y-6">
      <BackButton fallback="/senales">{t('senales.detail.back')}</BackButton>
      <div className="space-y-2">
        <h1 className="break-words text-2xl font-semibold tracking-tight">{tituloSenal(s.titulo, s.fuenteTipo, t)}</h1>
        <div className="flex flex-wrap items-center gap-3 text-sm text-fg-muted">
          <EstadoSenalBadge estado={estado} />
          <span>{t(`senales.types.${s.fuenteTipo}`, { defaultValue: s.fuenteTipo })} · <span className="font-mono text-xs">{s.fuenteClave}</span></span>
        </div>
      </div>

      {aviso && <Alert tipo="ok">{aviso}</Alert>}

      <Seccion titulo={t('senales.detail.actions')}>
        {hayAcciones ? (
          <div className="flex flex-wrap gap-2">
            {puedeRevisar && estado === 'PENDIENTE' && <Button variante="secondary" onClick={() => abrir('revisar')}>{t('senales.detail.review')}</Button>}
            {puedeRevisar && (estado === 'PENDIENTE' || estado === 'REVISADA') && (
              <>
                <Button variante="secondary" onClick={() => abrir('descartar')}>{t('senales.detail.discard')}</Button>
                <Button variante="secondary" onClick={() => abrir('falso')}>{t('senales.detail.falsePositive')}</Button>
              </>
            )}
            {puedeRevisar && (estado === 'DESCARTADA' || estado === 'FALSO_POSITIVO') && <Button variante="secondary" onClick={() => abrir('reabrir')}>{t('senales.detail.reopen')}</Button>}
            {puedeAsociarAhora && <Button onClick={() => abrir('asociar')}>{t('senales.detail.associate')}</Button>}
          </div>
        ) : (
          <p className="text-sm text-fg-muted">{puedeRevisar || puedeAsociar ? t('senales.detail.noActionsAvailable') : t('senales.detail.noPermissionActions')}</p>
        )}
        {estado === 'ASOCIADA' && puedeRevisar && <p className="text-sm text-fg-muted">{t('senales.detail.assocNote')}</p>}
        {puedeRetener && (
          <Button variante="secondary" onClick={() => { setAviso(null); setRetener(true) }}>{t('mail.hold')}</Button>
        )}
      </Seccion>

      <Seccion titulo={t('senales.detail.provenance')} ayuda="procedencia" recurso={s.id} datos={procedencia}>
        <DatosTecnicos datos={procedencia} />
        {s.descripcion && <p className="whitespace-pre-wrap break-words text-sm">{descripcionVisible(s.descripcion)}</p>}
      </Seccion>

      {s.correo && (
        <Seccion titulo={t('senales.detail.emailTitle')} ayuda="correoTecnico" recurso={s.id} datos={correoVisible}>
          <p className="text-sm text-fg-muted">{t('senales.detail.emailNote')}</p>
          <DatosTecnicos datos={correoVisible ?? {}} />
          {s.adjuntos.length > 0 && (
            <div>
              <h3 className="mb-2 text-sm font-medium">{t('senales.detail.attachments')}</h3>
              <ul className="space-y-2">{s.adjuntos.map((a, i) => <li key={i} className="rounded-lg border border-line p-3"><DatosTecnicos datos={{ ...a }} /></li>)}</ul>
            </div>
          )}
        </Seccion>
      )}
      {s.fuenteTipo === 'CORREO' && (
        <Seccion titulo={t('mail.eval.title')}><EvaluacionCorreoPanel senalId={s.id} puedeVerIncidente={puedeVerIncidente} /></Seccion>
      )}
      {s.wazuh && <Seccion titulo={t('senales.detail.wazuhTitle')} ayuda="wazuhTecnico" recurso={s.id} datos={s.wazuh}><DatosTecnicos datos={s.wazuh} /></Seccion>}
      {(s.correo || s.wazuh) && !s.payloadOriginal && <Alert tipo="info">{t('senales.detail.restricted')}</Alert>}
      {s.payloadOriginal && <Seccion titulo={t('senales.detail.payload')} ayuda="datosOriginales" recurso={s.id} datos={s.payloadOriginal}><DatosTecnicos datos={s.payloadOriginal} /></Seccion>}

      <Seccion titulo={t('senales.detail.associations')} ayuda="incidentes" recurso={s.id}>
        {s.asociaciones.length === 0 ? <p className="text-sm text-fg-muted">{t('senales.detail.noAssociations')}</p> : (
          <ul className="space-y-3">
            {s.asociaciones.map((a) => (
              <li key={a.incidenteId} className="flex flex-wrap items-start justify-between gap-3 rounded-lg border border-line p-3 text-sm">
                <div className="min-w-0 space-y-1">
                  {a.incidenteCodigo ? (
                    <p className="font-medium">{puedeVerIncidente
                      ? <Link to={`/incidentes/${a.incidenteId}`} className="text-accent hover:underline">{a.incidenteCodigo}</Link> : a.incidenteCodigo}
                      {' '}<span className="break-words font-normal">{a.incidenteTitulo}</span></p>
                  ) : <p className="text-fg-muted">{t('senales.detail.incidentRestricted')}</p>}
                  {a.motivo && <p className="break-words text-fg-muted">{t('senales.detail.reason')}: {a.motivo}</p>}
                  <p className="text-xs text-fg-muted">{t('senales.detail.linkedAt')}: {fechaHora(a.vinculadaAt)}</p>
                </div>
                {puedeAsociar && <Button variante="secondary" aria-label={`${t('senales.detail.unlink')}: ${a.incidenteCodigo ?? a.incidenteId}`} onClick={() => { setAviso(null); setAccion({ desasociar: a }) }}>{t('senales.detail.unlink')}</Button>}
              </li>
            ))}
          </ul>
        )}
      </Seccion>

      <Seccion titulo={t('senales.detail.history')} ayuda="historial" recurso={s.id}>
        {s.historial.length === 0 ? <p className="text-sm text-fg-muted">{t('senales.detail.noHistory')}</p> : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[32rem] text-left text-sm">
              <thead className="text-fg-muted"><tr>
                <th scope="col" className="py-2 pr-4 font-medium">{t('senales.detail.histDate')}</th>
                <th scope="col" className="py-2 pr-4 font-medium">{t('senales.detail.histAction')}</th>
                <th scope="col" className="py-2 pr-4 font-medium">{t('senales.detail.histReason')}</th>
              </tr></thead>
              <tbody className="divide-y divide-line">
                {s.historial.map((h, i) => (
                  <tr key={i}>
                    <td className="whitespace-nowrap py-2 pr-4 text-fg-muted">{fechaHora(h.fecha)}</td>
                    <td className="py-2 pr-4">{t(`senales.detail.actionNames.${h.accion}`, { defaultValue: accionAuditoria(h.accion, t) })}<span className="block font-mono text-xs text-fg-muted">{h.accion}</span></td>
                    <td className="whitespace-pre-wrap break-words py-2 pr-4">{h.motivo ?? t('common.none')}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Seccion>

      {accion === 'revisar' && (
        <MotivoDialog titulo={t('senales.detail.review')} etiqueta={t('senales.detail.note')} obligatorio={false} confirmar={t('senales.detail.confirm')} alCerrar={cerrar}
          onConfirmar={async (n) => { await revisar.mutateAsync({ id: s.id, nota: n || undefined }); hecho('senales.detail.done') }} />
      )}
      {accion === 'descartar' && (
        <MotivoDialog titulo={t('senales.detail.discard')} etiqueta={t('senales.detail.reason')} obligatorio confirmar={t('senales.detail.confirm')} alCerrar={cerrar}
          onConfirmar={async (m) => { await descartar.mutateAsync({ id: s.id, motivo: m }); hecho('senales.detail.done') }} />
      )}
      {accion === 'falso' && (
        <MotivoDialog titulo={t('senales.detail.falsePositive')} etiqueta={t('senales.detail.reason')} obligatorio confirmar={t('senales.detail.confirm')} alCerrar={cerrar}
          onConfirmar={async (m) => { await falso.mutateAsync({ id: s.id, motivo: m }); hecho('senales.detail.done') }} />
      )}
      {accion === 'reabrir' && (
        <MotivoDialog titulo={t('senales.detail.reopen')} etiqueta={t('senales.detail.reason')} obligatorio confirmar={t('senales.detail.confirm')} alCerrar={cerrar}
          onConfirmar={async (m) => { await reabrir.mutateAsync({ id: s.id, motivo: m }); hecho('senales.detail.done') }} />
      )}
      {accion === 'asociar' && (
        <MotivoDialog titulo={t('senales.detail.associate')} etiqueta={t('senales.detail.reason')} obligatorio confirmar={t('senales.detail.confirm')} alCerrar={cerrar}
          validar={() => (incidenteId ? null : t('senales.detail.pickIncident'))}
          onConfirmar={async (m) => { await asociar.mutateAsync({ id: s.id, incidenteId, motivo: m }); hecho('senales.detail.associated') }}>
          {incidentes.isError && <Alert tipo="error">{t('senales.detail.incidentsError')}</Alert>}
          {incidentes.isPending && <p className="text-sm text-fg-muted" role="status">{t('common.loading')}</p>}
          {incidentes.data && elegibles.length === 0 && <p className="text-sm text-fg-muted">{t('senales.detail.noIncidents')}</p>}
          {elegibles.length > 0 && (
            <div className="space-y-1.5">
              <label htmlFor="sel-incidente" className="block text-sm font-medium">{t('senales.detail.chooseIncident')}</label>
              <select id="sel-incidente" value={incidenteId} onChange={(e) => setIncidenteId(e.target.value)} className="h-10 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm">
                <option value="">{t('senales.detail.pickIncident')}</option>
                {elegibles.map((i) => <option key={i.id} value={i.id}>{i.codigo} — {i.titulo}</option>)}
              </select>
            </div>
          )}
        </MotivoDialog>
      )}
      {retener && (
        <MotivoDialog titulo={t('mail.dialog.retener')} etiqueta={t('senales.detail.reason')} obligatorio confirmar={t('senales.detail.confirm')}
          alCerrar={() => setRetener(false)} onConfirmar={async (m) => { await correoApi.retener(s.id, m); hecho('mail.done.retener') }} />
      )}
      {accion && typeof accion === 'object' && (
        <MotivoDialog titulo={t('senales.detail.unlink')} etiqueta={t('senales.detail.reason')} obligatorio confirmar={t('senales.detail.confirm')} alCerrar={cerrar}
          onConfirmar={async (m) => { await desasociar.mutateAsync({ id: s.id, incidenteId: accion.desasociar.incidenteId, motivo: m }); hecho('senales.detail.unlinked') }} />
      )}
    </div>
  )
}
