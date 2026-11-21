# 01 — Inventario completo de archivos fuente y configuración

Generado el 2026-11-19 a partir de `git ls-files` (solo archivos versionados), en la rama `feat/gateway-smtp-control`, HEAD `2fd509b`.

## Cómo leer este inventario

- **Incluye:** código y configuración de `backend/`, `frontend/`, `gateway/`, `ia/` (sin `ia/datos/`), `deploy/`, `.github/`, `.claude/` y la raíz.
- **Excluye del detalle:** `node_modules`, `target`, `dist`, cachés, binarios, imágenes y fuentes tipográficas. También excluye los Markdown (215 versionados; su inventario está en `docs/guia_tecnica/12_INVENTARIO_MARKDOWN.md`) y `ia/datos/` (manifiestos de corpus; ver la sección final).
- **Columnas derivadas automáticamente:** lenguaje (por extensión), módulo (por paquete o carpeta), capa (por subcarpeta) y prioridad de documentación profunda (regla fija: servicio, controller, repositorio, entidad, seguridad, migraciones, gateway e IA = Alta; clientes HTTP, DTO, scripts y pruebas = Media; el resto = Baja).
- **Columnas que NO se rellenan en esta fase:** responsabilidad detallada, quién lo usa y qué usa. Se completarán archivo por archivo en `docs_maestra/EXPLICACION/` (fases posteriores). No se inventan.

## Resumen por carpeta raíz (archivos versionados)

| Carpeta | Archivos versionados |
|---|---|
| `.claude` | 4 |
| `.gitattributes` | 1 |
| `.github` | 1 |
| `.gitignore` | 1 |
| `.gitleaks.toml` | 1 |
| `backend` | 397 |
| `CLAUDE.md` | 1 |
| `deploy` | 13 |
| `docs` | 352 |
| `frontend` | 210 |
| `gateway` | 16 |
| `ia` | 59 |

Total versionado: 1056 archivos (incluye 215 Markdown y 352 archivos en `docs/`).

## backend/src/main (199 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `backend/src/main/java/com/incidesec/backend/BackendApplication.java` | java | Java | backend/src | — | Alta |
| `backend/src/main/java/com/incidesec/backend/Planificador.java` | java | Java | backend/src | — | Alta |
| `backend/src/main/java/com/incidesec/backend/agentes/repositorio/AgenteRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/agentes/servicio/AgenteService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/agentes/web/AgenteController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/agentes/web/dto/AgenteDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/evidencias/entidad/Evidencia.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/evidencias/repositorio/EvidenciaRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaAlmacen.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaValidador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/evidencias/web/EvidenciaController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/evidencias/web/dto/EvidenciaDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/ia/config/LimiteCuerpoIaConfig.java` | java | Java | backend | Config | Baja |
| `backend/src/main/java/com/incidesec/backend/ia/repositorio/ChatRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/repositorio/IaRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/servicio/ChatService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/servicio/ClienteIa.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/servicio/GuiasIntegracion.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/servicio/IaService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/servicio/Pantalla.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/servicio/ProveedorLlm.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/servicio/Redactor.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/web/ChatController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/web/IaController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/ia/web/dto/ChatDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/ia/web/dto/IaDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/incidentes/entidad/AccionSeguimiento.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/incidentes/entidad/Incidente.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/incidentes/repositorio/AccionSeguimientoRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/incidentes/repositorio/IncidenteRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/incidentes/servicio/EstadoIncidente.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/incidentes/servicio/IncidenteService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/incidentes/web/IncidenteController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/incidentes/web/dto/IncidenteDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/integraciones/config/ColectorSecurityConfig.java` | java | Java | backend | Config | Baja |
| `backend/src/main/java/com/incidesec/backend/integraciones/config/WazuhPullConfig.java` | java | Java | backend | Config | Baja |
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/CorreoRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/CredencialFuenteRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/CredencialSalienteRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/FuenteRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/IngestaRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/OrdenCorreoRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/PoliticaCorreoRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/AsignacionesWazuh.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/AutenticadorColector.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CifradoCredenciales.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/ClaveApi.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/ClavesSecretas.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/ClienteHttpsFijado.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/ContenidoCorreoService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CorreoIngestaService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CorreoNormalizador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CredencialFuenteService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CredencialSalienteService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/DestinoSaliente.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/FuenteService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/FuenteValidador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/IngestaService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/LimitadorColector.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/NormalizadorSenal.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/OperacionesWazuh.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/OrdenCorreoService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/OrdenesCorreoProgramado.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/PoliticaCorreoService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/PoliticaCorreoSimulador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/PoliticaCorreoValidador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/SondeoWazuhProgramado.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/VerificacionGatewayService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/VerificacionWazuhService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/VinculacionWazuh.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhNormalizador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhPullService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/ContenidoCorreoController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/CredencialFuenteController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/FuenteController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/GatewayOrdenesController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/GatewayPoliticasController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/IngestaController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/OrdenCorreoController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/PoliticaCorreoController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/ContenidoCorreoDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/CorreoDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/CredencialesDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/FuentesDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/IngestaDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/OrdenesCorreoDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/PoliticasCorreoDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/notificaciones/repositorio/NotificacionRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/notificaciones/servicio/CorreoAvisos.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/notificaciones/servicio/GeneradorNotificaciones.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/notificaciones/servicio/NotificacionService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/notificaciones/web/NotificacionController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/notificaciones/web/dto/NotificacionDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/organizaciones/entidad/ConfiguracionOrganizacion.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/repositorio/ConfiguracionOrganizacionRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/servicio/AlmacenPrivado.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/servicio/ConfiguracionOrganizacionService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/servicio/LogoAlmacen.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/servicio/LogoSanitizador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/servicio/LogoValidador.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/web/OrganizacionController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/organizaciones/web/dto/OrganizacionDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/plataforma/PlataformaConfig.java` | java | Java | backend | — | Baja |
| `backend/src/main/java/com/incidesec/backend/plataforma/repositorio/PlataformaRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/plataforma/servicio/EnvioInvitacion.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/plataforma/servicio/InvitacionService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/plataforma/servicio/PlataformaService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/plataforma/servicio/PlataformaWazuhService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/plataforma/servicio/Tokens.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/plataforma/web/PlataformaController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/plataforma/web/PlataformaSesionFilter.java` | java | Java | backend | Controller / web | Baja |
| `backend/src/main/java/com/incidesec/backend/plataforma/web/PlataformaWazuhController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/riesgos/repositorio/RiesgoRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/riesgos/servicio/RiesgoService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/riesgos/web/RiesgoController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/riesgos/web/dto/RiesgoDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java` | java | Java | backend | — | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/config/SecurityConfig.java` | java | Java | backend | Config | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/config/SeguridadProperties.java` | java | Java | backend | Config | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/EventoAuditoria.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/HistorialContrasena.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/MarcaTiempo.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/Organizacion.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/Permiso.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/PoliticaAutenticacion.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/Rol.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/Sesion.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/Usuario.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/Base32.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/Desafio.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/DesafioRepositorio.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/DiagnosticoClaveTotp.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/FactorMfa.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/FactorMfaRepositorio.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/GuardiaSmtpRelajado.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/GuardiaTotpLaboratorio.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/JdbcDesafioRepositorio.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaCripto.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaDisponibilidad.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaEnvioException.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaMailer.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaService.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/SmtpMfaMailer.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/Totp.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/mfa/VerificacionSmtp.java` | java | Java | backend | MFA | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/EventoAuditoriaRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/HistorialContrasenaRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/OrganizacionRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/PermisoRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/PoliticaAutenticacionRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/RolRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/SesionRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/UsuarioRepository.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrf.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/RotadorSesion.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticador.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAuthentication.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookieFilter.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookies.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/UsuarioAutenticado.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuditoriaConsultaService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuditoriaService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuthService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/BootstrapRunner.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/BootstrapService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/CambioPasswordService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/EmisorSesion.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/LimitadorLogin.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/LimpiezaSesionesJob.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/PerfilTestGuard.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaAutenticacionService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaPassword.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaVencimiento.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/ResultadoLogin.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/RolAdminService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/SesionService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/TokenService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/UsuarioAdminService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/AdminController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/ApiError.java` | java | Java | backend | Controller / web | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/ApiException.java` | java | Java | backend | Controller / web | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/AuthController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/GlobalExceptionHandler.java` | java | Java | backend | Controller / web | Baja |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/MfaController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/SeguridadController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/dto/Dtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/java/com/incidesec/backend/senales/repositorio/SenalRepositorio.java` | java | Java | backend | Repository | Alta |
| `backend/src/main/java/com/incidesec/backend/senales/servicio/SenalService.java` | java | Java | backend | Service | Alta |
| `backend/src/main/java/com/incidesec/backend/senales/web/SenalController.java` | java | Java | backend | Controller / web | Alta |
| `backend/src/main/java/com/incidesec/backend/senales/web/dto/SenalDtos.java` | java | Java | backend | DTO (contrato REST) | Media |
| `backend/src/main/resources/application-staging.properties` | properties | Properties (Spring) | backend/src | — | Alta |
| `backend/src/main/resources/application-test.properties` | properties | Properties (Spring) | backend/src | — | Alta |
| `backend/src/main/resources/application.properties` | properties | Properties (Spring) | backend/src | — | Alta |
| `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` | sql | SQL | backend/src | — | Alta |
| `backend/src/main/resources/db/migration/V2__triggers_historial_y_politicas.sql` | sql | SQL | backend/src | — | Alta |
| `backend/src/main/resources/db/migration/V3__politicas_longitud_minima_15.sql` | sql | SQL | backend/src | — | Alta |
| `backend/src/main/resources/ia/ficha-institucional.json` | json | JSON | backend/src | — | Baja |
| `backend/src/main/resources/ia/guias-integraciones.json` | json | JSON | backend/src | — | Baja |

