/** Evento de interfaz: pide al asistente flotante abrirse y enviar UNA pregunta (p. ej. las sugerencias de Inicio). Sin navegar a otra pantalla. */
export const EVENTO_PREGUNTAR_NEXO = 'incidesec:preguntar-nexo'

export function preguntarANexo(pregunta: string): void {
  window.dispatchEvent(new CustomEvent<string>(EVENTO_PREGUNTAR_NEXO, { detail: pregunta.slice(0, 2000) }))
}
