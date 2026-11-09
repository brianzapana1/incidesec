import type { TFunction } from 'i18next'

/** Modulo de un permiso = prefijo del codigo (INCIDENTES_LEER -> INCIDENTES). */
export const moduloDe = (codigo: string) => codigo.split('_')[0]

/**
 * Etiqueta y descripcion amigables de un permiso, traducidas (`admin.perm.<CODIGO>.{label,desc}`).
 * El codigo tecnico sigue siendo el identificador interno; un codigo sin traduccion (permiso nuevo del backend)
 * cae al codigo y a la descripcion que entrega la API.
 */
export const etiquetaPermiso = (t: TFunction, codigo: string) => t(`admin.perm.${codigo}.label`, { defaultValue: codigo })
export const descripcionPermiso = (t: TFunction, codigo: string, respaldo: string) => t(`admin.perm.${codigo}.desc`, { defaultValue: respaldo })
/** Para chips fuera de su grupo: "Incidentes: Leer". */
export const etiquetaConModulo = (t: TFunction, codigo: string) =>
  `${t(`admin.modules.${moduloDe(codigo)}`, { defaultValue: moduloDe(codigo) })}: ${etiquetaPermiso(t, codigo)}`
