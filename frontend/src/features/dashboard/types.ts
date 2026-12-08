/** Contrato real de dashboard/web/dto/DashboardDtos.java. Todo son agregados del servidor; el cliente no calcula ni inventa cifras. */
export type CodigoPeriodo = 'HOY' | 'SEMANA' | 'MES' | 'PERSONALIZADO'

export interface Periodo {
  codigo: CodigoPeriodo
  desde: string
  hasta: string
  zona: string
  granularidad: 'HORA' | 'DIA'
}

export type Seccion<T> = { estado: 'OK'; datos: T } | { estado: 'SIN_PERMISO' | 'ERROR'; datos: null }

export interface Punto { etiqueta: string; a: number; b: number; c: number; d: number }

export interface Correo {
  recibidos: number
  entregadosDirectos: number
  advertencias: number
  retenciones: number
  liberados: number
  entregadosTrasLiberacion: number
  bloqueados: number
  noLiberables: number
  inciertos: number
  errores: number
  pendientesEvaluacionAhora: number
  retenidosAhora: number
  serie: Punto[]
  tratamientos: Record<string, number>
  categorias: Record<string, number>
}

export interface Grave { id: string; codigo: string; titulo: string; estado: string; nivel: string; sinResponsable: boolean }

export interface Incidentes {
  abiertos: number
  abiertosPeriodo: number
  cerradosPeriodo: number
  sinResponsable: number
  criticosAbiertos: number
  mios: number
  porEstado: Record<string, number>
  porCriticidad: Record<string, number>
  porCategoria: Record<string, number>
  porProcedencia: Record<string, number>
  serie: Punto[]
  graves: Grave[]
}

export interface Celda { probabilidad: number; impacto: number; nivel: string; cantidad: number }
/** Registro persistente (V13). Nulo/ausente = la base no lo tiene (no es cero). El residual solo existe con control VERIFICADO; el objetivo es una meta. */
export interface Registro {
  propuestos: number; aprobados: number; conResidual: number; conObjetivo: number
  inherentePorNivel: Record<string, number>; residualPorNivel: Record<string, number>
  controles: number; controlesVerificados: number; planesPendientes: number; planesVencidos: number; necesitanSeguimiento: number
}
export interface Riesgos { porNivel: Record<string, number>; celdas: Celda[]; sinEvaluar: number; evaluadosPeriodo: number; modelo: string | null; registro?: Registro | null }

export interface Wazuh {
  alertasPeriodo: number
  pendientesRevision: number
  ultimaSincronizacion: string | null
  porSeveridad: Record<string, number>
  serie: Punto[]
  agentes: Record<string, number>
  agentesTotal: number
  /** INFORMATIVA / SOSPECHOSA / ALTA del periodo (reglas explicables; las informativas no son amenazas). Ausente en un backend anterior. */
  porSospecha?: Record<string, number>
  incidentesDerivados?: number
  /** a = informativas, b = sospechosas, c = altas por cubo de tiempo (hasta ahora). Ausente en un backend anterior. */
  serieSospecha?: Punto[]
  /** Reglas mas frecuentes del periodo (titulo con el id de la regla -> cantidad). */
  reglas?: Record<string, number>
}

/** Periodo anterior de igual duracion. Un campo null = sin permiso o consulta fallida (no es cero). */
export interface Anterior {
  periodo: Periodo
  correoRecibidos: number | null
  correoRetenciones: number | null
  correoLiberados: number | null
  correoBloqueados: number | null
  wazuhAlertas: number | null
  wazuhSospechosasOAltas: number | null
  incidentesAbiertos: number | null
  incidentesCerrados: number | null
}

export interface Pendiente { codigo: string; ambito: 'PERSONAL' | 'ORGANIZACION'; cantidad: number | null; ruta: string }

export interface Resumen {
  periodo: Periodo
  correo: Seccion<Correo>
  incidentes: Seccion<Incidentes>
  riesgos: Seccion<Riesgos>
  wazuh: Seccion<Wazuh>
  atencion: Pendiente[]
  generadoAt: string
  anterior?: Anterior
}
