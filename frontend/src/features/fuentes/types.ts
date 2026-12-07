/** Contratos reales de Spring Boot (integraciones/web/dto/FuentesDtos.java). La referencia al secreto NO se devuelve: solo si existe. */
export type TipoFuenteConfig = 'CORREO' | 'WAZUH' | 'API'
export type ModoFuente = 'PUSH' | 'PULL'

export const TIPOS: TipoFuenteConfig[] = ['CORREO', 'WAZUH', 'API']
/** Modos permitidos por tipo (mismas reglas que FuenteValidador.MODOS_POR_TIPO en el backend; el servidor sigue validando). */
export const MODOS_POR_TIPO: Record<TipoFuenteConfig, ModoFuente[]> = { CORREO: ['PUSH'], WAZUH: ['PULL'], API: ['PUSH', 'PULL'] }
/**
 * Campos de configuracion no secreta por tipo (esquema permitido en el backend). WAZUH: managerUrl/managerReferencia son el Wazuh
 * Manager API (estado de agentes). verificarTls ya no se ofrece: el backend lo ignora y SIEMPRE verifica TLS.
 */
export const CONFIG_POR_TIPO: Record<TipoFuenteConfig, { clave: string; booleano?: boolean; opciones?: string[] }[]> = {
  // dominio y gatewayHost: el asistente del gateway comprueba que el MX publico del dominio apunte al gateway (solo lectura).
  // F8 (doc 22 §7): evaluacionObligatoria = nada se libera sin veredicto; incidentesAutomaticos exige incidentesCreadoPor (UUID de un usuario activo)
  // y las categorias de phishing/malware (UUID); los valida el backend al usarlos.
  CORREO: [{ clave: 'perfil', opciones: ['PRIVADO', 'PUBLICO'] }, { clave: 'dominio' }, { clave: 'gatewayHost' }, { clave: 'gateway' }, { clave: 'etiqueta' }, { clave: 'evaluacionObligatoria', booleano: true },
    { clave: 'incidentesAutomaticos', booleano: true }, { clave: 'incidentesCreadoPor' }, { clave: 'incidentesCategoriaPhishing' }, { clave: 'incidentesCategoriaMalware' }],
  // modalidad: COMPARTIDA (por defecto, la asigna el operador) o DEDICADA (instalacion propia, se verifica). Ver VinculacionWazuh.
  WAZUH: [{ clave: 'modalidad', opciones: ['COMPARTIDA', 'DEDICADA'] }, { clave: 'indice' }, { clave: 'managerUrl' }, { clave: 'managerReferencia' }, { clave: 'etiqueta' }],
  API: [{ clave: 'version' }, { clave: 'etiqueta' }],
}

