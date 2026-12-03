/** Oculta SOLO en pantalla las lineas «... Rspamd: no informada» que el backend guarda en la descripcion (el servidor de correo IncideSec nunca informa Rspamd). El dato guardado no cambia: forma parte del hash de deduplicacion. */
export function descripcionVisible(d: string): string {
  return d.split(/\r?\n/).filter((l) => !/^(Accion propuesta por Rspamd|Puntuacion Rspamd): no informada$/.test(l)).join('\n')
}
