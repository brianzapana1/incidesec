import { AlertTriangle, Bot, Filter, Building2, Cpu, MailWarning, Plug, Radar, FileSearch, Gauge, Home, ScrollText, Shield, ShieldCheck, Users, type LucideIcon } from 'lucide-react'

export interface ItemNav {
  /** clave i18n dentro de nav.* */
  clave: string
  ruta: string
  icono: LucideIcon
  /** Permiso (codigo del backend, sin PERM_) que hace visible el item. Sin permiso = visible para toda sesion. */
  permiso?: string
  seccion: 'operacion' | 'administracion'
  /** false = la pantalla aun no existe: se enruta a "Modulo en desarrollo" sin datos de ejemplo. */
  implementado: boolean
}

// Solo se listan modulos con permiso real en el backend. Evidencias, alertas, reportes e integraciones
// no tienen API ni permiso todavia: aparecen en el estado de modulos del inicio, no como menu.
export const NAVEGACION: ItemNav[] = [
  { clave: 'dashboard', ruta: '/', icono: Home, seccion: 'operacion', implementado: true },
  { clave: 'incidents', ruta: '/incidentes', icono: AlertTriangle, permiso: 'INCIDENTES_LEER', seccion: 'operacion', implementado: true },
  { clave: 'senales', ruta: '/senales', icono: Radar, permiso: 'SENALES_LEER', seccion: 'operacion', implementado: true },
  { clave: 'mail', ruta: '/correo/retenidos', icono: MailWarning, permiso: 'SENALES_LEER', seccion: 'operacion', implementado: true },
  { clave: 'risks', ruta: '/riesgos', icono: Gauge, permiso: 'RIESGOS_LEER', seccion: 'operacion', implementado: true },
  // Asistente conversacional (LLM + RAG): el backend exige ademas INCIDENTES_LEER; sin LLM configurado la pantalla lo indica.
  { clave: 'chat', ruta: '/asistente', icono: Bot, permiso: 'IA_USAR', seccion: 'operacion', implementado: true },
  { clave: 'sources', ruta: '/integraciones/fuentes', icono: Plug, permiso: 'FUENTES_LEER', seccion: 'administracion', implementado: true },
  { clave: 'mailPolicies', ruta: '/correo/politicas', icono: Filter, permiso: 'FUENTES_LEER', seccion: 'administracion', implementado: true },
  { clave: 'agents', ruta: '/integraciones/agentes', icono: Cpu, permiso: 'AGENTES_LEER', seccion: 'administracion', implementado: true },
  { clave: 'users', ruta: '/usuarios', icono: Users, permiso: 'USUARIOS_LEER', seccion: 'administracion', implementado: true },
  { clave: 'roles', ruta: '/roles', icono: Shield, permiso: 'ROLES_LEER', seccion: 'administracion', implementado: true },
  { clave: 'audit', ruta: '/auditoria', icono: ScrollText, permiso: 'AUDITORIA_LEER', seccion: 'administracion', implementado: true },
  { clave: 'security', ruta: '/seguridad', icono: ShieldCheck, permiso: 'SEGURIDAD_LEER', seccion: 'administracion', implementado: true },
  // Sin permiso: cualquier usuario autenticado puede VER la configuracion de su organizacion; editarla exige ORGANIZACION_CONFIGURAR.
  { clave: 'organization', ruta: '/organizacion', icono: Building2, seccion: 'administracion', implementado: true },
]

/** Modulos previstos del producto que aun no tienen API (se muestran como "en desarrollo" en el inicio). */
export const MODULOS_PENDIENTES: { clave: string; icono: LucideIcon }[] = [
  { clave: 'evidence', icono: FileSearch },
  { clave: 'alerts', icono: AlertTriangle },
  { clave: 'reports', icono: ScrollText },
  { clave: 'integrations', icono: Shield },
]