/** Contratos de PoliticasCorreoDtos.java. Una politica solo esta APLICADA si el gateway lo confirmo. */
export type AccionPolitica = 'ENTREGAR' | 'ADVERTIR' | 'RETENER' | 'RECHAZAR' | 'DIFERIR'
export const ACCIONES_POLITICA: AccionPolitica[] = ['ENTREGAR', 'ADVERTIR', 'RETENER', 'RECHAZAR', 'DIFERIR']
export type EstadoPolitica = 'BORRADOR' | 'PENDIENTE' | 'APLICADA' | 'ERROR' | 'INACTIVA'
export interface CondicionesPolitica {
  dominiosDestino?: string[]
  remitentes?: string[]
  simbolos?: string[]
  spf?: string[]
  dkim?: string[]
  dmarc?: string[]
  adjuntosSha256?: string[]
  puntuacionMinima?: number
  /** Politica asistida por IA: la evalua IncideSec tras la clasificacion (NO el gateway). Niveles NORMAL | SOSPECHOSO | ALTA. */
  sospechaIa?: string[]
}
export interface PoliticaCorreo {
  id: string
  fuenteId: string
  codigo: string
  nombre: string
  descripcion: string | null
  prioridad: number
  condiciones: CondicionesPolitica
  accion: AccionPolitica
  activaDeseada: boolean
  estado: EstadoPolitica
  version: number
  hashConfiguracion: string | null
  aplicadaConfirmadaAt: string | null
  versionVigente: number | null
  updatedAt: string
  /** Ausente solo si el backend es anterior a esta version: la interfaz lo muestra como DESCONOCIDA, no lo inventa. */
  sincronizacion?: Sincronizacion
}
/** PENDIENTE/ERROR: ultimo despliegue; NO_APLICADA: nunca confirmada o retirada; SINCRONIZADA: la version actual es la que aplica el gateway; DESINCRONIZADA: el gateway aplica otra. */
export type Sincronizacion = 'PENDIENTE' | 'ERROR' | 'NO_APLICADA' | 'SINCRONIZADA' | 'DESINCRONIZADA'
/** POST .../politicas-correo/simular: siempre una SIMULACION; aplicadaEnGateway es false. */
export interface MensajeEjemplo {
  destinatarios: string[]
  remitente?: string
  simbolos: string[]
  puntuacion?: number
  spf?: string
  dkim?: string
  dmarc?: string
}
export interface CandidataSimulacion {
  codigo?: string
  prioridad: number
  accion: AccionPolitica
  condiciones: CondicionesPolitica
}
export interface Simulacion {
  tipo: 'SIMULACION'
  aplicadaEnGateway: false
  accionResultante: AccionPolitica | 'SIN_POLITICA'
  codigoGanadora: string | null
  coincidentes: { codigo: string; prioridad: number; accion: AccionPolitica; candidata: boolean }[]
  evaluadas: number
  advertencias: string[]
}
export interface ConflictoPolitica {
  tipo: 'SOMBREADA' | 'REDUNDANTE' | 'PRIORIDAD_IGUAL'
  codigo: string
  conOtra: string
}
export interface DatosPolitica {
  nombre: string
  prioridad: number
  accion: AccionPolitica
  condiciones: CondicionesPolitica
}
export interface DesplieguePolitica {
  id: string
  tipo: 'PUBLICAR' | 'DESACTIVAR'
  estado: 'SOLICITADO' | 'EN_PROCESO' | 'CONFIRMADO' | 'FALLIDO' | 'CANCELADO'
  version: number
  solicitadaAt: string
  finalizadaAt: string | null
  error: string | null
}

export interface Fuente {
  id: string
  tipo: TipoFuenteConfig
  clave: string
  nombre: string
  modo: ModoFuente
  endpointPublico: string | null
  /** Incluye `verificacion` (objeto), escrita solo por el servidor tras verificar la conexion. */
  configuracion: Record<string, unknown>
  tieneReferenciaSecreto: boolean
  activa: boolean
  intervaloSegundos: number | null
  creadaAt: string
  updatedAt: string
  /** Ultimo intento de consulta a Wazuh (manual o automatico); null si nunca se consulto. */
  ultimoSondeoAt: string | null
  ultimoSondeoOk: boolean | null
  /** Solo WAZUH: hay credencial del Indexer cifrada y activa (V7), distinta de la referencia externa. Ausente en backends anteriores. */
  credencialIndexerRegistrada?: boolean | null
}

export interface CrearFuente {
  tipo: TipoFuenteConfig
  clave: string
  nombre: string
  modo: ModoFuente
  endpointPublico?: string
  configuracion: Record<string, string | boolean>
  referenciaSecreto?: string
  intervaloSegundos?: number
}

export type ActualizarFuente = Omit<CrearFuente, 'tipo' | 'clave'>

