import { peticion } from '@/shared/api/http'

export interface Capacidad {
  codigo: string
  estado: 'CONFIGURADO' | 'NO_CONFIGURADO' | 'EFIMERO'
}
export interface Capacidades {
  entorno: 'CLOUD' | 'LABORATORIO' | 'LOCAL'
  capacidades: Capacidad[]
}

/** Contrato de seguridad/web/CapacidadesController.java: solo codigos; los textos viven en i18n (`shell.capabilities.*`). */
export const capacidadesApi = { obtener: () => peticion<Capacidades>('/api/capacidades') }