## backend/src/test (130 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `backend/src/test/java/com/incidesec/backend/AgentesWazuhMigracionIT.java` | java | Java | backend/src | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/BackendApplicationIT.java` | java | Java | backend/src | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/EmpaquetadoIT.java` | java | Java | backend/src | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/FlywayConfiguracionTest.java` | java | Java | backend/src | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/FlywayMigracionesIT.java` | java | Java | backend/src | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/GuardiaBdPruebas.java` | java | Java | backend/src | — | Baja |
| `backend/src/test/java/com/incidesec/backend/GuardiaBdPruebasTest.java` | java | Java | backend/src | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/PlanificadorTest.java` | java | Java | backend/src | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/PropuestaCredencialesFuenteIT.java` | java | Java | backend/src | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/agentes/AgenteServiceTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/agentes/AgentesIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/e2e/SemillaE2E.java` | java | Java | backend | — | Baja |
| `backend/src/test/java/com/incidesec/backend/evidencias/EvidenciaAlmacenTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/evidencias/EvidenciaValidadorTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/evidencias/EvidenciasIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/ia/ChatCalidadRealIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/ia/ChatEnVivoRealIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/ia/ChatIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/ia/ChatOllamaRealIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/ia/IaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/ia/IaPythonRealIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/ia/IaServiceTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/ia/StubIa.java` | java | Java | backend | — | Baja |
| `backend/src/test/java/com/incidesec/backend/ia/StubLlm.java` | java | Java | backend | — | Baja |
| `backend/src/test/java/com/incidesec/backend/ia/servicio/ChatServiceAcceso.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/ia/servicio/ChatUnitariasTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/ia/servicio/GuiasIntegracionTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/ia/servicio/IaServiceAcceso.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/incidentes/IncidentesIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/incidentes/servicio/EstadoIncidenteTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/incidentes/servicio/IncidenteServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/AsignacionesWazuhTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/ClaveApiTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/ClavesSecretasTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/ColectorIngestaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/ConsolidacionIntegracionesTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/ContenidoCorreoIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/CorreoIngestaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/CorreoNormalizadorTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/DestinoSalienteTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/FuenteServiceTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/FuenteValidadorTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/FuentesIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/GatewayAdaptadorSimulacionIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/IngestaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/LiberacionDirectaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/NormalizadorSenalTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/OrdenesCorreoBarridoProgramadoIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/OrdenesCorreoIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/PoliticaCorreoValidadorTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/PoliticasCorreoIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/WazuhNormalizadorTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/CifradoCredencialesTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/ClienteHttpsFijadoTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/CredencialesSalientesIT.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/MultiempresaWazuhIT.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/PoliticaCorreoSimuladorTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/PrecongelacionBdTemporalIT.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/SimuladorWazuh.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/VerificacionGatewayIT.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/VerificacionGatewayServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/VerificacionWazuhIT.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/integraciones/servicio/WazuhPullIT.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/notificaciones/NotificacionesIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/organizaciones/ImagenesPrueba.java` | java | Java | backend | — | Baja |
| `backend/src/test/java/com/incidesec/backend/organizaciones/LogoAlmacenTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/organizaciones/LogoSanitizadorTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/organizaciones/LogoValidadorTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/organizaciones/OrganizacionIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/plataforma/PlataformaBdTemporalIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/plataforma/PlataformaUnitariasTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/riesgos/RiesgosIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/riesgos/servicio/RiesgoServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/AdminIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/AuditoriaBootstrapIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/AuthIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/CambioPasswordIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/ConfiguracionMfaSeguraTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/DatosMaestrosSqlTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/ExigirCambioPasswordIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/FuerzaBrutaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/InactividadRealIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/IntegracionBase.java` | java | Java | backend | — | Baja |
| `backend/src/test/java/com/incidesec/backend/seguridad/MailpitRealIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/MfaDisponibilidadIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/MfaFuncionalIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/MfaSmtpCaidoIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/PermisosCatalogoTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/PoliticaPrivilegiosIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/PropsTest.java` | java | Java | backend | Prueba unitaria | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/RbacModulosNuevosIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/RolesAuditoriaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/SeguridadPoliticaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/SesionConcurrenciaIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/SesionCookieIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/SesionHttpRealIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/SesionLaboratorioIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/SesionesIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/config/SecurityConfigTest.java` | java | Java | backend | Config | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/config/SeguridadPropertiesTest.java` | java | Java | backend | Config | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/entidad/MarcaTiempoTest.java` | java | Java | backend | Entity (JPA) | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/DiagnosticoClaveTotpTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/GuardiaSmtpRelajadoTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/GuardiaTotpLaboratorioTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/MfaCriptoTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/MfaCriptoVersionTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/MfaDisponibilidadTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/SmtpMfaMailerTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/TotpTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/mfa/VerificacionSmtpTest.java` | java | Java | backend | MFA | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrfTest.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticadorTest.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/seguridad/SesionCookieFilterTest.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/seguridad/SesionCookiesTest.java` | java | Java | backend | Seguridad (filtros/sesión) | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/AuditoriaServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/AuthServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/BootstrapRunnerTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/EmisorSesionTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/LimitadorLoginTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/PerfilTestGuardTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/PoliticaPasswordTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/PoliticaVencimientoTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/RolAdminServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/SesionServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/TokenServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/UsuarioAdminServiceTest.java` | java | Java | backend | Service | Alta |
| `backend/src/test/java/com/incidesec/backend/seguridad/web/FugasDeSecretosTest.java` | java | Java | backend | Controller / web | Media |
| `backend/src/test/java/com/incidesec/backend/seguridad/web/LoginRequestValidationTest.java` | java | Java | backend | Controller / web | Media |
| `backend/src/test/java/com/incidesec/backend/senales/SenalesIT.java` | java | Java | backend | Prueba de integración | Media |
| `backend/src/test/resources/politicas/casos-paridad.json` | json | JSON | backend/src | — | Baja |

## backend/sql (36 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `backend/sql/V35__desafios_verificacion.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/V35__desafios_verificacion_ROLLBACK.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/V36__autenticacion_politicas_mfa.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/V36__autenticacion_politicas_mfa_ROLLBACK.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/flyway/extraer_catalogo_SOLO_LECTURA.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/limpieza_credenciales_salientes_it.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/organizacion/O01_permiso_organizacion_configurar_PROPUESTO.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/privilegios_minimos_aplicacion.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/propuestas/V4__credenciales_fuente.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V4__credenciales_fuente_ROLLBACK.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V5__agentes_wazuh.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V5__agentes_wazuh_ROLLBACK.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V6__plataforma_superadmin_ROLLBACK.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V7__credenciales_salientes_fuente_PROPUESTA.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V7__credenciales_salientes_fuente_ROLLBACK.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V8__control_gateway_correo.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V8__control_gateway_correo_ROLLBACK.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V9__liberacion_directa.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/V9__liberacion_directa_ROLLBACK.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/propuestas/aplicar_v4_v5_estrategia_c.psql` | psql | SQL | backend/sql | — | Baja |
| `backend/sql/propuestas/conceder_liberar_directo_admin.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/propuestas/conceder_permisos_fuentes.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/propuestas/conceder_permisos_ia_lab.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/propuestas/habilitar_totp_laboratorio.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/reconstruccion/01_DATOS_MAESTROS.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/reconstruccion/02_DATOS_INICIALES_PROPUESTO.sql` | sql | SQL | backend/sql | — | Alta |
| `backend/sql/riesgos/R01_cargar_modelo_riesgo_v1_PROPUESTO.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/riesgos/R02_activar_modelo_riesgo.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/riesgos/R03_verificar_modelo_riesgo_SOLO_LECTURA.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/riesgos/R04_retirar_modelo_no_usado.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/riesgos/R05_verificar_permisos_riesgos_SOLO_LECTURA.sql` | sql | SQL | backend/sql | — | Baja |
| `backend/sql/riesgos/R06_proteger_evaluaciones_truncate_PROPUESTA.sql` | sql | SQL | backend/sql | — | Baja |

## backend/scripts (17 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `backend/scripts/almacen.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/aplicar-sql.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/aplicar-v6-v7.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/ensayo-plataforma.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/ensayo-sql41.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/ensayo-v6-v7.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/entorno-pruebas.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/iniciar-laboratorio.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/iniciar.cmd` | cmd | Batch (cmd) | backend/scripts | — | Media |
| `backend/scripts/iniciar.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/jar.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/mailpit-lab.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/mfa-lab.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/probar-almacen.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/probar-arranque.ps1` | ps1 | PowerShell | backend/scripts | — | Media |
| `backend/scripts/prueba-carga.py` | py | Python | backend/scripts | — | Media |
| `backend/scripts/reconstruir-bd.ps1` | ps1 | PowerShell | backend/scripts | — | Media |

## backend (otros) (8 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `backend/.mvn/wrapper/maven-wrapper.properties` | properties | Properties (Spring) | backend/.mvn | — | Baja |
| `backend/config/local.example.psd1` | psd1 | PowerShell | backend/config | Config | Baja |
| `backend/mvnw` | — | Otro | backend/mvnw | — | Baja |
| `backend/mvnw.cmd` | cmd | Batch (cmd) | backend/mvnw.cmd | — | Baja |
| `backend/pom.xml` | xml | XML | backend/pom.xml | — | Alta |
| `backend/postman/IncideSec.postman_collection.json` | json | JSON | backend/postman | — | Baja |
| `backend/postman/IncideSec_local.postman_environment.json` | json | JSON | backend/postman | — | Baja |
| `backend/tools/VerificarEsquema.java` | java | Java | backend/tools | — | Baja |

## frontend/src (191 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `frontend/src/app/guards.tsx` | tsx | TypeScript (React) | frontend/src | — | Media |
| `frontend/src/app/layouts/AppLayout.tsx` | tsx | TypeScript (React) | frontend/src | — | Media |
| `frontend/src/app/providers.tsx` | tsx | TypeScript (React) | frontend/src | — | Media |
| `frontend/src/app/queryClient.ts` | ts | TypeScript | frontend/src | — | Media |
| `frontend/src/app/routes.tsx` | tsx | TypeScript (React) | frontend/src | — | Media |
| `frontend/src/features/admin/admin.test.tsx` | tsx | TypeScript (React) | admin | Prueba | Media |
| `frontend/src/features/admin/api/adminApi.ts` | ts | TypeScript | admin | Cliente HTTP | Media |
| `frontend/src/features/admin/components/ExigirCambioDialog.tsx` | tsx | TypeScript (React) | admin | Componente | Baja |
| `frontend/src/features/admin/components/PermisosPicker.tsx` | tsx | TypeScript (React) | admin | Componente | Baja |
| `frontend/src/features/admin/components/RestablecerMfaDialog.tsx` | tsx | TypeScript (React) | admin | Componente | Baja |
| `frontend/src/features/admin/hooks/useAdmin.ts` | ts | TypeScript | admin | Hook | Baja |
| `frontend/src/features/admin/pages/AuditPage.tsx` | tsx | TypeScript (React) | admin | Página | Baja |
| `frontend/src/features/admin/pages/RolesPage.tsx` | tsx | TypeScript (React) | admin | Página | Baja |
| `frontend/src/features/admin/pages/UsersPage.tsx` | tsx | TypeScript (React) | admin | Página | Baja |
| `frontend/src/features/admin/permisosEtiquetas.ts` | ts | TypeScript | admin | — | Baja |
| `frontend/src/features/admin/schemas/adminSchemas.ts` | ts | TypeScript | admin | Esquema de validación | Baja |
| `frontend/src/features/admin/types.ts` | ts | TypeScript | admin | — | Baja |
| `frontend/src/features/agentes/agentes.test.tsx` | tsx | TypeScript (React) | agentes | Prueba | Media |
| `frontend/src/features/agentes/api/agentesApi.ts` | ts | TypeScript | agentes | Cliente HTTP | Media |
| `frontend/src/features/agentes/hooks/useAgentes.ts` | ts | TypeScript | agentes | Hook | Baja |
| `frontend/src/features/agentes/pages/AgentesPage.tsx` | tsx | TypeScript (React) | agentes | Página | Baja |
| `frontend/src/features/auth/api/authApi.ts` | ts | TypeScript | auth | Cliente HTTP | Media |
| `frontend/src/features/auth/auth.test.tsx` | tsx | TypeScript (React) | auth | Prueba | Media |
| `frontend/src/features/auth/components/CargandoSesion.tsx` | tsx | TypeScript (React) | auth | Componente | Media |
| `frontend/src/features/auth/components/LifecyclePanel.tsx` | tsx | TypeScript (React) | auth | Componente | Media |
| `frontend/src/features/auth/components/LoginForm.tsx` | tsx | TypeScript (React) | auth | Componente | Media |
| `frontend/src/features/auth/components/MfaStep.tsx` | tsx | TypeScript (React) | auth | Componente | Media |
| `frontend/src/features/auth/pages/LoginPage.tsx` | tsx | TypeScript (React) | auth | Página | Media |
| `frontend/src/features/auth/permisos.ts` | ts | TypeScript | auth | — | Media |
| `frontend/src/features/auth/rbac.test.tsx` | tsx | TypeScript (React) | auth | Prueba | Media |
| `frontend/src/features/auth/schemas/loginSchema.ts` | ts | TypeScript | auth | Esquema de validación | Media |
| `frontend/src/features/auth/sesion.test.tsx` | tsx | TypeScript (React) | auth | Prueba | Media |
| `frontend/src/features/auth/state/AuthProvider.tsx` | tsx | TypeScript (React) | auth | — | Media |
| `frontend/src/features/auth/state/authContext.ts` | ts | TypeScript | auth | — | Media |
| `frontend/src/features/auth/types.ts` | ts | TypeScript | auth | — | Media |
| `frontend/src/features/correo/api/correoApi.ts` | ts | TypeScript | correo | Cliente HTTP | Media |
| `frontend/src/features/correo/components/PoliticaLiberacionPanel.tsx` | tsx | TypeScript (React) | correo | Componente | Baja |
| `frontend/src/features/correo/components/VisorCorreoDialog.tsx` | tsx | TypeScript (React) | correo | Componente | Baja |
| `frontend/src/features/correo/correo.test.tsx` | tsx | TypeScript (React) | correo | Prueba | Media |
| `frontend/src/features/correo/lib/faseLiberacion.ts` | ts | TypeScript | correo | — | Baja |
| `frontend/src/features/correo/lib/htmlSeguro.test.ts` | ts | TypeScript | correo | Prueba | Media |
| `frontend/src/features/correo/lib/htmlSeguro.ts` | ts | TypeScript | correo | — | Baja |
| `frontend/src/features/correo/pages/RetenidosPage.tsx` | tsx | TypeScript (React) | correo | Página | Baja |
| `frontend/src/features/correo/types.ts` | ts | TypeScript | correo | — | Baja |
| `frontend/src/features/cuenta/components/CambiarPasswordForm.tsx` | tsx | TypeScript (React) | cuenta | Componente | Baja |
| `frontend/src/features/cuenta/pages/CambioObligatorioPage.tsx` | tsx | TypeScript (React) | cuenta | Página | Baja |
| `frontend/src/features/cuenta/pages/CuentaSeguridadPage.tsx` | tsx | TypeScript (React) | cuenta | Página | Baja |
| `frontend/src/features/evidencias/api/evidenciasApi.ts` | ts | TypeScript | evidencias | Cliente HTTP | Media |
| `frontend/src/features/evidencias/components/EvidenciasPanel.tsx` | tsx | TypeScript (React) | evidencias | Componente | Baja |
| `frontend/src/features/evidencias/evidencias.test.tsx` | tsx | TypeScript (React) | evidencias | Prueba | Media |
| `frontend/src/features/evidencias/hooks/useEvidencias.ts` | ts | TypeScript | evidencias | Hook | Baja |
| `frontend/src/features/evidencias/types.ts` | ts | TypeScript | evidencias | — | Baja |
| `frontend/src/features/fuentes/api/fuentesApi.ts` | ts | TypeScript | fuentes | Cliente HTTP | Media |
| `frontend/src/features/fuentes/components/AsistentePolitica.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/CredencialesDialog.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/CredencialesGatewayDialog.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/FuenteFormDialog.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/Interruptor.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/Modal.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/PoliticasCorreoDialog.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/PoliticasCorreoPanel.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/SimuladorPoliticas.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/VerificacionPanel.tsx` | tsx | TypeScript (React) | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/components/politicasModelo.test.ts` | ts | TypeScript | fuentes | Componente | Media |
| `frontend/src/features/fuentes/components/politicasModelo.ts` | ts | TypeScript | fuentes | Componente | Baja |
| `frontend/src/features/fuentes/fuentes.test.tsx` | tsx | TypeScript (React) | fuentes | Prueba | Media |
| `frontend/src/features/fuentes/hooks/useFuentes.ts` | ts | TypeScript | fuentes | Hook | Baja |
| `frontend/src/features/fuentes/pages/FuentesPage.tsx` | tsx | TypeScript (React) | fuentes | Página | Baja |
| `frontend/src/features/fuentes/pages/PoliticasCorreoPage.tsx` | tsx | TypeScript (React) | fuentes | Página | Baja |
| `frontend/src/features/fuentes/types.ts` | ts | TypeScript | fuentes | — | Baja |
| `frontend/src/features/ia/api/chatApi.ts` | ts | TypeScript | ia | Cliente HTTP | Media |
| `frontend/src/features/ia/api/iaApi.ts` | ts | TypeScript | ia | Cliente HTTP | Media |
| `frontend/src/features/ia/chat.test.tsx` | tsx | TypeScript (React) | ia | Prueba | Media |
| `frontend/src/features/ia/components/AsistenteFlotante.tsx` | tsx | TypeScript (React) | ia | Componente | Baja |
| `frontend/src/features/ia/components/HiloChat.tsx` | tsx | TypeScript (React) | ia | Componente | Baja |
| `frontend/src/features/ia/components/IaPanel.tsx` | tsx | TypeScript (React) | ia | Componente | Baja |
| `frontend/src/features/ia/components/NexoIcono.tsx` | tsx | TypeScript (React) | ia | Componente | Baja |
| `frontend/src/features/ia/components/TextoMarkdown.tsx` | tsx | TypeScript (React) | ia | Componente | Baja |
| `frontend/src/features/ia/hooks/useChat.ts` | ts | TypeScript | ia | Hook | Baja |
| `frontend/src/features/ia/hooks/useIa.ts` | ts | TypeScript | ia | Hook | Baja |
| `frontend/src/features/ia/hooks/usePaginaActual.ts` | ts | TypeScript | ia | Hook | Baja |
| `frontend/src/features/ia/ia.test.tsx` | tsx | TypeScript (React) | ia | Prueba | Media |
| `frontend/src/features/ia/markdown.test.tsx` | tsx | TypeScript (React) | ia | Prueba | Media |
| `frontend/src/features/ia/pages/ChatPage.tsx` | tsx | TypeScript (React) | ia | Página | Baja |
| `frontend/src/features/ia/types.ts` | ts | TypeScript | ia | — | Baja |
| `frontend/src/features/incidents/api/incidentsApi.ts` | ts | TypeScript | incidents | Cliente HTTP | Media |
| `frontend/src/features/incidents/components/StateBadge.tsx` | tsx | TypeScript (React) | incidents | Componente | Baja |
| `frontend/src/features/incidents/hooks/useIncidents.ts` | ts | TypeScript | incidents | Hook | Baja |
| `frontend/src/features/incidents/incidents.test.tsx` | tsx | TypeScript (React) | incidents | Prueba | Media |
| `frontend/src/features/incidents/pages/IncidentDetailPage.tsx` | tsx | TypeScript (React) | incidents | Página | Baja |
| `frontend/src/features/incidents/pages/IncidentFormPage.tsx` | tsx | TypeScript (React) | incidents | Página | Baja |
| `frontend/src/features/incidents/pages/IncidentListPage.tsx` | tsx | TypeScript (React) | incidents | Página | Baja |
| `frontend/src/features/incidents/schemas/incidentSchemas.ts` | ts | TypeScript | incidents | Esquema de validación | Baja |
| `frontend/src/features/incidents/types.ts` | ts | TypeScript | incidents | — | Baja |
| `frontend/src/features/incidents/utils/estados.ts` | ts | TypeScript | incidents | — | Baja |
| `frontend/src/features/mfa/api/mfaApi.ts` | ts | TypeScript | mfa | MFA | Media |
| `frontend/src/features/mfa/components/AsistenteInscripcion.tsx` | tsx | TypeScript (React) | mfa | MFA | Baja |
| `frontend/src/features/mfa/components/CodigosRecuperacion.tsx` | tsx | TypeScript (React) | mfa | MFA | Baja |
| `frontend/src/features/mfa/components/ConfirmarMfaDialog.tsx` | tsx | TypeScript (React) | mfa | MFA | Baja |
| `frontend/src/features/mfa/components/MetodosInscripcion.tsx` | tsx | TypeScript (React) | mfa | MFA | Baja |
| `frontend/src/features/mfa/components/QrOtpauth.tsx` | tsx | TypeScript (React) | mfa | MFA | Baja |
| `frontend/src/features/mfa/components/SeccionMfa.tsx` | tsx | TypeScript (React) | mfa | MFA | Baja |
| `frontend/src/features/mfa/hooks/useFactores.ts` | ts | TypeScript | mfa | MFA | Baja |
| `frontend/src/features/mfa/metodos.ts` | ts | TypeScript | mfa | MFA | Baja |
| `frontend/src/features/mfa/mfa.test.tsx` | tsx | TypeScript (React) | mfa | MFA | Media |
| `frontend/src/features/mfa/pages/InscripcionMfaObligatoriaPage.tsx` | tsx | TypeScript (React) | mfa | MFA | Baja |
| `frontend/src/features/mfa/types.ts` | ts | TypeScript | mfa | MFA | Baja |
| `frontend/src/features/notificaciones/api/notificacionesApi.ts` | ts | TypeScript | notificaciones | Cliente HTTP | Media |
| `frontend/src/features/notificaciones/components/Campana.tsx` | tsx | TypeScript (React) | notificaciones | Componente | Baja |
| `frontend/src/features/notificaciones/hooks/useNotificaciones.ts` | ts | TypeScript | notificaciones | Hook | Baja |
| `frontend/src/features/notificaciones/notificaciones.test.tsx` | tsx | TypeScript (React) | notificaciones | Prueba | Media |
| `frontend/src/features/notificaciones/pages/NotificacionesPage.tsx` | tsx | TypeScript (React) | notificaciones | Página | Baja |
| `frontend/src/features/organizacion/api/organizacionApi.ts` | ts | TypeScript | organizacion | Cliente HTTP | Media |
| `frontend/src/features/organizacion/components/LogoOrg.tsx` | tsx | TypeScript (React) | organizacion | Componente | Baja |
| `frontend/src/features/organizacion/hooks/useIdentidad.ts` | ts | TypeScript | organizacion | Hook | Baja |
| `frontend/src/features/organizacion/hooks/useOrganizacion.ts` | ts | TypeScript | organizacion | Hook | Baja |
| `frontend/src/features/organizacion/lib/identidad.ts` | ts | TypeScript | organizacion | — | Baja |
| `frontend/src/features/organizacion/organizacion.test.tsx` | tsx | TypeScript (React) | organizacion | Prueba | Media |
| `frontend/src/features/organizacion/pages/OrganizacionPage.tsx` | tsx | TypeScript (React) | organizacion | Página | Baja |
| `frontend/src/features/organizacion/schemas/organizacionSchema.ts` | ts | TypeScript | organizacion | Esquema de validación | Baja |
| `frontend/src/features/organizacion/types.ts` | ts | TypeScript | organizacion | — | Baja |
| `frontend/src/features/plataforma/api/plataformaApi.ts` | ts | TypeScript | plataforma | Cliente HTTP | Media |
| `frontend/src/features/plataforma/components/DedicadasWazuh.tsx` | tsx | TypeScript (React) | plataforma | Componente | Baja |
| `frontend/src/features/plataforma/pages/ActivarPage.tsx` | tsx | TypeScript (React) | plataforma | Página | Baja |
| `frontend/src/features/plataforma/pages/PlataformaPage.tsx` | tsx | TypeScript (React) | plataforma | Página | Baja |
| `frontend/src/features/plataforma/plataforma.test.tsx` | tsx | TypeScript (React) | plataforma | Prueba | Media |
| `frontend/src/features/riesgos/api/riesgosApi.ts` | ts | TypeScript | riesgos | Cliente HTTP | Media |
| `frontend/src/features/riesgos/components/MatrizRiesgo.tsx` | tsx | TypeScript (React) | riesgos | Componente | Baja |
| `frontend/src/features/riesgos/components/NivelBadge.tsx` | tsx | TypeScript (React) | riesgos | Componente | Baja |
| `frontend/src/features/riesgos/components/RiesgoPanel.tsx` | tsx | TypeScript (React) | riesgos | Componente | Baja |
| `frontend/src/features/riesgos/hooks/useRiesgos.ts` | ts | TypeScript | riesgos | Hook | Baja |
| `frontend/src/features/riesgos/pages/RiesgosPage.tsx` | tsx | TypeScript (React) | riesgos | Página | Baja |
| `frontend/src/features/riesgos/riesgos.test.tsx` | tsx | TypeScript (React) | riesgos | Prueba | Media |
| `frontend/src/features/riesgos/schemas/riesgoSchema.ts` | ts | TypeScript | riesgos | Esquema de validación | Baja |
| `frontend/src/features/riesgos/types.ts` | ts | TypeScript | riesgos | — | Baja |
| `frontend/src/features/riesgos/utils/riesgo.ts` | ts | TypeScript | riesgos | — | Baja |
| `frontend/src/features/seguridad/api/seguridadApi.ts` | ts | TypeScript | seguridad | Cliente HTTP | Media |
| `frontend/src/features/seguridad/components/ConfirmarGuardado.tsx` | tsx | TypeScript (React) | seguridad | Componente | Baja |
| `frontend/src/features/seguridad/components/Interruptor.tsx` | tsx | TypeScript (React) | seguridad | Componente | Baja |
| `frontend/src/features/seguridad/components/MfaTab.tsx` | tsx | TypeScript (React) | seguridad | Componente | Baja |
| `frontend/src/features/seguridad/components/PoliticaPasswordTab.tsx` | tsx | TypeScript (React) | seguridad | Componente | Baja |
| `frontend/src/features/seguridad/hooks/useSeguridad.ts` | ts | TypeScript | seguridad | Hook | Baja |
| `frontend/src/features/seguridad/lib/formulario.test.ts` | ts | TypeScript | seguridad | Prueba | Media |
| `frontend/src/features/seguridad/lib/formulario.ts` | ts | TypeScript | seguridad | — | Baja |
| `frontend/src/features/seguridad/pages/SeguridadPage.tsx` | tsx | TypeScript (React) | seguridad | Página | Baja |
| `frontend/src/features/seguridad/seguridad.test.tsx` | tsx | TypeScript (React) | seguridad | Prueba | Media |
| `frontend/src/features/seguridad/types.ts` | ts | TypeScript | seguridad | — | Baja |
| `frontend/src/features/senales/api/senalesApi.ts` | ts | TypeScript | senales | Cliente HTTP | Media |
| `frontend/src/features/senales/components/DatosTecnicos.tsx` | tsx | TypeScript (React) | senales | Componente | Baja |
| `frontend/src/features/senales/components/EstadoSenalBadge.tsx` | tsx | TypeScript (React) | senales | Componente | Baja |
| `frontend/src/features/senales/components/MotivoDialog.tsx` | tsx | TypeScript (React) | senales | Componente | Baja |
| `frontend/src/features/senales/hooks/useSenales.ts` | ts | TypeScript | senales | Hook | Baja |
| `frontend/src/features/senales/pages/SenalDetailPage.tsx` | tsx | TypeScript (React) | senales | Página | Baja |
| `frontend/src/features/senales/pages/SenalesPage.tsx` | tsx | TypeScript (React) | senales | Página | Baja |
| `frontend/src/features/senales/senales.test.tsx` | tsx | TypeScript (React) | senales | Prueba | Media |
| `frontend/src/features/senales/types.ts` | ts | TypeScript | senales | — | Baja |
| `frontend/src/features/shell/bienvenida.test.tsx` | tsx | TypeScript (React) | shell | Prueba | Media |
| `frontend/src/features/shell/components/BienvenidaPrimerAcceso.tsx` | tsx | TypeScript (React) | shell | Componente | Baja |
| `frontend/src/features/shell/navigation.ts` | ts | TypeScript | shell | — | Baja |
| `frontend/src/features/shell/pages/ComingSoonPage.tsx` | tsx | TypeScript (React) | shell | Página | Baja |
| `frontend/src/features/shell/pages/ErrorPage.tsx` | tsx | TypeScript (React) | shell | Página | Baja |
| `frontend/src/features/shell/pages/ForbiddenPage.tsx` | tsx | TypeScript (React) | shell | Página | Baja |
| `frontend/src/features/shell/pages/HomePage.tsx` | tsx | TypeScript (React) | shell | Página | Baja |
| `frontend/src/features/shell/pages/NotFoundPage.tsx` | tsx | TypeScript (React) | shell | Página | Baja |
| `frontend/src/i18n/index.ts` | ts | TypeScript | frontend/src | i18n | Baja |
| `frontend/src/i18n/locales/en.ts` | ts | TypeScript | frontend/src | i18n | Baja |
| `frontend/src/i18n/locales/es.ts` | ts | TypeScript | frontend/src | i18n | Baja |
| `frontend/src/i18n/types.ts` | ts | TypeScript | frontend/src | i18n | Baja |
| `frontend/src/main.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/shared/api/http.ts` | ts | TypeScript | frontend/src | Cliente HTTP | Media |
| `frontend/src/shared/components/LanguageSwitcher.tsx` | tsx | TypeScript (React) | frontend/src | Componente | Baja |
| `frontend/src/shared/components/Logo.tsx` | tsx | TypeScript (React) | frontend/src | Componente | Baja |
| `frontend/src/shared/components/MenuSelector.tsx` | tsx | TypeScript (React) | frontend/src | Componente | Baja |
| `frontend/src/shared/components/ThemeSwitcher.tsx` | tsx | TypeScript (React) | frontend/src | Componente | Baja |
| `frontend/src/shared/lib/codigosError.test.ts` | ts | TypeScript | frontend/src | Prueba | Media |
| `frontend/src/shared/lib/errores.test.ts` | ts | TypeScript | frontend/src | Prueba | Media |
| `frontend/src/shared/lib/errores.ts` | ts | TypeScript | frontend/src | — | Baja |
| `frontend/src/shared/lib/format.ts` | ts | TypeScript | frontend/src | — | Baja |
| `frontend/src/shared/prefs.test.tsx` | tsx | TypeScript (React) | frontend/src | Prueba | Media |
| `frontend/src/shared/theme/ThemeProvider.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/shared/theme/themeContext.ts` | ts | TypeScript | frontend/src | — | Baja |
| `frontend/src/shared/ui/Actualizar.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/shared/ui/Alert.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/shared/ui/BackButton.test.tsx` | tsx | TypeScript (React) | frontend/src | Prueba | Media |
| `frontend/src/shared/ui/BackButton.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/shared/ui/Button.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/shared/ui/Field.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/styles/index.css` | css | CSS | frontend/src | Estilos | Baja |
| `frontend/src/styles/tokens.css` | css | CSS | frontend/src | Estilos | Baja |
| `frontend/src/test/helpers.tsx` | tsx | TypeScript (React) | frontend/src | — | Baja |
| `frontend/src/test/setup.ts` | ts | TypeScript | frontend/src | — | Baja |

