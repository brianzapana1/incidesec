import type { TFunction } from 'i18next'

/**
 * Nombre legible de un codigo de auditoria (CORREO_EVALUACION_INCIERTA -> «Evaluación sin veredicto…»). Si el codigo no esta en el catalogo se humaniza
 * («Usuario creado» a partir de USUARIO_CREADO): nunca se oculta. El codigo original se conserva y se muestra como detalle tecnico.
 */
export function accionAuditoria(codigo: string, t: TFunction): string {
  const catalogo = t(`admin.audit.actions.${codigo}`, { defaultValue: '' })
  if (catalogo) return catalogo
  const texto = codigo.toLowerCase().replace(/_/g, ' ')
  return texto.charAt(0).toUpperCase() + texto.slice(1)
}
