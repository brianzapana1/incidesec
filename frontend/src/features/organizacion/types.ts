/** Contratos reales de OrganizacionDtos.java. Nunca incluyen organizacionId ni la ruta privada del logotipo. */

export type ModoInterfaz = 'CLARO' | 'OSCURO' | 'SISTEMA'

export interface Configuracion {
  /** Nombre mostrado: el propio o, si no hay, el de la organizacion. */
  nombreVisible: string
  colorPrimario: string
  colorSecundario: string
  modoInterfaz: ModoInterfaz
  /** Identificador de idioma de la BD (p. ej. es-BO); ver idiomaDeOrg para el recurso i18next. */
  idioma: string
  zonaHoraria: string
  tieneLogo: boolean
  /** SHA-256 del logotipo: sirve como clave de cache. */
  logoVersion: string | null
  /** false = no hay fila de configuracion; los demas valores son los de la plataforma. */
  personalizada: boolean
}

export interface ActualizarConfiguracion {
  nombreVisible: string | null
  colorPrimario: string
  colorSecundario: string
  modoInterfaz: ModoInterfaz
  idioma: string
  zonaHoraria: string
}