## frontend (otros) (17 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `frontend/.gitignore` | gitignore | Otro | frontend/.gitignore | — | Baja |
| `frontend/e2e/asistente.spec.ts` | ts | TypeScript | frontend/e2e | Prueba | Media |
| `frontend/e2e/humo.spec.ts` | ts | TypeScript | frontend/e2e | Prueba | Media |
| `frontend/e2e/mfa-totp.spec.ts` | ts | TypeScript | frontend/e2e | Prueba | Media |
| `frontend/e2e/plataforma.spec.ts` | ts | TypeScript | frontend/e2e | Prueba | Media |
| `frontend/e2e/real.spec.ts` | ts | TypeScript | frontend/e2e | Prueba | Media |
| `frontend/e2e/totp.ts` | ts | TypeScript | frontend/e2e | — | Baja |
| `frontend/eslint.config.js` | js | JavaScript | frontend/eslint.config.js | — | Baja |
| `frontend/index.html` | html | HTML | frontend/index.html | — | Baja |
| `frontend/package.json` | json | JSON | frontend/package.json | — | Baja |
| `frontend/playwright.config.ts` | ts | TypeScript | frontend/playwright.config.ts | — | Baja |
| `frontend/pnpm-lock.yaml` | yaml | YAML | frontend/pnpm-lock.yaml | — | Baja |
| `frontend/public/preferencias-iniciales.js` | js | JavaScript | frontend/public | — | Baja |
| `frontend/tsconfig.app.json` | json | JSON | frontend/tsconfig.app.json | — | Baja |
| `frontend/tsconfig.json` | json | JSON | frontend/tsconfig.json | — | Baja |
| `frontend/tsconfig.node.json` | json | JSON | frontend/tsconfig.node.json | — | Baja |
| `frontend/vite.config.ts` | ts | TypeScript | frontend/vite.config.ts | — | Baja |

