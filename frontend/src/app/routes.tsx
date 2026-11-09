import type { RouteObject } from 'react-router-dom'
import LoginPage from '@/features/auth/pages/LoginPage'
import IncidentDetailPage from '@/features/incidents/pages/IncidentDetailPage'
import IncidentFormPage from '@/features/incidents/pages/IncidentFormPage'
import IncidentListPage from '@/features/incidents/pages/IncidentListPage'
import ErrorPage from '@/features/shell/pages/ErrorPage'
import ComingSoonPage from '@/features/shell/pages/ComingSoonPage'
import ForbiddenPage from '@/features/shell/pages/ForbiddenPage'
import HomePage from '@/features/shell/pages/HomePage'
import NotFoundPage from '@/features/shell/pages/NotFoundPage'
import { RequireAuth, RequirePermission } from './guards'
import AppLayout from './layouts/AppLayout'

/** Definicion de rutas separada del router para poder probarla con createMemoryRouter. */
export const rutas: RouteObject[] = [
  { path: '/login', element: <LoginPage />, errorElement: <ErrorPage /> },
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
          { path: 'riesgos', element: <RequirePermission permiso="RIESGOS_LEER"><ComingSoonPage clave="risks" /></RequirePermission> },
          { path: 'usuarios', element: <RequirePermission permiso="USUARIOS_LEER"><ComingSoonPage clave="users" /></RequirePermission> },
          { path: 'roles', element: <RequirePermission permiso="ROLES_LEER"><ComingSoonPage clave="roles" /></RequirePermission> },
          { path: 'auditoria', element: <RequirePermission permiso="AUDITORIA_LEER"><ComingSoonPage clave="audit" /></RequirePermission> },
          { path: '403', element: <ForbiddenPage /> },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
]
