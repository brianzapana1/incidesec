import type { EvaluacionNexo } from '../registro/registroApi'

/** Memoria de la sesion del navegador: una sugerencia automatica por incidente (evita solicitudes duplicadas por renders, StrictMode o por volver a abrir el incidente). No persiste nada en el servidor. */
export const solicitadas = new Set<string>()
export const sugerencias = new Map<string, EvaluacionNexo>()

/** Solo para pruebas. */
export function reiniciarSugerenciasNexo() {
  solicitadas.clear()
  sugerencias.clear()
}