## gateway (15 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `gateway/adaptador/incidesec_adaptador.py` | py | Python | gateway/adaptador | — | Alta |
| `gateway/adaptador/test_adaptador.py` | py | Python | gateway/adaptador | — | Alta |
| `gateway/rspamd/incidesec_politicas.lua` | lua | Lua | gateway/rspamd | — | Alta |
| `gateway/rspamd/local.d/actions.conf` | conf | Config (Rspamd) | gateway/rspamd | — | Alta |
| `gateway/rspamd/local.d/metadata_exporter.conf` | conf | Config (Rspamd) | gateway/rspamd | — | Alta |
| `gateway/rspamd/test_incidesec_politicas.lua` | lua | Lua | gateway/rspamd | — | Alta |
| `gateway/scripts/activar-ordenes.sh` | sh | Bash | gateway/scripts | — | Alta |
| `gateway/scripts/comprobar-permisos-servicio.sh` | sh | Bash | gateway/scripts | — | Alta |
| `gateway/scripts/empaquetar-pruebas-linux.ps1` | ps1 | PowerShell | gateway/scripts | — | Alta |
| `gateway/scripts/incidesec-postcat` | — | Otro | gateway/scripts | — | Alta |
| `gateway/scripts/incidesec-postsuper` | — | Otro | gateway/scripts | — | Alta |
| `gateway/scripts/instalar-ingesta.sh` | sh | Bash | gateway/scripts | — | Alta |
| `gateway/scripts/instalar-ordenes.sh` | sh | Bash | gateway/scripts | — | Alta |
| `gateway/scripts/instalar-politicas.sh` | sh | Bash | gateway/scripts | — | Alta |
| `gateway/simulacion/ciclo_simulado.py` | py | Python | gateway/simulacion | — | Alta |

