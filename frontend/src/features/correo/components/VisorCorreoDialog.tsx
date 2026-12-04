import { estadoDeRetenido, faseDeRetenido } from '../lib/estadoCorreo'
import { EstadoCorreoBadge } from './EstadoCorreoBadge'
import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Modal } from '@/features/fuentes/components/Modal'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { correoApi } from '../api/correoApi'
import { documentoAislado } from '../lib/htmlSeguro'
import { leerMotivoTecnico } from '../lib/motivoTecnico'
import type { RetenidoCorreo } from '../types'

const CODIGOS_CONOCIDOS = new Set(['NO_EN_COLA', 'MENSAJE_DISTINTO', 'ORDEN_INVALIDA', 'POSTQUEUE_NO_DISPONIBLE', 'POSTCAT_NO_EJECUTABLE', 'FALLO_POSTCAT',
  'FORMATO_POSTCAT_DESCONOCIDO', 'MENSAJE_DEMASIADO_GRANDE'])

/**
 * Visor seguro de UN correo retenido (D). El contenido lo lee el gateway de la cola de Postfix bajo demanda y llega a esta ventana sin pasar por la
 * base de datos. Es NO CONFIABLE: el texto se muestra como texto, el HTML solo si la persona lo pide y dentro de un iframe aislado y saneado, las URLs
 * se listan sin enlace (nunca se abren solas) y de los adjuntos solo hay metadatos. Una tecla o clic aqui no ejecuta nada en Postfix.
 */
