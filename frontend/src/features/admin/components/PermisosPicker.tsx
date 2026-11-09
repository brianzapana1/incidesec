import { Lock } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { descripcionPermiso, etiquetaPermiso, moduloDe as modulo } from '../permisosEtiquetas'
import type { Permiso } from '../types'

/** Orden de los modulos en pantalla; los desconocidos (permisos nuevos del backend) van al final. */
const ORDEN = ['USUARIOS', 'ROLES', 'INCIDENTES', 'RIESGOS', 'EVIDENCIAS', 'ORGANIZACION', 'SEGURIDAD', 'AUDITORIA']

interface Props {
  catalogo: Permiso[]
  seleccion: string[]
  alCambiar: (nueva: string[]) => void
  /** Permisos que el actor puede otorgar (los que el tiene). El servidor lo exige (ELEVACION_NO_PERMITIDA); aqui solo se evita ofrecerlo. */
  otorgables: (codigo: string) => boolean
  deshabilitado?: boolean
}

export function PermisosPicker({ catalogo, seleccion, alCambiar, otorgables, deshabilitado }: Props) {
  const { t } = useTranslation()
  const mapa = new Map<string, Permiso[]>()
  for (const p of catalogo) mapa.set(modulo(p.codigo), [...(mapa.get(modulo(p.codigo)) ?? []), p])
  const rango = (m: string) => (ORDEN.includes(m) ? ORDEN.indexOf(m) : ORDEN.length)
  const grupos = Array.from(mapa.entries()).sort((a, b) => rango(a[0]) - rango(b[0]))
  // Permisos del rol que el catalogo ya no ofrece: se muestran aparte (no son delegables ni se confunden con los disponibles).
  const fuera = seleccion.filter((c) => !catalogo.some((p) => p.codigo === c))
  return (
    <div className="space-y-4">
      {grupos.map(([mod, permisos]) => (
        <fieldset key={mod} className="rounded-lg border border-line p-3">
          <legend className="px-1 text-sm font-semibold">{t(`admin.modules.${mod}`, { defaultValue: mod })}</legend>
          <ul className="grid gap-1.5 sm:grid-cols-2">
            {permisos.map((p) => {
              const marcado = seleccion.includes(p.codigo)
              const noDelegable = !otorgables(p.codigo) // tampoco se puede quitar un permiso que el actor no posee
              const bloqueado = deshabilitado || noDelegable
              return (
                <li key={p.codigo}>
                  <label className="flex items-start gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={marcado}
                      disabled={bloqueado}
                      onChange={() => alCambiar(marcado ? seleccion.filter((c) => c !== p.codigo) : [...seleccion, p.codigo])}
                      className="mt-0.5 size-4 accent-brand"
                    />
                    <span className="min-w-0">
                      <span className="block font-medium">{etiquetaPermiso(t, p.codigo)}</span>
                      <span className="block text-fg-muted">{descripcionPermiso(t, p.codigo, p.descripcion)}</span>
                      <span className="block break-all font-mono text-[11px] text-fg-muted/80" title={p.codigo}>{p.codigo}</span>
                      {noDelegable && !deshabilitado && (
                        <span className="mt-0.5 flex items-center gap-1 text-xs text-warn">
                          <Lock className="size-3" aria-hidden />{t(marcado ? 'admin.roles.assignedNotDelegable' : 'admin.roles.notDelegable')}
                        </span>
                      )}
                    </span>
                  </label>
                </li>
              )
            })}
          </ul>
        </fieldset>
      ))}
      {fuera.length > 0 && (
        <fieldset className="rounded-lg border border-dashed border-line p-3">
          <legend className="px-1 text-sm font-semibold">{t('admin.roles.notInCatalog')}</legend>
          <ul className="flex flex-wrap gap-1.5">{fuera.map((c) => <li key={c} className="rounded-md border border-line bg-surface-2 px-2 py-0.5 font-mono text-xs">{c}</li>)}</ul>
        </fieldset>
      )}
    </div>
  )
}
