/** Contratos de OrdenesCorreoDtos.java (H-13). EJECUTADA significa que Postfix acepto la orden; la entrega es entregaConfirmada. */
export type EstadoOrden = 'SOLICITADA' | 'APROBADA' | 'EN_PROCESO' | 'EJECUTADA' | 'FALLIDA' | 'RECHAZADA' | 'CANCELADA'
export type TipoOrden = 'LIBERAR' | 'RETENER'

export interface OrdenCorreo {
  id: string
  senalId: string
  fuenteId: string
  tipo: TipoOrden
  smtpQueueId: string
  estado: EstadoOrden
  motivo: string
  solicitadaPor: string
  solicitadaAt: string
  decididaPor: string | null
  decididaAt: string | null
  motivoDecision: string | null
  tomadaAt: string | null
  resultadoCodigo: string | null
  finalizadaAt: string | null
  entregaConfirmada: boolean
  /** Ultimo evento de entrega de Postfix tras liberar: ENTREGADO, DIFERIDO o FALLIDO; null si aun no informo ninguno. */
  entrega?: 'ENTREGADO' | 'DIFERIDO' | 'FALLIDO' | null
  atascada?: boolean
  /** DOBLE: la aprobo otra persona; DIRECTA: la autorizo quien la pidio (modo de la organizacion). */
  aprobacion?: 'DOBLE' | 'DIRECTA'
  /** APROBADA que el gateway no tomo en un minuto: NO se libero nada todavia. */
  gatewayRetrasado?: boolean
}

/** remitente, destinatario y asunto llegan null sin SENALES_LEER_CONTENIDO. */
export interface RetenidoCorreo {
  senalId: string
  fuenteId: string
  smtpQueueId: string
  fechaEvento: string
  puntuacionRspamd: number | null
  accionRspamd: string | null
  remitente: string | null
  destinatario: string | null
  asunto: string | null
  ordenId: string | null
  ordenTipo: TipoOrden | null
  ordenEstado: EstadoOrden | null
  entregaConfirmada: boolean
  /** Nombre de la fuente que informo el mensaje y evidencia tecnica tal como la registro el gateway (nada se infiere). */
  fuenteNombre: string | null
  /** Motivo tecnico del evento de Postfix que retuvo el mensaje (p. ej. milter-hold). */
  motivoTecnico: string | null
  /** Politica de IncideSec que Rspamd aplico, como «POLITICA codigo:version ESTADO» (solo si el gateway la informo). */
  politica: string | null
  /** Para ESTA persona la liberacion de este mensaje no necesita segunda aprobacion (modo DIRECTA, permiso y puntaje bajo el tope). */
  liberacionDirecta?: boolean
}

/** DOBLE (otra persona aprueba) o DIRECTA; maxPuntuacion: por encima, siempre doble (null = sin tope). */
export interface PoliticaLiberacion {
  modo: 'DOBLE' | 'DIRECTA'
  maxPuntuacion: number | null
}

/** Contratos de ContenidoCorreoDtos.java (D). TODO el contenido es NO CONFIABLE: se muestra como texto o aislado, nunca se navega ni se descarga. */
export interface AdjuntoCorreo { nombre: string; tipo: string | null; tamano: number }
export interface ContenidoCorreo {
  cabeceras: Record<string, string>
  texto: string | null
  html: string | null
  urls: string[]
  adjuntos: AdjuntoCorreo[]
  truncado: boolean
}
export type EstadoContenido = 'PENDIENTE' | 'EN_PROCESO' | 'LISTO' | 'ERROR'
export interface SolicitudContenido {
  id: string
  senalId: string
  estado: EstadoContenido
  codigo: string | null
  expiraAt: string
  contenido: ContenidoCorreo | null
}