/** Resultado de POST /api/integraciones/fuentes/{id}/sondear (FuentesDtos.SondeoResponse): solo conteos, sin cursores ni datos. */
export interface Sondeo {
  paginas: number
  recibidas: number
  registradas: number
  duplicadas: number
  rechazadas: number
  hayMas: boolean
  agentes: 'NO_CONFIGURADO' | 'SIN_AGENTES' | 'ACTUALIZADO' | 'FALLIDO'
  agentesActualizados: number
  recuperadas: number
}

/** GET /api/integraciones/fuentes/capacidades */
export interface Capacidades {
  wazuhPullHabilitado: boolean
}

export type PropositoCredencial = 'INDEXER' | 'MANAGER'
/** GET/POST /api/integraciones/fuentes/{id}/credenciales-salientes: solo metadatos; el secreto nunca vuelve. */
export interface CredencialSaliente {
  id: string
  proposito: PropositoCredencial
  usuario: string
  estado: 'ACTIVA' | 'REVOCADA'
  creadaAt: string
  ultimoUsoAt: string | null
  revocadaAt: string | null
}

export type AmbitoCredencial = 'INGESTA' | 'POLITICAS' | 'ORDENES'
/** GET /api/integraciones/fuentes/{id}/credenciales: claves del GATEWAY (no Wazuh). Nunca lleva el secreto ni su huella. */
export interface CredencialGateway {
  id: string
  fuenteId: string
  identificadorPublico: string
  estado: 'ACTIVA' | 'REVOCADA'
  vigente: boolean
  creadaAt: string
  expiraAt: string | null
  revocadaAt: string | null
  ultimoUsoAt: string | null
  ambito: AmbitoCredencial
}
/** Respuesta de crear/rotar: claveApi viaja UNA sola vez; solo vive en memoria del dialogo. */
export interface CredencialGatewayCreada {
  id: string
  identificadorPublico: string
  claveApi: string
  expiraAt: string | null
  aviso: string
  ambito: AmbitoCredencial
}

export type EstadoPaso = 'OK' | 'FALLO' | 'OMITIDO'
export interface Paso {
  paso: string
  estado: EstadoPaso
  codigo: string | null
}

/** CONFLICTO no llega al cliente: el servidor lo informa como DEDICADA_SIN_CONFIRMAR (no revela otras organizaciones). */
export type Vinculacion = 'SIN_ENDPOINT' | 'COMPARTIDA' | 'DEDICADA_SIN_VERIFICAR' | 'DEDICADA_SIN_CONFIRMAR' | 'DEDICADA_VERIFICADA'

/** POST /api/integraciones/fuentes/{id}/wazuh/verificar (VerificacionWazuhService.Resultado). Solo lectura. */
export interface VerificacionWazuh {
  pasos: Paso[]
  instancia: string | null
  versionIndexer: string | null
  versionManager: string | null
  modalidad: 'COMPARTIDA' | 'DEDICADA'
  vinculacion: Vinculacion
  /** Solo los que ESTA organizacion puede incorporar; del resto, el numero. */
  agentes: { id: string; nombre: string | null; sistemaOperativo: string | null; estado: string | null; incorporable: boolean }[]
  agentesNoAutorizados: number
}

export type EstadoGateway = 'PENDIENTE_CONFIGURACION' | 'DNS_NO_VALIDO' | 'ESPERANDO_EVENTOS' | 'OPERATIVO' | 'DEGRADADO'

/** POST /api/integraciones/fuentes/{id}/correo/verificar (VerificacionGatewayService.Resultado). Solo lectura. */
export interface VerificacionGateway {
  dominio: string | null
  gatewayHost: string | null
  /** PRIVADO = laboratorio sin MX publico; PUBLICO = exige MX real. */
  perfil?: 'PRIVADO' | 'PUBLICO'
  /** Ultimo uso autenticado de una credencial de la fuente (latido del gateway). */
  ultimaComunicacion?: string | null
  registrosMx: string[]
  pasos: Paso[]
  ultimoEvento: string | null
  eventosRecientes: number
  horasVentana: number
  estado: EstadoGateway
}
