import type { RouteObject } from 'react-router-dom'
import AuditPage from '@/features/admin/pages/AuditPage'
import RolesPage from '@/features/admin/pages/RolesPage'
import UsersPage from '@/features/admin/pages/UsersPage'
import LoginPage from '@/features/auth/pages/LoginPage'
import CuentaSeguridadPage from '@/features/cuenta/pages/CuentaSeguridadPage'
import SeguridadPage from '@/features/seguridad/pages/SeguridadPage'
import OrganizacionPage from '@/features/organizacion/pages/OrganizacionPage'
import FuentesPage from '@/features/fuentes/pages/FuentesPage'
import PoliticasCorreoPage from '@/features/fuentes/pages/PoliticasCorreoPage'
import RetenidosPage from '@/features/correo/pages/RetenidosPage'
import AgentesPage from '@/features/agentes/pages/AgentesPage'
import SenalDetailPage from '@/features/senales/pages/SenalDetailPage'
import SenalesPage from '@/features/senales/pages/SenalesPage'
import IncidentDetailPage from '@/features/incidents/pages/IncidentDetailPage'
import IncidentFormPage from '@/features/incidents/pages/IncidentFormPage'
import IncidentListPage from '@/features/incidents/pages/IncidentListPage'
import NotificacionesPage from '@/features/notificaciones/pages/NotificacionesPage'
import ErrorPage from '@/features/shell/pages/ErrorPage'
import RiesgosPage from '@/features/riesgos/pages/RiesgosPage'
import ConsolidadoPage from '@/features/riesgos/pages/ConsolidadoPage'
import PerfilRiesgoPage from '@/features/riesgos/perfil/PerfilRiesgoPage'
import ChatPage from '@/features/ia/pages/ChatPage'
import ActivarPage from '@/features/plataforma/pages/ActivarPage'
import PlataformaPage from '@/features/plataforma/pages/PlataformaPage'
import ForbiddenPage from '@/features/shell/pages/ForbiddenPage'
import HomePage from '@/features/shell/pages/HomePage'
import NotFoundPage from '@/features/shell/pages/NotFoundPage'
import { RequireAuth, RequirePermission } from './guards'
import AppLayout from './layouts/AppLayout'

/** Definicion de rutas separada del router para poder probarla con createMemoryRouter. */
export const rutas: RouteObject[] = [
  { path: '/login', element: <LoginPage />, errorElement: <ErrorPage /> },
  // Publicas: la activacion valida el token del fragmento; la plataforma tiene su propia sesion (no RequireAuth de organizacion).
  { path: '/activar', element: <ActivarPage />, errorElement: <ErrorPage /> },
  { path: '/plataforma', element: <PlataformaPage />, errorElement: <ErrorPage /> },
  {
    element: <RequireAuth />,
    errorElement: <ErrorPage />,
    children: [
      {
        element: <AppLayout />,
        children: [
          { index: true, element: <HomePage /> },
          { path: 'incidentes', element: <RequirePermission permiso="INCIDENTES_LEER"><IncidentListPage /></RequirePermission> },
          { path: 'incidentes/nuevo', element: <RequirePermission permiso="INCIDENTES_CREAR"><IncidentFormPage /></RequirePermission> },
          { path: 'incidentes/:id', element: <RequirePermission permiso="INCIDENTES_LEER"><IncidentDetailPage /></RequirePermission> },
          { path: 'senales', element: <RequirePermission permiso="SENALES_LEER"><SenalesPage /></RequirePermission> },
          { path: 'senales/:id', element: <RequirePermission permiso="SENALES_LEER"><SenalDetailPage /></RequirePermission> },
          { path: 'correo/retenidos', element: <RequirePermission permiso="SENALES_LEER"><RetenidosPage /></RequirePermission> },
          { path: 'integraciones/fuentes', element: <RequirePermission permiso="FUENTES_LEER"><FuentesPage /></RequirePermission> },
          { path: 'correo/politicas', element: <RequirePermission permiso="FUENTES_LEER"><PoliticasCorreoPage /></RequirePermission> },
          { path: 'integraciones/agentes', element: <RequirePermission permiso="AGENTES_LEER"><AgentesPage /></RequirePermission> },
          { path: 'riesgos', element: <RequirePermission permiso="RIESGOS_LEER"><RiesgosPage /></RequirePermission> },
          { path: 'riesgos/consolidado', element: <RequirePermission permiso="RIESGOS_LEER"><ConsolidadoPage /></RequirePermission> },
          { path: 'riesgos/perfil', element: <RequirePermission permiso="RIESGOS_EVALUAR"><PerfilRiesgoPage /></RequirePermission> },
          { path: 'asistente', element: <RequirePermission permiso="IA_USAR"><RequirePermission permiso="INCIDENTES_LEER"><ChatPage /></RequirePermission></RequirePermission> },
          { path: 'usuarios', element: <RequirePermission permiso="USUARIOS_LEER"><UsersPage /></RequirePermission> },
          { path: 'roles', element: <RequirePermission permiso="ROLES_LEER"><RolesPage /></RequirePermission> },
          { path: 'organizacion', element: <OrganizacionPage /> },
          { path: 'auditoria', element: <RequirePermission permiso="AUDITORIA_LEER"><AuditPage /></RequirePermission> },
          { path: 'seguridad', element: <RequirePermission permiso="SEGURIDAD_LEER"><SeguridadPage /></RequirePermission> },
          { path: 'cuenta/seguridad', element: <CuentaSeguridadPage /> },
          { path: 'notificaciones', element: <NotificacionesPage /> },
          { path: '403', element: <ForbiddenPage /> },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
]
