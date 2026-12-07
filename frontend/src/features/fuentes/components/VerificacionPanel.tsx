import { CheckCircle2, MinusCircle, XCircle } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import type { Paso, VerificacionGateway, VerificacionWazuh } from '../types'

/** Pasos de una verificacion de solo lectura: estado y codigo cerrado del servidor (nunca texto remoto). */
function Pasos({ pasos, grupo }: { pasos: Paso[]; grupo: 'wazuh' | 'gateway' }) {
  const { t } = useTranslation()
  return (
    <ul className="space-y-1.5 text-sm">
      {pasos.map((p) => (
        <li key={p.paso} className="flex items-start gap-2">
          {p.estado === 'OK' ? <CheckCircle2 className="mt-0.5 size-4 shrink-0 text-ok" aria-hidden />
            : p.estado === 'FALLO' ? <XCircle className="mt-0.5 size-4 shrink-0 text-danger" aria-hidden />
              : <MinusCircle className="mt-0.5 size-4 shrink-0 text-fg-muted" aria-hidden />}
          <span>
            <span className="font-medium">{t(`sources.verify.steps.${grupo}.${p.paso}`, { defaultValue: p.paso })}</span>
            {': '}{t(`sources.verify.status.${p.estado}`)}
            {p.codigo && <span className="ml-1 font-mono text-xs text-fg-muted">({p.codigo})</span>}
          </span>
        </li>
      ))}
    </ul>
  )
}

