import type { TFunction } from 'i18next'
import type { Notificacion } from '../api/notificacionesApi'

/**
 * Titulo y descripcion DETERMINISTAS (sin Nexo) de un aviso a partir de los datos reales y autorizados que el servidor guardo al emitirlo (codigo del incidente, equipo, motivo,
 * clasificacion...). Un aviso emitido antes de esta mejora no trae datos: se devuelve null y la pagina usa el texto generico del subtipo (no se reescribe el historial).
 * Nunca se inventa un dato ausente: sin equipo se dice «un equipo supervisado»; sin codigo, «un incidente».
 */
export interface TextoAviso { titulo: string; detalle: string }

export function textoDeAviso(n: Pick<Notificacion, 'subtipo' | 'datos' | 'equipo'>, t: TFunction): TextoAviso | null {
  const d = n.datos ?? {}
  if (Object.keys(d).length === 0) return null
  const incidente = d.codigo ? t('notif.tpl.incidentRef', { codigo: d.codigo }) : t('notif.tpl.anIncident')
  const equipo = d.equipo || n.equipo ? t('notif.tpl.host', { equipo: d.equipo || n.equipo }) : t('notif.tpl.anyHost')
  switch (n.subtipo) {
    case 'INCIDENTE_AUTOMATICO':
      if (d.motivo === 'FALLOS_AUTENTICACION_REPETIDOS') return { titulo: t('notif.tpl.auth.title'), detalle: t('notif.tpl.auth.body', { equipo, incidente }) }
      if (d.motivo === 'DEFENDER_DETECCION') {
        return { titulo: t('notif.tpl.av.title'), detalle: d.amenaza ? t('notif.tpl.av.bodyThreat', { amenaza: d.amenaza, equipo, incidente }) : t('notif.tpl.av.body', { equipo, incidente }) }
      }
      return { titulo: t('notif.tpl.wazuh.title'), detalle: t('notif.tpl.wazuh.body', { equipo, incidente }) }
    case 'INCIDENTE_REGISTRADO':
      return { titulo: t('notif.tpl.registered.title'), detalle: t('notif.tpl.registered.body', { incidente }) }
    case 'INCIDENTE_ASIGNADO':
      return { titulo: t('notif.tpl.assigned.title'), detalle: t('notif.tpl.assigned.body', { incidente }) }
    case 'CORREO_RETENIDO': {
      const causa = d.motivo === 'INTERNO_NO_VERIFICABLE' ? 'INTERNO_NO_VERIFICABLE' : d.motivo === 'POLITICA_RETENER' ? 'POLITICA' : d.clasificacion
      const clave = causa && ['PHISHING', 'SPAM', 'ABSTIENE', 'INTERNO_NO_VERIFICABLE', 'POLITICA'].includes(causa) ? causa : 'GENERIC'
      return { titulo: t('notif.tpl.held.title'), detalle: t(`notif.tpl.held.body.${clave}`) }
    }
    case 'LIBERACION_DECIDIDA':
      return d.aprobada === 'true'
        ? { titulo: t('notif.tpl.release.approvedTitle'), detalle: t('notif.tpl.release.approvedBody') }
        : { titulo: t('notif.tpl.release.rejectedTitle'), detalle: t('notif.tpl.release.rejectedBody') }
    default:
      return null
  }
}