## ia (47 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `ia/.gitignore` | gitignore | Otro | ia/.gitignore | — | Baja |
| `ia/incidesec_ia/__init__.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/acuerdo.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/anotacion.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/asistente.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/comparar_cv.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/__init__.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/ait_ads.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/comun.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/cruce.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/descarga.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/eurepoc.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/meajor.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/spaphish.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/tarea.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/corpus/vcdb_ampliado.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/ensayo_sintetico.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/entrenar.py` | py | Python | ia/incidesec_ia | — | Alta |
| `ia/incidesec_ia/esquema.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/evaluar.py` | py | Python | ia/incidesec_ia | — | Alta |
| `ia/incidesec_ia/experimento.py` | py | Python | ia/incidesec_ia | — | Alta |
| `ia/incidesec_ia/graficas.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/importar.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/limpieza.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/particion.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/recuperar.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/rendimiento_llm.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/resumir.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/sugerencia.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/incidesec_ia/vcdb_piloto.py` | py | Python | ia/incidesec_ia | — | Baja |
| `ia/pyproject.toml` | toml | TOML | ia/pyproject.toml | — | Baja |
| `ia/requirements-dev.txt` | txt | Texto | ia/requirements-dev.txt | — | Baja |
| `ia/requirements-servicio.txt` | txt | Texto | ia/requirements-servicio.txt | — | Baja |
| `ia/requirements.txt` | txt | Texto | ia/requirements.txt | — | Baja |
| `ia/servicio/__init__.py` | py | Python | ia/servicio | Service | Alta |
| `ia/servicio/app.py` | py | Python | ia/servicio | Service | Alta |
| `ia/tests/conftest.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_anotacion.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_asistente_sugerencia.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_corpus.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_esquema_importar.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_experimento.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_limpieza_particion.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_modelo.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_recuperar_resumir.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_servicio.py` | py | Python | ia/tests | — | Media |
| `ia/tests/test_vcdb_acuerdo.py` | py | Python | ia/tests | — | Media |

