import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { useState } from 'react'
import { Button } from '@/shared/ui/Button'
import { ConfirmarDialog } from '@/shared/ui/ConfirmarDialog'
import { plataformaApi } from '../api/plataformaApi'

/**
 * SUPERADMIN: confirmar la PROPIEDAD de instalaciones Wazuh declaradas dedicadas y ya verificadas por la organizacion (6A). Solo
 * metadatos tecnicos (organizacion, fuente, instancia, cluster): nunca alertas, incidentes ni credenciales. El servidor exige que la
 * prueba no haya cambiado y que ninguna otra organizacion tenga acceso a la instancia.
 */
export function DedicadasWazuh() {
  const { t } = useTranslation()
  const qc = useQueryClient()
  const lista = useQuery({ queryKey: ['plataforma', 'dedicadas'], queryFn: plataformaApi.dedicadas, retry: false })
  type Accion = 'confirmar' | 'retirar' | 'descartar'
  type Pedido = { id: string; tipo: Accion; instancia: string; clusterUuid: string; organizacion: string; fuente: string; modalidad: string }
  const [pedido, setPedido] = useState<Pedido | null>(null)
  const accion = useMutation({
    mutationFn: (a: { id: string; tipo: Accion; instancia: string; clusterUuid: string }) =>
      a.tipo === 'confirmar' ? plataformaApi.confirmarDedicada(a.id, a.instancia, a.clusterUuid)
        : a.tipo === 'retirar' ? plataformaApi.retirarDedicada(a.id) : plataformaApi.descartarAcceso(a.id),
    onSettled: () => void qc.invalidateQueries({ queryKey: ['plataforma', 'dedicadas'] }),
    onSuccess: () => setPedido(null),
  })
  // decision de confianza: dialogo propio con los datos de la instalacion antes de cada accion (auditoria B11); un fallo se muestra dentro del dialogo
  const hacer = (a: Pedido) => { accion.reset(); setPedido(a) }
  return (
    <section aria-labelledby="plat-wz" className="space-y-2">
      <h2 id="plat-wz" className="text-lg font-semibold">{t('plat.wazuh.title')}</h2>
      <p className="text-sm text-fg-muted">{t('plat.wazuh.help')}</p>
      {lista.isError && <Alert tipo="error">{mensajeDeError(lista.error, t).texto}</Alert>}
      {lista.data && lista.data.length === 0 && <p className="text-sm text-fg-muted">{t('plat.wazuh.empty')}</p>}
      {lista.data && lista.data.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-line">
          <table className="w-full min-w-[44rem] text-sm">
            <thead className="bg-surface-2 text-left">
              <tr>
                <th scope="col" className="px-3 py-2">{t('plat.orgName')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.wazuh.source')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.wazuh.instance')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.wazuh.verified')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.state')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.actions')}</th>
              </tr>
            </thead>
            <tbody>
              {lista.data.map((d) => (
                <tr key={d.fuenteId} className="border-t border-line">
                  <td className="px-3 py-2 break-words">{d.organizacion}</td>
                  <td className="px-3 py-2 break-words">{d.fuente}<span className="block text-xs text-fg-muted">{t(`plat.wazuh.mode.${d.modalidad}`)}{d.activa ? '' : ` · ${t('plat.wazuh.inactive')}`}</span></td>
                  <td className="px-3 py-2 font-mono text-xs">{d.instancia}<span className="block text-fg-muted">{d.clusterUuid}</span></td>
                  <td className="px-3 py-2">{d.verificadaAt ? fechaHora(d.verificadaAt) : '—'}</td>
                  <td className="px-3 py-2">{d.confirmada ? t('plat.wazuh.confirmed') : t('plat.wazuh.pending')}</td>
                  <td className="space-x-1 px-3 py-2 whitespace-nowrap">
                    {d.confirmada && <Button variante="danger" className="h-8 px-2" disabled={accion.isPending} onClick={() => hacer({ id: d.fuenteId, tipo: 'retirar', instancia: d.instancia, clusterUuid: d.clusterUuid, organizacion: d.organizacion, fuente: d.fuente, modalidad: d.modalidad })}>{t('plat.wazuh.withdraw')}</Button>}
                    {!d.confirmada && d.modalidad === 'DEDICADA' && d.verificadaAt && <Button variante="secondary" className="h-8 px-2" disabled={accion.isPending} onClick={() => hacer({ id: d.fuenteId, tipo: 'confirmar', instancia: d.instancia, clusterUuid: d.clusterUuid, organizacion: d.organizacion, fuente: d.fuente, modalidad: d.modalidad })}>{t('plat.wazuh.confirm')}</Button>}
                    {!d.activa && d.verificadaAt && <Button variante="secondary" className="h-8 px-2" disabled={accion.isPending} onClick={() => hacer({ id: d.fuenteId, tipo: 'descartar', instancia: d.instancia, clusterUuid: d.clusterUuid, organizacion: d.organizacion, fuente: d.fuente, modalidad: d.modalidad })}>{t('plat.wazuh.discard')}</Button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {pedido && (
        <ConfirmarDialog titulo={t(`plat.wazuh.dialog.${pedido.tipo}.title`)} peligro={pedido.tipo !== 'confirmar'} cargando={accion.isPending}
          casilla={pedido.tipo === 'confirmar' ? t('plat.wazuh.dialog.confirmar.check') : undefined}
          etiquetaConfirmar={pedido.tipo === 'confirmar' ? t('plat.wazuh.confirm') : pedido.tipo === 'retirar' ? t('plat.wazuh.withdraw') : t('plat.wazuh.discard')}
          error={accion.isError ? mensajeDeError(accion.error, t).texto : null} alConfirmar={() => accion.mutate(pedido)} alCancelar={() => setPedido(null)}>
          <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 rounded-lg bg-surface-2 p-3">
            <dt className="text-fg-muted">{t('plat.orgName')}</dt><dd className="break-words">{pedido.organizacion}</dd>
            <dt className="text-fg-muted">{t('plat.wazuh.source')}</dt><dd className="break-words">{pedido.fuente}</dd>
            <dt className="text-fg-muted">{t('plat.wazuh.instance')}</dt><dd className="font-mono text-xs break-all">{pedido.instancia}</dd>
            <dt className="text-fg-muted">{t('plat.wazuh.modality')}</dt><dd>{t(`plat.wazuh.mode.${pedido.modalidad}`)}</dd>
          </dl>
          <p>{t(`plat.wazuh.ask.${pedido.tipo}`)}</p>
          {pedido.tipo === 'confirmar' && <p className="text-fg-muted">{t('plat.wazuh.dialog.confirmarNota')}</p>}
        </ConfirmarDialog>
      )}
    </section>
  )
}
