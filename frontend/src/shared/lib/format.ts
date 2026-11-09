import i18n from '@/i18n'

/** Fechas con Intl segun el idioma activo; se llama durante el render, asi se actualiza al cambiar ES <-> EN. */
export function fechaHora(iso: string): string {
  return new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso))
}