## deploy (12 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `deploy/demo-windows/Caddyfile` | — | Otro | deploy/demo-windows | — | Media |
| `deploy/demo-windows/aplicar-v9-staging.ps1` | ps1 | PowerShell | deploy/demo-windows | — | Media |
| `deploy/demo-windows/cloudflared-config.yml.ejemplo` | ejemplo | Otro | deploy/demo-windows | — | Media |
| `deploy/demo-windows/iniciar-demo.ps1` | ps1 | PowerShell | deploy/demo-windows | — | Media |
| `deploy/demo-windows/preparar-bd.ps1` | ps1 | PowerShell | deploy/demo-windows | — | Media |
| `deploy/staging/.env.ejemplo` | ejemplo | Otro | deploy/staging | — | Media |
| `deploy/staging/Caddyfile` | — | Otro | deploy/staging | — | Media |
| `deploy/staging/backend.Dockerfile` | Dockerfile | Otro | deploy/staging | — | Media |
| `deploy/staging/docker-compose.yml` | yml | YAML | deploy/staging | — | Media |
| `deploy/staging/ia.Dockerfile` | Dockerfile | Otro | deploy/staging | — | Media |
| `deploy/staging/preparar-bd.sh` | sh | Bash | deploy/staging | — | Media |
| `deploy/staging/respaldo.sh` | sh | Bash | deploy/staging | — | Media |

## .github y .claude (1 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `.github/workflows/ci.yml` | yml | YAML | .github/workflows | — | Baja |

## raíz (3 archivos)

| Ruta | Ext. | Lenguaje | Módulo | Capa | Prioridad |
|---|---|---|---|---|---|
| `.gitattributes` | gitattributes | Otro | .gitattributes | — | Baja |
| `.gitignore` | gitignore | Otro | .gitignore | — | Baja |
| `.gitleaks.toml` | toml | TOML | .gitleaks.toml | — | Baja |

## Excluidos del detalle

- `ia/datos/`: 11 archivos versionados (manifiestos de corpus, sin datos crudos).
- Markdown versionados: 215.
- Binarios e imágenes versionados: 7.
- Sin versionar (no inventariados por contenido): `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` (3 archivos: un .docx, un .md y un .sql de propuesta; decisión H-10 pendiente), `deploy/demo-windows/Caddyfile.bak-20261116-230115`, `.postman/` y `postman/` (carpetas de la aplicación Postman).