export function VisorCorreoDialog({ retenido, alCerrar }: { retenido: RetenidoCorreo; alCerrar: () => void }) {
  const { t } = useTranslation()
  const [id, setId] = useState<string | null>(null)
  const [errorPedido, setErrorPedido] = useState<unknown>(null)
  const [verHtml, setVerHtml] = useState(false)
  const [intento, setIntento] = useState(0)
  const pedido = useRef(-1)

  // Una sola solicitud por intento (cada consulta queda auditada). Sin funcion de limpieza: en desarrollo React (StrictMode) monta, desmonta y vuelve a montar el efecto,
  // y una limpieza que invalidara la respuesta dejaria la ventana esperando para siempre porque la segunda ejecucion no vuelve a pedir. Una respuesta de un intento
  // superado por «Volver a pedir» se descarta comparando el numero de intento vigente.
  useEffect(() => {
    if (pedido.current === intento) return
    pedido.current = intento
    const mio = intento
    setId(null)
    setErrorPedido(null)
    correoApi.solicitarContenido(retenido.senalId).then((s) => { if (pedido.current === mio) setId(s.id) }, (e: unknown) => { if (pedido.current === mio) setErrorPedido(e) })
  }, [intento, retenido.senalId])

  const consulta = useQuery({
    queryKey: ['correo', 'contenido', id],
    queryFn: () => correoApi.contenido(id as string),
    enabled: id != null,
    gcTime: 0,
    retry: false,
    refetchInterval: (q) => (q.state.data && ['LISTO', 'ERROR'].includes(q.state.data.estado) ? false : 2000),
  })
  const isc = leerMotivoTecnico(retenido.motivoTecnico)
  const estadoVisible = estadoDeRetenido(retenido, faseDeRetenido(retenido))
  const s = consulta.data
  const c = s?.contenido
  const fallo = errorPedido ?? consulta.error
  const reintentar = () => { setVerHtml(false); setIntento((n) => n + 1) }

  return (
    <Modal titulo={t('mail.viewer.title')} ancho="56rem" alCerrar={alCerrar}>
      <div className="mb-3"><EstadoCorreoBadge estado={estadoVisible.estado} entregado={estadoVisible.entregado} /></div>
      <dl className="grid gap-x-4 gap-y-1 text-sm sm:grid-cols-[10rem_1fr]">
        <dt className="text-fg-muted">{t('mail.queue')}</dt><dd className="font-mono">{retenido.smtpQueueId}</dd>
        <dt className="text-fg-muted">{t('mail.date')}</dt><dd>{fechaHora(retenido.fechaEvento)}</dd>
        {retenido.fuenteNombre && <><dt className="text-fg-muted">{t('mail.viewer.source')}</dt><dd>{retenido.fuenteNombre}</dd></>}
        <dt className="text-fg-muted">{t('mail.postfixHeld')}</dt><dd>{t('mail.heldYes')}</dd>
        {(isc.puntuacionIsc != null || isc.indicadores.length > 0) && <><dt className="text-fg-muted">{t('mail.techIndicators')}</dt><dd className="break-words">{isc.puntuacionIsc != null ? `${t('mail.iscScore')} ${isc.puntuacionIsc}` : ''}{isc.indicadores.length ? ` · ${isc.indicadores.join(', ')}` : ''}</dd></>}
        {(retenido.accionRspamd != null || retenido.puntuacionRspamd != null) && <><dt className="text-fg-muted">{t('mail.rspamdProposed')}</dt>
          <dd>{retenido.accionRspamd ?? '—'}{retenido.puntuacionRspamd != null ? ` · ${retenido.puntuacionRspamd}` : ''}</dd></>}
        {retenido.motivoTecnico && <><dt className="text-fg-muted">{t('mail.techDetail')}</dt><dd className="break-all font-mono text-xs">{retenido.motivoTecnico}</dd></>}
        {retenido.politica && <><dt className="text-fg-muted">{t('mail.policyApplied')}</dt><dd className="break-all">{retenido.politica.replace(/^POLITICA /, '')}</dd></>}
      </dl>

      <Alert tipo="info">{t('mail.viewer.untrusted')}</Alert>

      {!fallo && (!s || s.estado === 'PENDIENTE' || s.estado === 'EN_PROCESO') && (
        <p role="status" className="text-fg-muted">{s?.estado === 'EN_PROCESO' ? t('mail.viewer.reading') : t('mail.viewer.waiting')}</p>
      )}
      {fallo != null && (
        <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>
          {errorPedido == null && consulta.error != null ? t('mail.viewer.expired') : mensajeDeError(fallo, t).texto}
        </Alert>
      )}
      {s?.estado === 'ERROR' && (
        <Alert tipo="error">{t(CODIGOS_CONOCIDOS.has(s.codigo ?? '') ? `mail.viewer.errors.${s.codigo}` : 'mail.viewer.errors.OTRO', { codigo: s.codigo ?? '' })}</Alert>
      )}
      {(fallo != null || s?.estado === 'ERROR') && <Button variante="secondary" onClick={reintentar}>{t('mail.viewer.retry')}</Button>}

      {c && (
        <div className="space-y-4">
          {c.truncado && <Alert tipo="info">{t('mail.viewer.truncated')}</Alert>}
          <section aria-labelledby="vc-cab" className="space-y-1">
            <h3 id="vc-cab" className="font-semibold">{t('mail.viewer.headers')}</h3>
            {Object.keys(c.cabeceras).length === 0 ? <p className="text-sm text-fg-muted">{t('mail.viewer.none')}</p> : (
              <dl className="grid gap-x-4 gap-y-1 rounded-lg border border-line p-3 text-sm sm:grid-cols-[10rem_1fr]">
                {Object.entries(c.cabeceras).map(([k, v]) => <div key={k} className="contents"><dt className="font-mono text-xs text-fg-muted">{k}</dt><dd className="break-all">{v}</dd></div>)}
              </dl>
            )}
          </section>
          <section aria-labelledby="vc-txt" className="space-y-1">
            <h3 id="vc-txt" className="font-semibold">{t('mail.viewer.text')}</h3>
            {c.texto ? <pre className="max-h-72 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-line bg-surface-muted p-3 text-sm">{c.texto}</pre>
              : <p className="text-sm text-fg-muted">{t('mail.viewer.noText')}</p>}
          </section>
          {c.html && (
            <section aria-labelledby="vc-html" className="space-y-2">
              <h3 id="vc-html" className="font-semibold">{t('mail.viewer.html')}</h3>
              {!verHtml
                ? <Button variante="secondary" onClick={() => setVerHtml(true)}>{t('mail.viewer.showHtml')}</Button>
                : <>
                  <p className="text-sm text-fg-muted">{t('mail.viewer.htmlNote')}</p>
                  {/* sandbox vacio = sin scripts, sin mismo origen, sin formularios, sin ventanas; el documento ya va saneado y con CSP default-src 'none' */}
                  <iframe title={t('mail.viewer.htmlFrame')} sandbox="" referrerPolicy="no-referrer" srcDoc={documentoAislado(c.html)}
                    className="h-80 w-full rounded-lg border border-line bg-white" />
                </>}
            </section>
          )}
          <section aria-labelledby="vc-url" className="space-y-1">
            <h3 id="vc-url" className="font-semibold">{t('mail.viewer.urls', { n: c.urls.length })}</h3>
            <p className="text-sm text-fg-muted">{t('mail.viewer.urlsNote')}</p>
            {c.urls.length > 0 && <ul className="max-h-40 space-y-1 overflow-auto rounded-lg border border-line p-3">
              {c.urls.map((u) => <li key={u}><code className="break-all text-xs">{u}</code></li>)}</ul>}
          </section>
          <section aria-labelledby="vc-adj" className="space-y-1">
            <h3 id="vc-adj" className="font-semibold">{t('mail.viewer.attachments', { n: c.adjuntos.length })}</h3>
            <p className="text-sm text-fg-muted">{t('mail.viewer.attachmentsNote')}</p>
            {c.adjuntos.length > 0 && <ul className="space-y-1 rounded-lg border border-line p-3 text-sm">
              {c.adjuntos.map((a, i) => <li key={`${a.nombre}-${i}`}><span className="break-all font-mono text-xs">{a.nombre}</span> · {a.tipo ?? '—'} · {a.tamano} B</li>)}</ul>}
          </section>
        </div>
      )}
      <div className="flex justify-end"><Button variante="secondary" onClick={alCerrar}>{t('mail.viewer.close')}</Button></div>
    </Modal>
  )
}