export function PanelWazuh({ nombre, r }: { nombre: string; r: VerificacionWazuh }) {
  const { t } = useTranslation()
  const ok = r.vinculacion === 'DEDICADA_VERIFICADA' || r.vinculacion === 'COMPARTIDA'
  return (
    <section aria-labelledby="ver-wz" className="space-y-4 rounded-xl border border-line bg-surface p-5">
      <div>
        <h2 id="ver-wz" className="text-base font-semibold">{t('sources.verify.title', { nombre })}</h2>
        <p className="text-sm text-fg-muted">{t('sources.verify.readOnly')}</p>
      </div>
      <Pasos pasos={r.pasos} grupo="wazuh" />
      {(r.instancia || r.versionIndexer || r.versionManager) && (
        <p className="text-sm text-fg-muted">
          {r.instancia && <span className="mr-3">{t('sources.verify.instance')}: <span className="font-mono">{r.instancia}</span></span>}
          {r.versionIndexer && <span className="mr-3">{t('sources.verify.indexerVersion', { version: r.versionIndexer })}</span>}
          {r.versionManager && <span>{t('sources.verify.managerVersion', { version: r.versionManager })}</span>}
        </p>
      )}
      <Alert tipo={ok ? 'info' : 'error'}>{t(`sources.verify.link.${r.vinculacion}`)}</Alert>
      {r.agentes.length > 0 ? (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[36rem] text-left text-sm">
            <caption className="mb-2 text-left font-medium">{t('sources.verify.agents', { count: r.agentes.length })}</caption>
            <thead className="border-b border-line text-fg-muted">
              <tr>
                <th scope="col" className="px-3 py-2 font-medium">{t('sources.verify.colId')}</th>
                <th scope="col" className="px-3 py-2 font-medium">{t('sources.verify.colName')}</th>
                <th scope="col" className="px-3 py-2 font-medium">{t('sources.verify.colOs')}</th>
                <th scope="col" className="px-3 py-2 font-medium">{t('sources.verify.colStatus')}</th>
                <th scope="col" className="px-3 py-2 font-medium">{t('sources.verify.colAuthorized')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {r.agentes.map((a) => (
                <tr key={a.id}>
                  <td className="px-3 py-2 font-mono text-xs">{a.id}</td>
                  <td className="px-3 py-2">{a.nombre ?? '—'}</td>
                  <td className="px-3 py-2">{a.sistemaOperativo ?? '—'}</td>
                  <td className="px-3 py-2">{a.estado ?? '—'}</td>
                  <td className="px-3 py-2">{a.incorporable ? t('sources.verify.incorporable') : t('sources.verify.notIncorporable')}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="mt-2 text-sm"><Link className="font-semibold text-brand underline-offset-2 hover:underline" to="/integraciones/agentes">{t('sources.verify.goAgents')}</Link></p>
        </div>
      ) : (
        <p className="text-sm text-fg-muted">{t('sources.verify.agentsNone')}</p>
      )}
      {r.agentesNoAutorizados > 0 && <p className="text-sm text-fg-muted">{t('sources.verify.hidden', { count: r.agentesNoAutorizados })}</p>}
    </section>
  )
}

export function PanelGateway({ nombre, r }: { nombre: string; r: VerificacionGateway }) {
  const { t } = useTranslation()
  return (
    <section aria-labelledby="ver-gw" className="space-y-4 rounded-xl border border-line bg-surface p-5">
      <div>
        <h2 id="ver-gw" className="text-base font-semibold">{t('sources.gateway.title', { nombre })}</h2>
        <p className="text-sm text-fg-muted">{t('sources.gateway.readOnly')}</p>
      </div>
      <Alert tipo={r.estado === 'OPERATIVO' ? 'ok' : r.estado === 'DEGRADADO' || r.estado === 'DNS_NO_VALIDO' ? 'error' : 'info'}>
        <span className="block font-medium">{t(`sources.gateway.state.${r.estado}`)}</span>
      </Alert>
      <Pasos pasos={r.pasos} grupo="gateway" />
      <div className="space-y-1 text-sm text-fg-muted">
        {r.perfil === 'PRIVADO' ? (
          <p>{t('sources.gateway.privateProfile', { dominio: r.dominio ?? '—' })}{r.gatewayHost ? ` (${r.gatewayHost})` : ''}</p>
        ) : (
          <>
            {r.dominio && r.gatewayHost && <p>{t('sources.gateway.dnsHelp', { dominio: r.dominio, gateway: r.gatewayHost })}</p>}
            <p>{r.registrosMx.length > 0 ? t('sources.gateway.mx', { lista: r.registrosMx.join(', ') }) : t('sources.gateway.noMx')}</p>
          </>
        )}
        <p>{r.ultimaComunicacion ? t('sources.gateway.lastComm', { fecha: fechaHora(r.ultimaComunicacion) }) : t('sources.gateway.noComm')}</p>
        <p>{r.ultimoEvento ? t('sources.gateway.lastEvent', { fecha: fechaHora(r.ultimoEvento) }) : t('sources.gateway.noEvents')}</p>
        <p>{t('sources.gateway.recent', { count: r.eventosRecientes, horas: r.horasVentana })}</p>
      </div>
    </section>
  )
}

const GUIA_WAZUH = [
  ['quickstart', 'https://documentation.wazuh.com/current/quickstart.html'],
  ['install', 'https://documentation.wazuh.com/current/installation-guide/index.html'],
  ['agentWindows', 'https://documentation.wazuh.com/current/installation-guide/wazuh-agent/wazuh-agent-package-windows.html'],
  ['deployVars', 'https://documentation.wazuh.com/current/user-manual/agent/agent-enrollment/deployment-variables/deployment-variables-windows.html'],
  ['groups', 'https://documentation.wazuh.com/current/user-manual/reference/centralized-configuration.html'],
  ['defender', 'https://documentation.wazuh.com/current/user-manual/capabilities/malware-detection/win-defender-logs-collection.html'],
  ['apiRbac', 'https://documentation.wazuh.com/current/user-manual/api/rbac/index.html'],
  ['certificates', 'https://documentation.wazuh.com/current/user-manual/wazuh-dashboard/certificates.html'],
] as const
const GUIA_GATEWAY = [
  ['smtpMx', 'https://www.rfc-editor.org/rfc/rfc5321'],
  ['spf', 'https://www.rfc-editor.org/rfc/rfc7208'],
  ['dkim', 'https://www.rfc-editor.org/rfc/rfc6376'],
  ['dmarc', 'https://www.rfc-editor.org/rfc/rfc7489'],
] as const

/** Preparacion previa (fuera de IncideSec): enlaces oficiales verificados el 2026-11-13 y responsabilidades. */
export function GuiaPreparacion() {
  const { t } = useTranslation()
  const lista = (items: readonly (readonly [string, string])[]) => (
    <ul className="list-disc space-y-1 pl-5">
      {items.map(([k, url]) => (
        <li key={k}><a className="text-brand underline underline-offset-2" href={url} target="_blank" rel="noopener noreferrer">{t(`sources.guide.links.${k}`)}</a></li>
      ))}
    </ul>
  )
  return (
    <section aria-labelledby="fu-guia" className="space-y-3 rounded-xl border border-line bg-surface p-5 text-sm">
      <h2 id="fu-guia" className="text-base font-semibold">{t('sources.guide.title')}</h2>
      <details className="space-y-2">
        <summary className="cursor-pointer font-medium">{t('sources.guide.gatewayTitle')}</summary>
        <p className="text-fg-muted">{t('sources.guide.gatewayText')}</p>
        <ol className="list-decimal space-y-1 pl-5 text-fg-muted">
          {(['g1', 'g2', 'g3', 'g4', 'g5'] as const).map((k) => <li key={k}>{t(`sources.guide.gatewaySteps.${k}`)}</li>)}
        </ol>
        {lista(GUIA_GATEWAY)}
      </details>
      <details className="space-y-2">
        <summary className="cursor-pointer font-medium">{t('sources.guide.wazuhTitle')}</summary>
        <p className="text-fg-muted">{t('sources.guide.wazuhText')}</p>
        <ol className="list-decimal space-y-1 pl-5 text-fg-muted">
          {(['w1', 'w2', 'w3', 'w4', 'w5', 'w6'] as const).map((k) => <li key={k}>{t(`sources.guide.wazuhSteps.${k}`)}</li>)}
        </ol>
        {lista(GUIA_WAZUH)}
      </details>
      <p className="text-fg-muted">{t('sources.guide.nexo')}</p>
    </section>
  )
}
