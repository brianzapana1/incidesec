# 07_INTEGRACIONES — Índice de métodos y cobertura documental

> Creado el 2026-11-24 sobre `main` en `198693f`. Generado con un extractor sobre el código fuente (comentarios y cadenas eliminados, llaves contadas) y **contrastado con `javap -p`** sobre `backend/target/classes`: los 462 elementos explícitos aparecen en `javap` con el mismo nombre y número de parámetros, y todo lo que aparece solo en `javap` es implícito (`01_INVENTARIO_Y_RESPONSABILIDADES.md` §2). Un script comprobó que cada línea citada contiene la declaración.
>
> **Criterio:** `EXPLICADO_COMPLETO` significa que el elemento tiene una sección A–J, o una fila de tabla con un A–J común del archivo, en el documento indicado.

## 1. Totales

| Medida | Total | Explicado completo | Cobertura documental |
|---|---:|---:|---:|
| Archivos de producción | 53 | 53 | 100 % |
| Tipos (61 clases, 93 records, 2 interfaces y 1 enum) | 157 | 157 | 100 % |
| Métodos y constructores explícitos | 462 | 462 | 100 % |
| Archivos de prueba | 32 | 32 | 100 % |
| Pruebas (`@Test`) | 197 | 197 (una fila por prueba en `ARCHIVOS/12_PRUEBAS.md`) | 100 % |
| Flujos de punta a punta | 14 (I-01 a I-14), más el recorrido común y la §9 del servidor SMTP propio | 14 | 100 % |

**Fórmula:** 462 / 462 × 100 = **100 %** de los métodos y constructores. No hay elementos parciales.

**Lo que esta cifra NO significa:**
- **No** es cobertura de pruebas, y en esta tarea **no** se ejecutaron pruebas (`ARCHIVOS/12_PRUEBAS.md` §3 dice lo que no cubren).
- Queda POR_VERIFICAR el estado actual de V9 en `incidesec_staging` (H-INT-16) y cómo muestra el frontend el HTML del contenido bajo demanda (`ARCHIVOS/11_DTO.md` §3). El POR_VERIFICAR heredado de Plataforma (secretos en la configuración JSON) queda **resuelto** con una limitación declarada (`ARCHIVOS/03_FUENTES.md` §1.4, H-INT-01).

## 2. Tipos (157)

| # | Tipo | Clase | Archivo | Líneas | Documento |
|---:|---|---|---|---|---|
| 1 | `ColectorSecurityConfig` | class | `config/ColectorSecurityConfig.java` | 38–138 | `ARCHIVOS/01 §1` |
| 2 | `ColectorSecurityConfig.ColectorAuthentication` | class | `config/ColectorSecurityConfig.java` | 48–66 | `ARCHIVOS/01 §1` |
| 3 | `ColectorSecurityConfig.ColectorFilter` | class | `config/ColectorSecurityConfig.java` | 88–137 | `ARCHIVOS/01 §1` |
| 4 | `WazuhPullConfig` | class | `config/WazuhPullConfig.java` | 41–103 | `ARCHIVOS/01 §2` |
| 5 | `CorreoRepositorio` | class | `repositorio/CorreoRepositorio.java` | 13–56 | `ARCHIVOS/05 §2` |
| 6 | `CredencialFuenteRepositorio` | class | `repositorio/CredencialFuenteRepositorio.java` | 18–126 | `ARCHIVOS/02 §4` |
| 7 | `CredencialFuenteRepositorio.Fila` | record | `repositorio/CredencialFuenteRepositorio.java` | 21–23 | `ARCHIVOS/02 §4` |
| 8 | `CredencialFuenteRepositorio.Vigente` | record | `repositorio/CredencialFuenteRepositorio.java` | 26–27 | `ARCHIVOS/02 §4` |
| 9 | `CredencialSalienteRepositorio` | class | `repositorio/CredencialSalienteRepositorio.java` | 18–114 | `ARCHIVOS/10 §4` |
| 10 | `CredencialSalienteRepositorio.Metadatos` | record | `repositorio/CredencialSalienteRepositorio.java` | 20–21 | `ARCHIVOS/10 §4` |
| 11 | `CredencialSalienteRepositorio.Activa` | record | `repositorio/CredencialSalienteRepositorio.java` | 24–29 | `ARCHIVOS/10 §4` |
| 12 | `CredencialSalienteRepositorio.PorRecifrar` | record | `repositorio/CredencialSalienteRepositorio.java` | 32–38 | `ARCHIVOS/10 §4` |
| 13 | `FuenteRepositorio` | class | `repositorio/FuenteRepositorio.java` | 16–193 | `ARCHIVOS/03 §3` |
| 14 | `FuenteRepositorio.Fila` | record | `repositorio/FuenteRepositorio.java` | 18–21 | `ARCHIVOS/03 §3` |
| 15 | `FuenteRepositorio.UltimoSondeo` | record | `repositorio/FuenteRepositorio.java` | 49–50 | `ARCHIVOS/03 §3` |
| 16 | `FuenteRepositorio.Programable` | record | `repositorio/FuenteRepositorio.java` | 63–64 | `ARCHIVOS/03 §3` |
| 17 | `FuenteRepositorio.Dedicada` | record | `repositorio/FuenteRepositorio.java` | 131–133 | `ARCHIVOS/03 §3` |
| 18 | `IngestaRepositorio` | class | `repositorio/IngestaRepositorio.java` | 12–122 | `ARCHIVOS/04 §2` |
| 19 | `IngestaRepositorio.Ejecucion` | record | `repositorio/IngestaRepositorio.java` | 14–15 | `ARCHIVOS/04 §2` |
| 20 | `IngestaRepositorio.Actividad` | record | `repositorio/IngestaRepositorio.java` | 52–53 | `ARCHIVOS/04 §2` |
| 21 | `OrdenCorreoRepositorio` | class | `repositorio/OrdenCorreoRepositorio.java` | 15–284 | `ARCHIVOS/06 §1` |
| 22 | `OrdenCorreoRepositorio.Orden` | record | `repositorio/OrdenCorreoRepositorio.java` | 17–20 | `ARCHIVOS/06 §1` |
| 23 | `OrdenCorreoRepositorio.Politica` | record | `repositorio/OrdenCorreoRepositorio.java` | 23–24 | `ARCHIVOS/06 §1` |
| 24 | `OrdenCorreoRepositorio.Mensaje` | record | `repositorio/OrdenCorreoRepositorio.java` | 27–28 | `ARCHIVOS/06 §1` |
| 25 | `OrdenCorreoRepositorio.Retenido` | record | `repositorio/OrdenCorreoRepositorio.java` | 31–34 | `ARCHIVOS/06 §1` |
| 26 | `OrdenCorreoRepositorio.Expirada` | record | `repositorio/OrdenCorreoRepositorio.java` | 195–196 | `ARCHIVOS/06 §1` |
| 27 | `PoliticaCorreoRepositorio` | class | `repositorio/PoliticaCorreoRepositorio.java` | 18–153 | `ARCHIVOS/07 §3` |
| 28 | `PoliticaCorreoRepositorio.Politica` | record | `repositorio/PoliticaCorreoRepositorio.java` | 20–23 | `ARCHIVOS/07 §3` |
| 29 | `PoliticaCorreoRepositorio.Despliegue` | record | `repositorio/PoliticaCorreoRepositorio.java` | 25–27 | `ARCHIVOS/07 §3` |
| 30 | `AsignacionesWazuh` | class | `servicio/AsignacionesWazuh.java` | 22–111 | `ARCHIVOS/09 §1` |
| 31 | `AutenticadorColector` | class | `servicio/AutenticadorColector.java` | 27–94 | `ARCHIVOS/02 §3` |
| 32 | `AutenticadorColector.ContextoColector` | record | `servicio/AutenticadorColector.java` | 31–32 | `ARCHIVOS/02 §3` |
| 33 | `CifradoCredenciales` | class | `servicio/CifradoCredenciales.java` | 31–131 | `ARCHIVOS/10 §3` |
| 34 | `CifradoCredenciales.Cifrado` | record | `servicio/CifradoCredenciales.java` | 33–38 | `ARCHIVOS/10 §3` |
| 35 | `CifradoCredenciales.Ilegible` | class | `servicio/CifradoCredenciales.java` | 41–45 | `ARCHIVOS/10 §3` |
| 36 | `ClaveApi` | class | `servicio/ClaveApi.java` | 20–81 | `ARCHIVOS/02 §1` |
| 37 | `ClaveApi.Generada` | record | `servicio/ClaveApi.java` | 30–39 | `ARCHIVOS/02 §1` |
| 38 | `ClaveApi.Presentada` | record | `servicio/ClaveApi.java` | 42–48 | `ARCHIVOS/02 §1` |
| 39 | `ClavesSecretas` | class | `servicio/ClavesSecretas.java` | 20–52 | `ARCHIVOS/03 §2` |
| 40 | `ClienteHttpsFijado` | class | `servicio/ClienteHttpsFijado.java` | 30–241 | `ARCHIVOS/10 §2` |
| 41 | `ClienteHttpsFijado.Respuesta` | record | `servicio/ClienteHttpsFijado.java` | 32–36 | `ARCHIVOS/10 §2` |
| 42 | `ClienteHttpsFijado.Fallo` | class | `servicio/ClienteHttpsFijado.java` | 38–49 | `ARCHIVOS/10 §2` |
| 43 | `ContenidoCorreoService` | class | `servicio/ContenidoCorreoService.java` | 41–191 | `ARCHIVOS/06 §6` |
| 44 | `ContenidoCorreoService.Solicitud` | class | `servicio/ContenidoCorreoService.java` | 49–62 | `ARCHIVOS/06 §6` |
| 45 | `CorreoIngestaService` | class | `servicio/CorreoIngestaService.java` | 24–81 | `ARCHIVOS/05 §3` |
| 46 | `CorreoNormalizador` | class | `servicio/CorreoNormalizador.java` | 35–242 | `ARCHIVOS/05 §1` |
| 47 | `CorreoNormalizador.Adjunto` | record | `servicio/CorreoNormalizador.java` | 55–56 | `ARCHIVOS/05 §1` |
| 48 | `CorreoNormalizador.Normalizado` | record | `servicio/CorreoNormalizador.java` | 59–64 | `ARCHIVOS/05 §1` |
| 49 | `CredencialFuenteService` | class | `servicio/CredencialFuenteService.java` | 33–183 | `ARCHIVOS/02 §5` |
| 50 | `CredencialSalienteService` | class | `servicio/CredencialSalienteService.java` | 33–194 | `ARCHIVOS/10 §5` |
| 51 | `DestinoSaliente` | class | `servicio/DestinoSaliente.java` | 24–235 | `ARCHIVOS/10 §1` |
| 52 | `DestinoSaliente.Confiable` | record | `servicio/DestinoSaliente.java` | 32–57 | `ARCHIVOS/10 §1` |
| 53 | `DestinoSaliente.Validado` | record | `servicio/DestinoSaliente.java` | 72–73 | `ARCHIVOS/10 §1` |
| 54 | `DestinoSaliente.Rechazado` | class | `servicio/DestinoSaliente.java` | 75–86 | `ARCHIVOS/10 §1` |
| 55 | `FuenteService` | class | `servicio/FuenteService.java` | 29–154 | `ARCHIVOS/03 §4` |
| 56 | `FuenteValidador` | class | `servicio/FuenteValidador.java` | 22–175 | `ARCHIVOS/03 §1` |
| 57 | `FuenteValidador.Tipo` | enum | `servicio/FuenteValidador.java` | 102–102 | `ARCHIVOS/03 §1` |
| 58 | `IngestaService` | class | `servicio/IngestaService.java` | 39–122 | `ARCHIVOS/04 §3` |
| 59 | `IngestaService.ContextoFuente` | record | `servicio/IngestaService.java` | 42–43 | `ARCHIVOS/04 §3` |
| 60 | `IngestaService.Procesador` | interface | `servicio/IngestaService.java` | 47–49 | `ARCHIVOS/04 §3` |
| 61 | `LimitadorColector` | class | `servicio/LimitadorColector.java` | 21–86 | `ARCHIVOS/02 §2` |
| 62 | `LimitadorColector.Ventana` | record | `servicio/LimitadorColector.java` | 23–24 | `ARCHIVOS/02 §2` |
| 63 | `NormalizadorSenal` | class | `servicio/NormalizadorSenal.java` | 24–115 | `ARCHIVOS/04 §1` |
| 64 | `NormalizadorSenal.Normalizada` | record | `servicio/NormalizadorSenal.java` | 40–42 | `ARCHIVOS/04 §1` |
| 65 | `NormalizadorSenal.Rechazo` | class | `servicio/NormalizadorSenal.java` | 45–56 | `ARCHIVOS/04 §1` |
| 66 | `OperacionesWazuh` | class | `servicio/OperacionesWazuh.java` | 12–40 | `ARCHIVOS/08 §1` |
| 67 | `OperacionesWazuh.Operacion` | record | `servicio/OperacionesWazuh.java` | 14–15 | `ARCHIVOS/08 §1` |
| 68 | `OrdenCorreoService` | class | `servicio/OrdenCorreoService.java` | 41–311 | `ARCHIVOS/06 §2` |
| 69 | `OrdenesCorreoProgramado` | class | `servicio/OrdenesCorreoProgramado.java` | 17–39 | `ARCHIVOS/06 §3` |
| 70 | `PoliticaCorreoService` | class | `servicio/PoliticaCorreoService.java` | 47–292 | `ARCHIVOS/07 §4` |
| 71 | `PoliticaCorreoSimulador` | class | `servicio/PoliticaCorreoSimulador.java` | 19–140 | `ARCHIVOS/07 §2` |
| 72 | `PoliticaCorreoSimulador.Mensaje` | record | `servicio/PoliticaCorreoSimulador.java` | 25–27 | `ARCHIVOS/07 §2` |
| 73 | `PoliticaCorreoSimulador.Regla` | record | `servicio/PoliticaCorreoSimulador.java` | 29–30 | `ARCHIVOS/07 §2` |
| 74 | `PoliticaCorreoSimulador.Conflicto` | record | `servicio/PoliticaCorreoSimulador.java` | 33–34 | `ARCHIVOS/07 §2` |
| 75 | `PoliticaCorreoValidador` | class | `servicio/PoliticaCorreoValidador.java` | 26–188 | `ARCHIVOS/07 §1` |
| 76 | `SondeoWazuhProgramado` | class | `servicio/SondeoWazuhProgramado.java` | 15–28 | `ARCHIVOS/08 §4` |
| 77 | `VerificacionGatewayService` | class | `servicio/VerificacionGatewayService.java` | 43–159 | `ARCHIVOS/05 §4` |
| 78 | `VerificacionGatewayService.Resultado` | record | `servicio/VerificacionGatewayService.java` | 45–47 | `ARCHIVOS/05 §4` |
| 79 | `VerificacionWazuhService` | class | `servicio/VerificacionWazuhService.java` | 31–107 | `ARCHIVOS/09 §3` |
| 80 | `VerificacionWazuhService.AgenteVerificado` | record | `servicio/VerificacionWazuhService.java` | 33–34 | `ARCHIVOS/09 §3` |
| 81 | `VerificacionWazuhService.Resultado` | record | `servicio/VerificacionWazuhService.java` | 36–38 | `ARCHIVOS/09 §3` |
| 82 | `VinculacionWazuh` | class | `servicio/VinculacionWazuh.java` | 29–88 | `ARCHIVOS/09 §2` |
| 83 | `WazuhNormalizador` | class | `servicio/WazuhNormalizador.java` | 28–171 | `ARCHIVOS/08 §2` |
| 84 | `WazuhNormalizador.Alerta` | record | `servicio/WazuhNormalizador.java` | 39–42 | `ARCHIVOS/08 §2` |
| 85 | `WazuhPullService` | class | `servicio/WazuhPullService.java` | 56–622 | `ARCHIVOS/08 §3` |
| 86 | `WazuhPullService.Resultado` | record | `servicio/WazuhPullService.java` | 58–60 | `ARCHIVOS/08 §3` |
| 87 | `WazuhPullService.AlmacenCredenciales` | interface | `servicio/WazuhPullService.java` | 63–72 | `ARCHIVOS/08 §3` |
| 88 | `WazuhPullService.Credencial` | record | `servicio/WazuhPullService.java` | 74–79 | `ARCHIVOS/08 §3` |
| 89 | `WazuhPullService.Paso` | record | `servicio/WazuhPullService.java` | 178–179 | `ARCHIVOS/08 §3` |
| 90 | `WazuhPullService.AgenteVisible` | record | `servicio/WazuhPullService.java` | 182–183 | `ARCHIVOS/08 §3` |
| 91 | `WazuhPullService.Inspeccion` | record | `servicio/WazuhPullService.java` | 185–187 | `ARCHIVOS/08 §3` |
| 92 | `WazuhPullService.Conteo` | class | `servicio/WazuhPullService.java` | 312–315 | `ARCHIVOS/08 §3` |
| 93 | `WazuhPullService.Hit` | record | `servicio/WazuhPullService.java` | 422–423 | `ARCHIVOS/08 §3` |
| 94 | `ContenidoCorreoController` | class | `web/ContenidoCorreoController.java` | 30–60 | `ARCHIVOS/06 §7` |
| 95 | `CredencialFuenteController` | class | `web/CredencialFuenteController.java` | 33–73 | `ARCHIVOS/02 §6` |
| 96 | `FuenteController` | class | `web/FuenteController.java` | 39–150 | `ARCHIVOS/03 §5` |
| 97 | `GatewayOrdenesController` | class | `web/GatewayOrdenesController.java` | 25–42 | `ARCHIVOS/06 §5` |
| 98 | `GatewayPoliticasController` | class | `web/GatewayPoliticasController.java` | 29–47 | `ARCHIVOS/07 §6` |
| 99 | `IngestaController` | class | `web/IngestaController.java` | 26–47 | `ARCHIVOS/04 §4` |
| 100 | `OrdenCorreoController` | class | `web/OrdenCorreoController.java` | 39–116 | `ARCHIVOS/06 §4` |
| 101 | `PoliticaCorreoController` | class | `web/PoliticaCorreoController.java` | 33–91 | `ARCHIVOS/07 §5` |
| 102 | `ContenidoCorreoDtos` | class | `web/dto/ContenidoCorreoDtos.java` | 18–51 | `ARCHIVOS/11` |
| 103 | `ContenidoCorreoDtos.Adjunto` | record | `web/dto/ContenidoCorreoDtos.java` | 26–27 | `ARCHIVOS/11` |
| 104 | `ContenidoCorreoDtos.ContenidoMensaje` | record | `web/dto/ContenidoCorreoDtos.java` | 30–34 | `ARCHIVOS/11` |
| 105 | `ContenidoCorreoDtos.SolicitudContenidoResponse` | record | `web/dto/ContenidoCorreoDtos.java` | 37–38 | `ARCHIVOS/11` |
| 106 | `ContenidoCorreoDtos.PendienteContenido` | record | `web/dto/ContenidoCorreoDtos.java` | 41–42 | `ARCHIVOS/11` |
| 107 | `ContenidoCorreoDtos.PendientesContenido` | record | `web/dto/ContenidoCorreoDtos.java` | 44–45 | `ARCHIVOS/11` |
| 108 | `ContenidoCorreoDtos.ResultadoContenidoRequest` | record | `web/dto/ContenidoCorreoDtos.java` | 48–50 | `ARCHIVOS/11` |
| 109 | `CorreoDtos` | class | `web/dto/CorreoDtos.java` | 17–46 | `ARCHIVOS/11` |
| 110 | `CorreoDtos.SimboloRspamd` | record | `web/dto/CorreoDtos.java` | 23–24 | `ARCHIVOS/11` |
| 111 | `CorreoDtos.AdjuntoCorreo` | record | `web/dto/CorreoDtos.java` | 27–28 | `ARCHIVOS/11` |
| 112 | `CorreoDtos.EventoCorreo` | record | `web/dto/CorreoDtos.java` | 36–41 | `ARCHIVOS/11` |
| 113 | `CorreoDtos.LoteCorreoRequest` | record | `web/dto/CorreoDtos.java` | 43–45 | `ARCHIVOS/11` |
| 114 | `CredencialesDtos` | class | `web/dto/CredencialesDtos.java` | 12–42 | `ARCHIVOS/11` |
| 115 | `CredencialesDtos.CrearCredencialRequest` | record | `web/dto/CredencialesDtos.java` | 19–21 | `ARCHIVOS/11` |
| 116 | `CredencialesDtos.RotarCredencialRequest` | record | `web/dto/CredencialesDtos.java` | 24–26 | `ARCHIVOS/11` |
| 117 | `CredencialesDtos.RevocarCredencialRequest` | record | `web/dto/CredencialesDtos.java` | 28–29 | `ARCHIVOS/11` |
| 118 | `CredencialesDtos.CredencialCreada` | record | `web/dto/CredencialesDtos.java` | 32–37 | `ARCHIVOS/11` |
| 119 | `CredencialesDtos.CredencialResponse` | record | `web/dto/CredencialesDtos.java` | 39–41 | `ARCHIVOS/11` |
| 120 | `FuentesDtos` | class | `web/dto/FuentesDtos.java` | 12–68 | `ARCHIVOS/11` |
| 121 | `FuentesDtos.CrearFuenteRequest` | record | `web/dto/FuentesDtos.java` | 17–26 | `ARCHIVOS/11` |
| 122 | `FuentesDtos.ActualizarFuenteRequest` | record | `web/dto/FuentesDtos.java` | 29–36 | `ARCHIVOS/11` |
| 123 | `FuentesDtos.FuenteResponse` | record | `web/dto/FuentesDtos.java` | 39–42 | `ARCHIVOS/11` |
| 124 | `FuentesDtos.SondeoResponse` | record | `web/dto/FuentesDtos.java` | 45–47 | `ARCHIVOS/11` |
| 125 | `FuentesDtos.CredencialSalienteRequest` | record | `web/dto/FuentesDtos.java` | 50–56 | `ARCHIVOS/11` |
| 126 | `FuentesDtos.ReautenticacionRequest` | record | `web/dto/FuentesDtos.java` | 58–63 | `ARCHIVOS/11` |
| 127 | `FuentesDtos.CapacidadesResponse` | record | `web/dto/FuentesDtos.java` | 66–67 | `ARCHIVOS/11` |
| 128 | `IngestaDtos` | class | `web/dto/IngestaDtos.java` | 15–36 | `ARCHIVOS/11` |
| 129 | `IngestaDtos.EventoEntrada` | record | `web/dto/IngestaDtos.java` | 22–24 | `ARCHIVOS/11` |
| 130 | `IngestaDtos.LoteRequest` | record | `web/dto/IngestaDtos.java` | 26–27 | `ARCHIVOS/11` |
| 131 | `IngestaDtos.ResultadoEvento` | record | `web/dto/IngestaDtos.java` | 30–31 | `ARCHIVOS/11` |
| 132 | `IngestaDtos.IngestaResponse` | record | `web/dto/IngestaDtos.java` | 33–35 | `ARCHIVOS/11` |
| 133 | `OrdenesCorreoDtos` | class | `web/dto/OrdenesCorreoDtos.java` | 15–73 | `ARCHIVOS/11` |
| 134 | `OrdenesCorreoDtos.MotivoOrdenRequest` | record | `web/dto/OrdenesCorreoDtos.java` | 20–21 | `ARCHIVOS/11` |
| 135 | `OrdenesCorreoDtos.ReconciliarRequest` | record | `web/dto/OrdenesCorreoDtos.java` | 24–26 | `ARCHIVOS/11` |
| 136 | `OrdenesCorreoDtos.DecisionRequest` | record | `web/dto/OrdenesCorreoDtos.java` | 28–29 | `ARCHIVOS/11` |
| 137 | `OrdenesCorreoDtos.OrdenResponse` | record | `web/dto/OrdenesCorreoDtos.java` | 41–44 | `ARCHIVOS/11` |
| 138 | `OrdenesCorreoDtos.RetenidoResponse` | record | `web/dto/OrdenesCorreoDtos.java` | 48–51 | `ARCHIVOS/11` |
| 139 | `OrdenesCorreoDtos.PoliticaLiberacionResponse` | record | `web/dto/OrdenesCorreoDtos.java` | 54–55 | `ARCHIVOS/11` |
| 140 | `OrdenesCorreoDtos.PoliticaLiberacionRequest` | record | `web/dto/OrdenesCorreoDtos.java` | 58–60 | `ARCHIVOS/11` |
| 141 | `OrdenesCorreoDtos.OrdenGateway` | record | `web/dto/OrdenesCorreoDtos.java` | 63–64 | `ARCHIVOS/11` |
| 142 | `OrdenesCorreoDtos.PendientesOrdenes` | record | `web/dto/OrdenesCorreoDtos.java` | 66–67 | `ARCHIVOS/11` |
| 143 | `OrdenesCorreoDtos.ResultadoOrdenRequest` | record | `web/dto/OrdenesCorreoDtos.java` | 70–72 | `ARCHIVOS/11` |
| 144 | `PoliticasCorreoDtos` | class | `web/dto/PoliticasCorreoDtos.java` | 18–87 | `ARCHIVOS/11` |
| 145 | `PoliticasCorreoDtos.CrearPoliticaRequest` | record | `web/dto/PoliticasCorreoDtos.java` | 23–25 | `ARCHIVOS/11` |
| 146 | `PoliticasCorreoDtos.ActualizarPoliticaRequest` | record | `web/dto/PoliticasCorreoDtos.java` | 28–30 | `ARCHIVOS/11` |
| 147 | `PoliticasCorreoDtos.PoliticaResponse` | record | `web/dto/PoliticasCorreoDtos.java` | 36–39 | `ARCHIVOS/11` |
| 148 | `PoliticasCorreoDtos.MensajeEjemplo` | record | `web/dto/PoliticasCorreoDtos.java` | 44–48 | `ARCHIVOS/11` |
| 149 | `PoliticasCorreoDtos.CandidataSimulacion` | record | `web/dto/PoliticasCorreoDtos.java` | 51–52 | `ARCHIVOS/11` |
| 150 | `PoliticasCorreoDtos.SimularRequest` | record | `web/dto/PoliticasCorreoDtos.java` | 54–55 | `ARCHIVOS/11` |
| 151 | `PoliticasCorreoDtos.ReglaCoincidente` | record | `web/dto/PoliticasCorreoDtos.java` | 57–58 | `ARCHIVOS/11` |
| 152 | `PoliticasCorreoDtos.ConflictoPolitica` | record | `web/dto/PoliticasCorreoDtos.java` | 60–61 | `ARCHIVOS/11` |
| 153 | `PoliticasCorreoDtos.SimulacionResponse` | record | `web/dto/PoliticasCorreoDtos.java` | 67–69 | `ARCHIVOS/11` |
| 154 | `PoliticasCorreoDtos.DespliegueResponse` | record | `web/dto/PoliticasCorreoDtos.java` | 71–73 | `ARCHIVOS/11` |
| 155 | `PoliticasCorreoDtos.DespliegueGateway` | record | `web/dto/PoliticasCorreoDtos.java` | 76–77 | `ARCHIVOS/11` |
| 156 | `PoliticasCorreoDtos.PendientesGateway` | record | `web/dto/PoliticasCorreoDtos.java` | 79–80 | `ARCHIVOS/11` |
| 157 | `PoliticasCorreoDtos.ResultadoGatewayRequest` | record | `web/dto/PoliticasCorreoDtos.java` | 83–86 | `ARCHIVOS/11` |

Todos con el estado EXPLICADO_COMPLETO.

## 3. Métodos y constructores (462)


### `config/ColectorSecurityConfig.java` (6)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 1 | 51 | CONSTRUCTOR | `ColectorAuthentication(ContextoColector principal)` | `ColectorSecurityConfig.ColectorAuthentication` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §1` |
| 2 | 58 | METODO | `getCredentials()` | `ColectorSecurityConfig.ColectorAuthentication` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §1` |
| 3 | 63 | METODO | `getPrincipal()` | `ColectorSecurityConfig.ColectorAuthentication` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §1` |
| 4 | 70 | METODO | `cadenaColector(HttpSecurity http, AutenticadorColector autenticador)` | `ColectorSecurityConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §1` |
| 5 | 91 | CONSTRUCTOR | `ColectorFilter(AutenticadorColector autenticador)` | `ColectorSecurityConfig.ColectorFilter` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §1` |
| 6 | 96 | METODO | `doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)` | `ColectorSecurityConfig.ColectorFilter` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §1` |

### `config/WazuhPullConfig.java` (7)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 7 | 44 | METODO | `destinoSaliente(List<Integer> puertos, List<String> confiables)` | `WazuhPullConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §2` |
| 8 | 55 | METODO | `asignacionesWazuh(String config)` | `WazuhPullConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §2` |
| 9 | 60 | METODO | `vinculacionWazuh(FuenteRepositorio fuentes, AsignacionesWazuh asignaciones)` | `WazuhPullConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §2` |
| 10 | 66 | METODO | `cifradoCredenciales(String clave, String archivo, String anteriores)` | `WazuhPullConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §2` |
| 11 | 75 | METODO | `credencialSalienteService(CredencialSalienteRepositorio repo, FuenteRepositorio fuentes, CifradoCredenciales cifrado, AuditoriaService auditoria, PoliticaAutenticacionService politicas)` | `WazuhPullConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §2` |
| 12 | 81 | METODO | `wazuhPullService(boolean habilitado, String almacen, String claveAlmacen, FuenteRepositorio fuentes, IngestaRepositorio repo, IngestaService ingesta, AgenteRepositorio agentes, AuditoriaService auditoria, DestinoSaliente destinos, VinculacionWazuh vinculacion, CredencialSalienteService credenciales)` | `WazuhPullConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §2` |
| 13 | 91 | METODO | `fabricaTls(String almacen, String clave)` | `WazuhPullConfig` | EXPLICADO_COMPLETO | `ARCHIVOS/01 §2` |

### `repositorio/CorreoRepositorio.java` (4)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 14 | 17 | CONSTRUCTOR | `CorreoRepositorio(JdbcTemplate jdbc)` | `CorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §2` |
| 15 | 21 | METODO | `insertarExtension(UUID org, UUID senalId, UUID fuenteId, String queueId, String sesionId, String messageId, String remitente, String destinatario, String asunto, String spf, String dkim, String dmarc, BigDecimal puntuacion, String simbolosJson, String accionRspamd, String accionSmtp, Integer codigo, String estadoRelay, String motivo, String referenciaLog, Instant procesadaAt)` | `CorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §2` |
| 16 | 37 | METODO | `accionesFiltrado(UUID org, String fuenteClave, String prefijoIdentidad, Instant entrega)` | `CorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §2` |
| 17 | 50 | METODO | `insertarAdjunto(UUID org, UUID senalId, String nombreOriginal, String mime, Long tamano, String sha256, String nombreNormalizado)` | `CorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §2` |

### `repositorio/CredencialFuenteRepositorio.java` (13)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 18 | 40 | METODO | `instante(OffsetDateTime t)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 19 | 46 | CONSTRUCTOR | `CredencialFuenteRepositorio(JdbcTemplate jdbc)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 20 | 50 | METODO | `insertar(UUID org, UUID fuenteId, String identificadorPublico, String secretoHash, UUID creadaPor, Instant expiraAt)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 21 | 54 | METODO | `insertar(UUID org, UUID fuenteId, String identificadorPublico, String secretoHash, UUID creadaPor, Instant expiraAt, String ambito)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 22 | 63 | METODO | `contarVigentes(UUID org, UUID fuenteId, String ambito)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 23 | 70 | METODO | `listar(UUID org, UUID fuenteId)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 24 | 75 | METODO | `bloquear(UUID org, UUID fuenteId, UUID id)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 25 | 80 | METODO | `contarVigentes(UUID org, UUID fuenteId)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 26 | 87 | METODO | `revocar(UUID org, UUID id, UUID usuario)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 27 | 93 | METODO | `acotarExpiracion(UUID org, UUID id, Instant expiraAt)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 28 | 104 | METODO | `buscarVigente(String identificadorPublico)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 29 | 117 | METODO | `organizacionYId(String identificadorPublico)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |
| 30 | 123 | METODO | `marcarUso(UUID id)` | `CredencialFuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §4` |

### `repositorio/CredencialSalienteRepositorio.java` (14)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 31 | 26 | METODO | `toString()` | `CredencialSalienteRepositorio.Activa` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 32 | 35 | METODO | `toString()` | `CredencialSalienteRepositorio.PorRecifrar` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 33 | 42 | CONSTRUCTOR | `CredencialSalienteRepositorio(JdbcTemplate jdbc)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 34 | 46 | METODO | `disponible()` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 35 | 50 | METODO | `i(OffsetDateTime t)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 36 | 54 | METODO | `listar(UUID org, UUID fuenteId)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 37 | 62 | METODO | `activa(UUID org, UUID fuenteId, String proposito)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 38 | 70 | METODO | `existe(UUID org, UUID fuenteId, String proposito)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 39 | 76 | METODO | `insertar(UUID org, UUID fuenteId, String proposito, String usuario, byte[] cifrado, String version, UUID creadaPor)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 40 | 84 | METODO | `revocarActiva(UUID org, UUID fuenteId, String proposito, UUID usuario)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 41 | 91 | METODO | `revocarTodas(UUID org, UUID fuenteId, UUID usuario)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 42 | 98 | METODO | `marcarUso(UUID id)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 43 | 102 | METODO | `porRecifrar(String versionActual, int limite)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |
| 44 | 111 | METODO | `recifrar(UUID id, byte[] cifrado, String version)` | `CredencialSalienteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §4` |

### `repositorio/FuenteRepositorio.java` (16)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 45 | 37 | CONSTRUCTOR | `FuenteRepositorio(JdbcTemplate jdbc)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 46 | 41 | METODO | `listar(UUID org, String tipo, Boolean activa)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 47 | 53 | METODO | `ultimoSondeo(UUID org, UUID fuenteId)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 48 | 70 | METODO | `wazuhProgramables()` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 49 | 92 | METODO | `porId(UUID org, UUID id)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 50 | 97 | METODO | `bloquear(UUID org, UUID id)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 51 | 103 | METODO | `compartir(UUID org, UUID id)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 52 | 109 | METODO | `insertar(UUID org, String tipo, String clave, String nombre, String modo, String endpoint, String cfgJson, String referenciaSecreto, Integer intervalo)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 53 | 118 | METODO | `actualizar(UUID org, UUID id, String nombre, String modo, String endpoint, String cfgJson, String referenciaSecreto, Integer intervalo)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 54 | 135 | METODO | `dedicadasVerificadas(int limite)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 55 | 151 | METODO | `bloquearGlobal(UUID id)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 56 | 157 | METODO | `organizacionesConfirmadas(String instancia, String clusterUuid)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 57 | 166 | METODO | `fijarConfiguracion(UUID org, UUID id, String cfgJson)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 58 | 172 | METODO | `bloquearInstancia(String instancia)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 59 | 180 | METODO | `organizacionesVerificadas(String instancia, String clusterUuid)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |
| 60 | 189 | METODO | `fijarActiva(UUID org, UUID id, boolean activa)` | `FuenteRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §3` |

### `repositorio/IngestaRepositorio.java` (11)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 61 | 19 | CONSTRUCTOR | `IngestaRepositorio(JdbcTemplate jdbc)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 62 | 27 | METODO | `iniciar(UUID org, UUID fuenteId, String idempotenciaClave)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 63 | 36 | METODO | `porIdempotencia(UUID org, UUID fuenteId, String idempotenciaClave)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 64 | 44 | METODO | `finalizar(UUID org, UUID ejecucionId, String estado, int recibidos, int registrados, int duplicados, int fallidos)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 65 | 55 | METODO | `actividad(UUID org, UUID fuenteId, Instant desde)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 66 | 67 | METODO | `ultimoCursor(UUID org, UUID fuenteId)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 67 | 74 | METODO | `fijarCursor(UUID org, UUID ejecucionId, String inicio, String fin)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 68 | 79 | METODO | `insertarWazuh(UUID org, UUID senalId, UUID fuenteId, String alertaId, String reglaId, Integer nivel, String agenteId, String agenteNombre, String eventoWindows, String canalWindows, String amenaza, String ipOrigen, String documentoId, String detalleJson)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 69 | 93 | METODO | `identificadoresEnVentana(UUID org, String fuenteTipo, String fuenteClave, Instant desde, Instant hasta, int max)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 70 | 103 | METODO | `hashExistente(UUID org, String fuenteTipo, String fuenteClave, String identificador)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |
| 71 | 111 | METODO | `insertarSiNueva(UUID org, String fuenteTipo, String fuenteClave, String identificador, String titulo, String descripcion, Instant fechaEvento, Integer severidad, String hashOrigen, String payloadJson)` | `IngestaRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §2` |

### `repositorio/OrdenCorreoRepositorio.java` (24)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 72 | 50 | CONSTRUCTOR | `OrdenCorreoRepositorio(JdbcTemplate jdbc)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 73 | 54 | METODO | `t(java.sql.ResultSet rs, String c)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 74 | 60 | METODO | `mensaje(UUID org, UUID senalId)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 75 | 70 | METODO | `existeMensaje(UUID org, UUID senalId)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 76 | 78 | METODO | `entregado(UUID org, UUID fuenteId, String cola, String destinatario, Instant desde)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 77 | 90 | METODO | `entregaDespues(UUID org, UUID fuenteId, String cola, String destinatario, Instant desde)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 78 | 100 | METODO | `liberacionEjecutada(UUID org, UUID senalId)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 79 | 106 | METODO | `insertar(UUID org, UUID fuenteId, UUID senalId, String tipo, String cola, String destinatario, String estado, String motivo, UUID usuario)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 80 | 114 | METODO | `insertarDirecta(UUID org, UUID fuenteId, UUID senalId, String cola, String destinatario, String motivo, UUID usuario)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 81 | 123 | METODO | `politica(UUID org)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 82 | 129 | METODO | `fijarPolitica(UUID org, String modo, java.math.BigDecimal max, UUID usuario)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 83 | 142 | METODO | `puntuacion(UUID org, UUID senalId)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 84 | 156 | METODO | `bloquear(UUID org, UUID id)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 85 | 160 | METODO | `deFuente(UUID org, UUID fuenteId, UUID id)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 86 | 165 | METODO | `decidir(UUID org, UUID id, String estado, UUID usuario, String motivo)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 87 | 177 | METODO | `tomar(UUID org, UUID fuenteId, UUID credencial)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 88 | 190 | METODO | `finalizar(UUID org, UUID id, String estado, String codigo)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 89 | 206 | METODO | `expirar(UUID org, UUID fuenteId, UUID senalId, int horas, int minutosAprobada)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 90 | 224 | METODO | `atascadasSinAlerta(int minutos)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 91 | 235 | METODO | `reconciliar(UUID org, UUID id, String estado)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 92 | 241 | METODO | `cancelar(UUID org, UUID id)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 93 | 246 | METODO | `deSenal(UUID org, UUID senalId)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 94 | 250 | METODO | `listar(UUID org, String estado, int limite)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |
| 95 | 256 | METODO | `retenidos(UUID org, boolean contenido, int limite)` | `OrdenCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §1` |

### `repositorio/PoliticaCorreoRepositorio.java` (15)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 96 | 57 | CONSTRUCTOR | `PoliticaCorreoRepositorio(JdbcTemplate jdbc)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 97 | 61 | METODO | `instante(java.sql.ResultSet rs, String col)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 98 | 66 | METODO | `listar(UUID org, UUID fuenteId)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 99 | 71 | METODO | `porId(UUID org, UUID fuenteId, UUID id)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 100 | 77 | METODO | `bloquear(UUID org, UUID id)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 101 | 81 | METODO | `insertar(UUID org, UUID fuenteId, String codigo, String nombre, String descripcion, int prioridad, String condiciones, String accion, UUID creadaPor)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 102 | 90 | METODO | `actualizar(UUID org, UUID id, String nombre, String descripcion, int prioridad, String condiciones, String accion)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 103 | 98 | METODO | `fijarEstado(UUID org, UUID id, String estado, boolean activaDeseada, String hash, boolean confirmada)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 104 | 106 | METODO | `contarActivas(UUID org, UUID fuenteId)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 105 | 111 | METODO | `hayEnCurso(UUID org, UUID politicaId)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 106 | 117 | METODO | `solicitar(UUID org, UUID politicaId, UUID usuario, String tipo, String config, String hashAnterior, String hashNueva)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 107 | 124 | METODO | `despliegues(UUID org, UUID politicaId)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 108 | 129 | METODO | `pendientesDeFuente(UUID org, UUID fuenteId)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 109 | 141 | METODO | `despliegueDeFuente(UUID org, UUID fuenteId, UUID id)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |
| 110 | 147 | METODO | `finalizar(UUID org, UUID id, String estado, String respuestaJson, String referencia, String error)` | `PoliticaCorreoRepositorio` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §3` |

### `servicio/AsignacionesWazuh.java` (7)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 111 | 31 | CONSTRUCTOR | `AsignacionesWazuh(String config)` | `AsignacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §1` |
| 112 | 70 | METODO | `dedicada(UUID org, String instancia)` | `AsignacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §1` |
| 113 | 74 | METODO | `invalida(String e)` | `AsignacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §1` |
| 114 | 79 | METODO | `instancia(String url)` | `AsignacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §1` |
| 115 | 93 | METODO | `asignado(UUID org, String instancia, String agenteId)` | `AsignacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §1` |
| 116 | 98 | METODO | `asignadaAOtra(UUID org, String instancia)` | `AsignacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §1` |
| 117 | 106 | METODO | `asignados(UUID org, String instancia, Set<String> ids)` | `AsignacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §1` |

### `servicio/AutenticadorColector.java` (5)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 118 | 42 | CONSTRUCTOR | `AutenticadorColector(CredencialFuenteRepositorio credenciales, LimitadorColector limitador, AuditoriaService auditoria)` | `AutenticadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §3` |
| 119 | 49 | METODO | `autenticar(String cabecera, String ip)` | `AutenticadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §3` |
| 120 | 73 | METODO | `fallo(String ip)` | `AutenticadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §3` |
| 121 | 78 | METODO | `excesoDeFallos(long espera)` | `AutenticadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §3` |
| 122 | 83 | METODO | `auditarFallo(String identificadorPublico)` | `AutenticadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §3` |

### `servicio/CifradoCredenciales.java` (10)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 123 | 35 | METODO | `toString()` | `CifradoCredenciales.Cifrado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 124 | 42 | CONSTRUCTOR | `Ilegible()` | `CifradoCredenciales.Ilegible` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 125 | 55 | CONSTRUCTOR | `CifradoCredenciales(String actual, String anteriores)` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 126 | 72 | METODO | `clave(String base64)` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 127 | 83 | METODO | `version(SecretKey k)` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 128 | 92 | METODO | `disponible()` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 129 | 96 | METODO | `versionActual()` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 130 | 100 | METODO | `aad(UUID org, UUID fuente, String proposito, String instancia, String version)` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 131 | 104 | METODO | `cifrar(UUID org, UUID fuente, String proposito, String instancia, byte[] secreto)` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |
| 132 | 119 | METODO | `descifrar(UUID org, UUID fuente, String proposito, String instancia, byte[] datos, String version)` | `CifradoCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §3` |

### `servicio/ClaveApi.java` (8)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 133 | 32 | METODO | `toString()` | `ClaveApi.Generada` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |
| 134 | 36 | METODO | `completa()` | `ClaveApi.Generada` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |
| 135 | 44 | METODO | `toString()` | `ClaveApi.Presentada` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |
| 136 | 50 | CONSTRUCTOR | `ClaveApi()` | `ClaveApi` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |
| 137 | 53 | METODO | `generar()` | `ClaveApi` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |
| 138 | 63 | METODO | `analizar(String cabecera)` | `ClaveApi` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |
| 139 | 69 | METODO | `huella(String secreto)` | `ClaveApi` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |
| 140 | 78 | METODO | `coincide(String huellaEsperada, String secretoPresentado)` | `ClaveApi` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §1` |

### `servicio/ClavesSecretas.java` (2)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 141 | 31 | CONSTRUCTOR | `ClavesSecretas()` | `ClavesSecretas` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §2` |
| 142 | 34 | METODO | `parece(String nombre)` | `ClavesSecretas` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §2` |

### `servicio/ClienteHttpsFijado.java` (14)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 143 | 33 | METODO | `texto()` | `ClienteHttpsFijado.Respuesta` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 144 | 41 | CONSTRUCTOR | `Fallo(String codigo)` | `ClienteHttpsFijado.Fallo` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 145 | 46 | METODO | `codigo()` | `ClienteHttpsFijado.Fallo` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 146 | 61 | CONSTRUCTOR | `ClienteHttpsFijado(SSLSocketFactory tls, int maxCuerpo, int msConexion, int msLectura, long msTotal)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 147 | 65 | CONSTRUCTOR | `ClienteHttpsFijado(SSLSocketFactory tls, int maxCuerpo, int msConexion, int msLectura, long msTotal, UnaryOperator<InetSocketAddress> direccionReal)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 148 | 74 | METODO | `enviar(Validado destino, String metodo, String ruta, Map<String, String> cabeceras, byte[] cuerpo)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 149 | 109 | METODO | `codigo(IOException e)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 150 | 137 | METODO | `cerrar(Socket s)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 151 | 145 | METODO | `prohibido(String v)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 152 | 149 | METODO | `escribir(OutputStream o, String metodo, String ruta, String host, int puerto, Map<String, String> cabeceras, byte[] cuerpo)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 153 | 165 | METODO | `leer(InputStream in, long limite)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 154 | 205 | METODO | `trozo(String l)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 155 | 216 | METODO | `copiar(InputStream in, ByteArrayOutputStream out, long n, long limite)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |
| 156 | 231 | METODO | `linea(InputStream in, long limite)` | `ClienteHttpsFijado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §2` |

### `servicio/ContenidoCorreoService.java` (10)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 157 | 71 | CONSTRUCTOR | `ContenidoCorreoService(OrdenCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 158 | 75 | CONSTRUCTOR | `ContenidoCorreoService(OrdenCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, Clock reloj)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 159 | 82 | METODO | `conflicto(String codigo, String mensaje)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 160 | 87 | METODO | `purgar()` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 161 | 95 | METODO | `solicitar(UsuarioAutenticado actor, UUID senalId)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 162 | 125 | METODO | `consultar(UsuarioAutenticado actor, UUID id)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 163 | 140 | METODO | `vista(Solicitud s)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 164 | 146 | METODO | `fuenteGateway(ContextoColector c)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 165 | 153 | METODO | `pendientes(ContextoColector c)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |
| 166 | 170 | METODO | `resultado(ContextoColector c, UUID id, ResultadoContenidoRequest req)` | `ContenidoCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §6` |

### `servicio/CorreoIngestaService.java` (4)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 167 | 32 | CONSTRUCTOR | `CorreoIngestaService(IngestaService ingesta, IngestaRepositorio senales, CorreoRepositorio correo)` | `CorreoIngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §3` |
| 168 | 36 | CONSTRUCTOR | `CorreoIngestaService(IngestaService ingesta, IngestaRepositorio senales, CorreoRepositorio correo, Clock reloj)` | `CorreoIngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §3` |
| 169 | 44 | METODO | `ingerir(ContextoFuente ctx, LoteCorreoRequest lote)` | `CorreoIngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §3` |
| 170 | 73 | METODO | `verificarCorrelacion(UUID org, String fuenteClave, CorreoNormalizador.Normalizado n)` | `CorreoIngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §3` |

### `servicio/CorreoNormalizador.java` (13)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 171 | 66 | CONSTRUCTOR | `CorreoNormalizador()` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 172 | 69 | METODO | `no(String codigo)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 173 | 73 | METODO | `normalizar(EventoCorreo e, Clock reloj)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 174 | 135 | METODO | `coherente(String accion, int codigo)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 175 | 144 | METODO | `limpio(String s)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 176 | 148 | METODO | `direccion(String s, String codigo)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 177 | 155 | METODO | `resultado(String s, String codigo)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 178 | 163 | METODO | `puntuacion(BigDecimal p, String codigo)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 179 | 169 | METODO | `simbolos(List<SimboloRspamd> lista)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 180 | 182 | METODO | `adjuntos(List<AdjuntoCorreo> lista)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 181 | 203 | METODO | `descripcion(String fase, String accion, Integer codigo, String accionRspamd, BigDecimal puntuacion, String spf, String dkim, String dmarc, String relay, String motivo)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 182 | 218 | METODO | `payload(String fase, String cola, String sesion, String accion, String accionRspamd, String relay, BigDecimal puntuacion, List<SimboloRspamd> simbolos, int adjuntos, Integer codigo, String spf, String dkim, String dmarc)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |
| 183 | 235 | METODO | `sha256(String s)` | `CorreoNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §1` |

### `servicio/CredencialFuenteService.java` (14)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 184 | 46 | CONSTRUCTOR | `CredencialFuenteService(CredencialFuenteRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, PoliticaAutenticacionService politicas)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 185 | 51 | CONSTRUCTOR | `CredencialFuenteService(CredencialFuenteRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, PoliticaAutenticacionService politicas, Clock reloj)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 186 | 61 | METODO | `listar(UsuarioAutenticado actor, UUID fuenteId)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 187 | 70 | METODO | `crear(UsuarioAutenticado actor, UUID fuenteId, String passwordActual, Integer expiraEnDias)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 188 | 80 | METODO | `crear(UsuarioAutenticado actor, UUID fuenteId, String passwordActual, Integer expiraEnDias, String ambito, java.util.Set<String> autoridades)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 189 | 106 | METODO | `exigirPermisoDeAmbito(String ambito, java.util.Set<String> autoridades)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 190 | 115 | METODO | `rotar(UsuarioAutenticado actor, UUID fuenteId, UUID credencialId, String passwordActual, Integer solapamientoHoras, Integer expiraEnDias)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 191 | 122 | METODO | `rotar(UsuarioAutenticado actor, UUID fuenteId, UUID credencialId, String passwordActual, Integer solapamientoHoras, Integer expiraEnDias, java.util.Set<String> autoridades)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 192 | 144 | METODO | `revocar(UsuarioAutenticado actor, UUID fuenteId, UUID credencialId, String passwordActual)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 193 | 156 | METODO | `emitir(UUID org, UUID fuenteId, UUID usuario, Integer expiraEnDias, String ambito)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 194 | 163 | METODO | `exigirFuentePush(UUID org, UUID fuenteId)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 195 | 171 | METODO | `limite()` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 196 | 175 | METODO | `vigente(Fila f, Instant ahora)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |
| 197 | 179 | METODO | `aRespuesta(Fila f, Instant ahora)` | `CredencialFuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §5` |

### `servicio/CredencialSalienteService.java` (12)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 198 | 46 | CONSTRUCTOR | `CredencialSalienteService(CredencialSalienteRepositorio repo, FuenteRepositorio fuentes, CifradoCredenciales cifrado, AuditoriaService auditoria, PoliticaAutenticacionService politicas)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 199 | 56 | METODO | `disponible()` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 200 | 60 | METODO | `exigirDisponible()` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 201 | 68 | METODO | `instancia(Fila f, String proposito)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 202 | 73 | METODO | `fuenteWazuh(UUID org, UUID fuenteId, boolean bloquear)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 203 | 80 | METODO | `listar(UsuarioAutenticado actor, UUID fuenteId)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 204 | 87 | METODO | `registrar(UsuarioAutenticado actor, UUID fuenteId, String proposito, String usuario, char[] secreto, String passwordActual)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 205 | 123 | METODO | `revocar(UsuarioAutenticado actor, UUID fuenteId, String proposito, String passwordActual)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 206 | 140 | METODO | `buscar(UUID org, Fila f, String proposito)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 207 | 160 | METODO | `gestiona(UUID org, Fila f, String proposito)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 208 | 169 | METODO | `recifrarPendientes()` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |
| 209 | 191 | METODO | `invalida(String m)` | `CredencialSalienteService` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §5` |

### `servicio/DestinoSaliente.java` (17)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 210 | 33 | CONSTRUCTOR_COMPACTO | `Confiable { … } (compacto)` | `DestinoSaliente.Confiable` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 211 | 38 | CONSTRUCTOR | `Confiable(String host, int puerto)` | `DestinoSaliente.Confiable` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 212 | 43 | METODO | `de(String texto)` | `DestinoSaliente.Confiable` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 213 | 54 | METODO | `clave()` | `DestinoSaliente.Confiable` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 214 | 60 | METODO | `literal(String s)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 215 | 78 | CONSTRUCTOR | `Rechazado(String codigo)` | `DestinoSaliente.Rechazado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 216 | 83 | METODO | `codigo()` | `DestinoSaliente.Rechazado` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 217 | 92 | CONSTRUCTOR | `DestinoSaliente(Set<Integer> puertosPermitidos, Set<Confiable> confiables, Function<String, List<InetAddress>> resolutor)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 218 | 103 | METODO | `resolutorSistema(String host)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 219 | 122 | METODO | `validar(String url)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 220 | 151 | METODO | `validarRedireccion(String ubicacion)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 221 | 159 | METODO | `admitidaParaConfiable(InetAddress a)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 222 | 174 | METODO | `cgnat(InetAddress a)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 223 | 180 | METODO | `numericoNoCanonico(String host)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 224 | 190 | METODO | `primeros12Ceros(byte[] b)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 225 | 195 | METODO | `publica(InetAddress a)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |
| 226 | 219 | METODO | `publicaIpv4(byte[] b)` | `DestinoSaliente` | EXPLICADO_COMPLETO | `ARCHIVOS/10 §1` |

### `servicio/FuenteService.java` (10)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 227 | 38 | CONSTRUCTOR | `FuenteService(FuenteRepositorio repo, AuditoriaService auditoria)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 228 | 43 | CONSTRUCTOR | `FuenteService(FuenteRepositorio repo, AuditoriaService auditoria, com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio credenciales)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 229 | 51 | METODO | `listar(UsuarioAutenticado actor, String tipo, Boolean activa)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 230 | 57 | METODO | `obtener(UsuarioAutenticado actor, UUID id)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 231 | 62 | METODO | `crear(UsuarioAutenticado actor, CrearFuenteRequest req)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 232 | 85 | METODO | `actualizar(UsuarioAutenticado actor, UUID id, ActualizarFuenteRequest req)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 233 | 100 | METODO | `activar(UsuarioAutenticado actor, UUID id)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 234 | 119 | METODO | `desactivar(UsuarioAutenticado actor, UUID id)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 235 | 132 | METODO | `configuracion(String tipo, JsonNode n)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |
| 236 | 144 | METODO | `aRespuesta(UUID org, Fila f)` | `FuenteService` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §4` |

### `servicio/FuenteValidador.java` (12)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 237 | 35 | CONSTRUCTOR | `FuenteValidador()` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 238 | 38 | METODO | `invalido(String mensaje)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 239 | 42 | METODO | `tipo(String v)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 240 | 48 | METODO | `clave(String v)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 241 | 54 | METODO | `nombre(String v)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 242 | 60 | METODO | `modo(String tipo, String v)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 243 | 66 | METODO | `intervalo(String modo, Integer v)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 244 | 76 | METODO | `endpoint(String v)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 245 | 93 | METODO | `referenciaSecreto(String v)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 246 | 122 | METODO | `configuracion(String tipo, JsonNode n, String serializado)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 247 | 152 | METODO | `valores(String tipo, JsonNode n)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |
| 248 | 166 | METODO | `faltantesParaActivar(String modo, String endpoint, String referenciaSecreto, Integer intervalo)` | `FuenteValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §1` |

### `servicio/IngestaService.java` (6)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 249 | 48 | ABSTRACTO | `procesar(T evento, Fila fuente)` | `IngestaService.Procesador` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §3` |
| 250 | 57 | CONSTRUCTOR | `IngestaService(FuenteRepositorio fuentes, IngestaRepositorio repo, AuditoriaService auditoria)` | `IngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §3` |
| 251 | 61 | CONSTRUCTOR | `IngestaService(FuenteRepositorio fuentes, IngestaRepositorio repo, AuditoriaService auditoria, Clock reloj)` | `IngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §3` |
| 252 | 70 | METODO | `ingerir(ContextoFuente ctx, LoteRequest lote)` | `IngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §3` |
| 253 | 79 | METODO | `loteInvalido()` | `IngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §3` |
| 254 | 85 | METODO | `procesarLote(ContextoFuente ctx, String tipoEsperado, String idempotenciaClave, List<T> eventos, Procesador<T> procesador)` | `IngestaService` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §3` |

### `servicio/LimitadorColector.java` (7)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 255 | 35 | CONSTRUCTOR | `LimitadorColector(int maxPorCredencial, int maxFallosPorIp)` | `LimitadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §2` |
| 256 | 40 | CONSTRUCTOR | `LimitadorColector(int maxPorCredencial, int maxFallosPorIp, Clock reloj)` | `LimitadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §2` |
| 257 | 47 | METODO | `reservarCredencial(String credencialId)` | `LimitadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §2` |
| 258 | 52 | METODO | `registrarFalloIp(String ip)` | `LimitadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §2` |
| 259 | 57 | METODO | `esperaPorIp(String ip)` | `LimitadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §2` |
| 260 | 65 | METODO | `permiteAuditarFallo(String credencialId)` | `LimitadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §2` |
| 261 | 69 | METODO | `reservar(String clave, int maximo, boolean cerrarSiLleno)` | `LimitadorColector` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §2` |

### `servicio/NormalizadorSenal.java` (6)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 262 | 48 | CONSTRUCTOR | `Rechazo(String codigo)` | `NormalizadorSenal.Rechazo` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §1` |
| 263 | 53 | METODO | `codigo()` | `NormalizadorSenal.Rechazo` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §1` |
| 264 | 58 | CONSTRUCTOR | `NormalizadorSenal()` | `NormalizadorSenal` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §1` |
| 265 | 61 | METODO | `normalizar(EventoEntrada e, Clock reloj)` | `NormalizadorSenal` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §1` |
| 266 | 86 | METODO | `redactar(JsonNode n, int nivel)` | `NormalizadorSenal` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §1` |
| 267 | 106 | METODO | `hash(String id, String titulo, Instant f, String payload)` | `NormalizadorSenal` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §1` |

### `servicio/OperacionesWazuh.java` (3)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 268 | 28 | CONSTRUCTOR | `OperacionesWazuh()` | `OperacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §1` |
| 269 | 31 | METODO | `permitida(String metodo, String ruta)` | `OperacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §1` |
| 270 | 37 | METODO | `exigir(String metodo, String ruta)` | `OperacionesWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §1` |

### `servicio/OrdenCorreoService.java` (23)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 271 | 54 | CONSTRUCTOR | `OrdenCorreoService(OrdenCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, int horasSolicitada, int minutosAprobada, int minutosAtascada)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 272 | 67 | METODO | `conflicto(String codigo, String mensaje)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 273 | 71 | METODO | `mensaje(UUID org, UUID senalId)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 274 | 80 | METODO | `expirar(UUID org, UUID fuenteId, UUID senalId, UUID actorId)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 275 | 93 | METODO | `barrer()` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 276 | 108 | METODO | `reconciliar(UsuarioAutenticado actor, UUID ordenId, String resultado, String motivo)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 277 | 118 | METODO | `atascada(Orden o)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 278 | 124 | METODO | `cancelar(UsuarioAutenticado actor, Set<String> permisos, UUID ordenId, String motivo)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 279 | 141 | METODO | `solicitarLiberacion(UsuarioAutenticado actor, Set<String> permisos, UUID senalId, String motivo)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 280 | 162 | METODO | `directa(Politica p, Set<String> permisos, java.math.BigDecimal puntuacion)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 281 | 168 | METODO | `politicaLiberacion(UsuarioAutenticado actor)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 282 | 175 | METODO | `fijarPolitica(UsuarioAutenticado actor, String modo, java.math.BigDecimal max, boolean sinTope)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 283 | 190 | METODO | `retener(UsuarioAutenticado actor, UUID senalId, String motivo)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 284 | 201 | METODO | `crear(UsuarioAutenticado actor, Mensaje m, String tipo, String estado, String motivo, String accion, boolean directa, Map<String, String> extra)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 285 | 220 | METODO | `decidir(UsuarioAutenticado actor, UUID ordenId, boolean aprobar, String motivo)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 286 | 241 | METODO | `deSenal(UsuarioAutenticado actor, UUID senalId)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 287 | 248 | METODO | `listar(UsuarioAutenticado actor, String estado)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 288 | 257 | METODO | `retenidos(UsuarioAutenticado actor, Set<String> permisos)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 289 | 267 | METODO | `fuenteGateway(ContextoColector c)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 290 | 273 | METODO | `pendientes(ContextoColector c)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 291 | 282 | METODO | `resultado(ContextoColector c, UUID ordenId, ResultadoOrdenRequest req)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 292 | 300 | METODO | `gatewayRetrasado(Orden o)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |
| 293 | 305 | METODO | `respuesta(UUID org, Orden o)` | `OrdenCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §2` |

### `servicio/OrdenesCorreoProgramado.java` (2)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 294 | 24 | CONSTRUCTOR | `OrdenesCorreoProgramado(OrdenCorreoService ordenes, JdbcTemplate jdbc)` | `OrdenesCorreoProgramado` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §3` |
| 295 | 30 | METODO | `barrer()` | `OrdenesCorreoProgramado` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §3` |

### `servicio/PoliticaCorreoService.java` (21)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 296 | 58 | CONSTRUCTOR | `PoliticaCorreoService(PoliticaCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 297 | 65 | METODO | `fuenteCorreo(UUID org, UUID fuenteId)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 298 | 69 | METODO | `politica(UUID org, UUID fuenteId, UUID id)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 299 | 73 | METODO | `bloqueadaSinDespliegue(UUID org, UUID fuenteId, UUID id)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 300 | 84 | METODO | `listar(UsuarioAutenticado actor, UUID fuenteId)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 301 | 90 | METODO | `crear(UsuarioAutenticado actor, UUID fuenteId, CrearPoliticaRequest req)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 302 | 109 | METODO | `actualizar(UsuarioAutenticado actor, UUID fuenteId, UUID id, ActualizarPoliticaRequest req)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 303 | 122 | METODO | `publicar(UsuarioAutenticado actor, UUID fuenteId, UUID id)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 304 | 138 | METODO | `desactivar(UsuarioAutenticado actor, UUID fuenteId, UUID id)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 305 | 154 | METODO | `despliegues(UsuarioAutenticado actor, UUID fuenteId, UUID id)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 306 | 165 | METODO | `regla(Politica p)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 307 | 169 | METODO | `resultadoAuth(String v)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 308 | 181 | METODO | `simular(UsuarioAutenticado actor, UUID fuenteId, SimularRequest req)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 309 | 214 | METODO | `conflictos(UsuarioAutenticado actor, UUID fuenteId)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 310 | 224 | METODO | `sincronizacion(Politica p)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 311 | 232 | METODO | `fuenteGateway(ContextoFuente ctx)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 312 | 238 | METODO | `pendientes(ContextoFuente ctx)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 313 | 249 | METODO | `resultado(ContextoFuente ctx, UUID despliegueId, ResultadoGatewayRequest req)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 314 | 275 | METODO | `respuesta(Despliegue d)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 315 | 280 | METODO | `respuesta(Politica p)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |
| 316 | 285 | METODO | `sha256(String s)` | `PoliticaCorreoService` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §4` |

### `servicio/PoliticaCorreoSimulador.java` (11)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 317 | 21 | CONSTRUCTOR | `PoliticaCorreoSimulador()` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 318 | 36 | METODO | `lista(JsonNode c, String clave)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 319 | 42 | METODO | `igual(String resultado, List<String> permitidos)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 320 | 46 | METODO | `dominio(String direccion)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 321 | 52 | METODO | `cumple(JsonNode c, Mensaje m)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 322 | 81 | METODO | `ordenadas(List<Regla> reglas)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 323 | 86 | METODO | `coincidentes(List<Regla> reglas, Mensaje m)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 324 | 90 | METODO | `primera(List<Regla> reglas, Mensaje m)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 325 | 95 | METODO | `implica(JsonNode b, JsonNode a)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 326 | 113 | METODO | `puedenCoincidir(JsonNode a, JsonNode b)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |
| 327 | 125 | METODO | `conflictos(List<Regla> reglas)` | `PoliticaCorreoSimulador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §2` |

### `servicio/PoliticaCorreoValidador.java` (15)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 328 | 47 | CONSTRUCTOR | `PoliticaCorreoValidador()` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 329 | 50 | METODO | `invalida(String mensaje)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 330 | 54 | METODO | `valida(String v, Pattern p, int tope)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 331 | 59 | METODO | `resultado(String v)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 332 | 65 | METODO | `codigo(String v)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 333 | 71 | METODO | `nombre(String v)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 334 | 78 | METODO | `descripcion(String v)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 335 | 85 | METODO | `prioridad(Integer v)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 336 | 90 | METODO | `accion(String v)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 337 | 97 | METODO | `condiciones(JsonNode n)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 338 | 139 | METODO | `coherente(String accion, JsonNode condiciones)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 339 | 147 | METODO | `leer(String json)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 340 | 155 | METODO | `configuracion(java.util.UUID politicaId, String codigo, int version, int prioridad, String accion, boolean activa, JsonNode condiciones)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 341 | 168 | METODO | `canonica(String json)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |
| 342 | 174 | METODO | `ordenar(JsonNode n)` | `PoliticaCorreoValidador` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §1` |

### `servicio/SondeoWazuhProgramado.java` (2)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 343 | 19 | CONSTRUCTOR | `SondeoWazuhProgramado(WazuhPullService pull)` | `SondeoWazuhProgramado` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §4` |
| 344 | 25 | METODO | `revisar()` | `SondeoWazuhProgramado` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §4` |

### `servicio/VerificacionGatewayService.java` (6)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 345 | 61 | CONSTRUCTOR | `VerificacionGatewayService(FuenteRepositorio fuentes, CredencialFuenteRepositorio credenciales, IngestaRepositorio ingestas, AuditoriaService auditoria)` | `VerificacionGatewayService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §4` |
| 346 | 66 | CONSTRUCTOR | `VerificacionGatewayService(FuenteRepositorio fuentes, CredencialFuenteRepositorio credenciales, IngestaRepositorio ingestas, AuditoriaService auditoria, Function<String, List<String>> mx, Clock reloj)` | `VerificacionGatewayService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §4` |
| 347 | 76 | METODO | `verificar(UsuarioAutenticado actor, UUID fuenteId)` | `VerificacionGatewayService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §4` |
| 348 | 120 | METODO | `valido(String v)` | `VerificacionGatewayService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §4` |
| 349 | 125 | METODO | `mxSistema(String dominio)` | `VerificacionGatewayService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §4` |
| 350 | 153 | METODO | `destinoMx(String registro)` | `VerificacionGatewayService` | EXPLICADO_COMPLETO | `ARCHIVOS/05 §4` |

### `servicio/VerificacionWazuhService.java` (3)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 351 | 49 | CONSTRUCTOR | `VerificacionWazuhService(WazuhPullService wazuh, FuenteRepositorio fuentes, VinculacionWazuh vinculacion, AuditoriaService auditoria, PlatformTransactionManager tm)` | `VerificacionWazuhService` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §3` |
| 352 | 58 | METODO | `verificar(UsuarioAutenticado actor, UUID fuenteId)` | `VerificacionWazuhService` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §3` |
| 353 | 74 | METODO | `registrar(UsuarioAutenticado actor, UUID fuenteId, Inspeccion i)` | `VerificacionWazuhService` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §3` |

### `servicio/VinculacionWazuh.java` (7)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 354 | 38 | CONSTRUCTOR | `VinculacionWazuh(FuenteRepositorio fuentes, AsignacionesWazuh asignaciones)` | `VinculacionWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §2` |
| 355 | 43 | METODO | `modalidad(String configuracion)` | `VinculacionWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §2` |
| 356 | 48 | METODO | `estado(UUID org, Fila f)` | `VinculacionWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §2` |
| 357 | 64 | METODO | `confirmada(Fila f, String instancia, String cluster)` | `VinculacionWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §2` |
| 358 | 69 | METODO | `autorizado(UUID org, Fila f, String agenteId)` | `VinculacionWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §2` |
| 359 | 75 | METODO | `autorizados(UUID org, Fila f, Set<String> ids)` | `VinculacionWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §2` |
| 360 | 80 | METODO | `leer(String json)` | `VinculacionWazuh` | EXPLICADO_COMPLETO | `ARCHIVOS/09 §2` |

### `servicio/WazuhNormalizador.java` (8)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 361 | 44 | CONSTRUCTOR | `WazuhNormalizador()` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |
| 362 | 47 | METODO | `no(String codigo)` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |
| 363 | 52 | METODO | `normalizar(JsonNode a, String indexerDocumentoId, Clock reloj)` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |
| 364 | 102 | METODO | `detalle(JsonNode a, String severidadDefender)` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |
| 365 | 126 | METODO | `recortar(String s, int max)` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |
| 366 | 130 | METODO | `texto(JsonNode n, int max, String codigo)` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |
| 367 | 141 | METODO | `ip(JsonNode n)` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |
| 368 | 156 | METODO | `fecha(JsonNode n, Clock reloj)` | `WazuhNormalizador` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §2` |

### `servicio/WazuhPullService.java` (30)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 369 | 66 | ABSTRACTO | `buscar(UUID org, Fila f, String proposito)` | `WazuhPullService.AlmacenCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 370 | 69 | METODO | `gestiona(UUID org, Fila f, String proposito)` | `WazuhPullService.AlmacenCredenciales` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 371 | 76 | METODO | `toString()` | `WazuhPullService.Credencial` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 372 | 110 | CONSTRUCTOR | `WazuhPullService(boolean habilitado, FuenteRepositorio fuentes, IngestaRepositorio repo, IngestaService ingesta, AgenteRepositorio agentes, AuditoriaService auditoria, DestinoSaliente destinos, ClienteHttpsFijado http, UnaryOperator<String> entorno, Clock reloj, VinculacionWazuh vinculacion, AlmacenCredenciales almacen)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 373 | 127 | METODO | `sondear(UsuarioAutenticado actor, UUID fuenteId)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 374 | 132 | METODO | `sondear(UsuarioAutenticado actor, UUID fuenteId, Integer recuperarHoras)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 375 | 152 | METODO | `sondearProgramadas()` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 376 | 171 | METODO | `vencida(FuenteRepositorio.Programable p, Instant ahora)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 377 | 198 | METODO | `inspeccionar(UsuarioAutenticado actor, UUID fuenteId)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 378 | 278 | METODO | `paso(List<Paso> pasos, String nombre, java.util.function.Supplier<T> accion)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 379 | 291 | METODO | `omitir(List<Paso> pasos, String nombre)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 380 | 296 | METODO | `token(String v, String patron)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 381 | 301 | METODO | `texto(JsonNode n)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 382 | 307 | METODO | `habilitado()` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 383 | 317 | METODO | `sondearUnico(UsuarioAutenticado actor, UUID fuenteId, Integer recuperarHoras)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 384 | 396 | METODO | `barrer(UUID org, Fila f, Validado indexer, String indice, Credencial cred, List<String> agentesIds, List<String> excluir, Long gte, Long lte, String despues, int maxPaginas, boolean avanza, Conteo k)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 385 | 417 | METODO | `fallido(UUID org, UsuarioAutenticado actor, Fila f, String motivo)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 386 | 425 | METODO | `guardar(UUID org, Fila fuente, Hit h, List<String> aprobados)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 387 | 444 | METODO | `aprobados(UUID org, Fila f)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 388 | 458 | METODO | `buscar(Validado indexer, String indice, Credencial cred, List<String> agentesIds, List<String> excluir, Long gte, Long lte, String despues)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 389 | 505 | METODO | `sincronizarAgentes(Validado m, Credencial cred, UUID org, Map<String, UUID> aprobados)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 390 | 523 | METODO | `registrarEstados(UUID org, Map<String, UUID> aprobados, Respuesta r)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 391 | 541 | METODO | `fecha(String s)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 392 | 550 | METODO | `destino(UUID org, UsuarioAutenticado actor, Fila f, String url)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 393 | 564 | METODO | `credencial(UUID org, UsuarioAutenticado actor, Fila f, String proposito, String referencia, Validado destino)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 394 | 591 | METODO | `enviar(Validado d, String metodo, String ruta, Map<String, String> cabeceras, byte[] cuerpo)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 395 | 596 | METODO | `basic(Credencial c)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 396 | 600 | METODO | `base(Validado d)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 397 | 605 | METODO | `leer(String json)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |
| 398 | 615 | METODO | `leerRemoto(Respuesta r)` | `WazuhPullService` | EXPLICADO_COMPLETO | `ARCHIVOS/08 §3` |

### `web/ContenidoCorreoController.java` (5)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 399 | 34 | CONSTRUCTOR | `ContenidoCorreoController(ContenidoCorreoService servicio)` | `ContenidoCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §7` |
| 400 | 41 | METODO | `solicitar(UsuarioAutenticado actor, UUID senalId)` | `ContenidoCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §7` |
| 401 | 47 | METODO | `consultar(UsuarioAutenticado actor, UUID id)` | `ContenidoCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §7` |
| 402 | 52 | METODO | `pendientes(ContextoColector colector)` | `ContenidoCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §7` |
| 403 | 57 | METODO | `resultado(ContextoColector colector, UUID id, ResultadoContenidoRequest req)` | `ContenidoCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §7` |

### `web/CredencialFuenteController.java` (5)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 404 | 37 | CONSTRUCTOR | `CredencialFuenteController(CredencialFuenteService servicio)` | `CredencialFuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §6` |
| 405 | 43 | METODO | `listar(UsuarioAutenticado actor, UUID fuenteId)` | `CredencialFuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §6` |
| 406 | 50 | METODO | `crear(UsuarioAutenticado actor, UUID fuenteId, CrearCredencialRequest req, org.springframework.security.core.Authentication auth)` | `CredencialFuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §6` |
| 407 | 60 | METODO | `rotar(UsuarioAutenticado actor, UUID fuenteId, UUID id, RotarCredencialRequest req, org.springframework.security.core.Authentication auth)` | `CredencialFuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §6` |
| 408 | 69 | METODO | `revocar(UsuarioAutenticado actor, UUID fuenteId, UUID id, RevocarCredencialRequest req)` | `CredencialFuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/02 §6` |

### `web/FuenteController.java` (14)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 409 | 47 | CONSTRUCTOR | `FuenteController(FuenteService servicio, WazuhPullService wazuh, VerificacionWazuhService verificacionWazuh, VerificacionGatewayService verificacionGateway, CredencialSalienteService credenciales)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 410 | 58 | METODO | `listar(UsuarioAutenticado actor, String tipo, Boolean activa)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 411 | 66 | METODO | `capacidades()` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 412 | 72 | METODO | `obtener(UsuarioAutenticado actor, UUID id)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 413 | 79 | METODO | `crear(UsuarioAutenticado actor, CrearFuenteRequest req)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 414 | 85 | METODO | `actualizar(UsuarioAutenticado actor, UUID id, ActualizarFuenteRequest req)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 415 | 92 | METODO | `activar(UsuarioAutenticado actor, UUID id)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 416 | 98 | METODO | `desactivar(UsuarioAutenticado actor, UUID id)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 417 | 105 | METODO | `sondear(UsuarioAutenticado actor, UUID id, Integer recuperarHoras)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 418 | 118 | METODO | `verificarWazuh(UsuarioAutenticado actor, UUID id)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 419 | 125 | METODO | `credenciales(UsuarioAutenticado actor, UUID id)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 420 | 132 | METODO | `registrarCredencial(UsuarioAutenticado actor, UUID id, CredencialSalienteRequest req)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 421 | 139 | METODO | `revocarCredencial(UsuarioAutenticado actor, UUID id, String proposito, ReautenticacionRequest req)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |
| 422 | 147 | METODO | `verificarGateway(UsuarioAutenticado actor, UUID id)` | `FuenteController` | EXPLICADO_COMPLETO | `ARCHIVOS/03 §5` |

### `web/GatewayOrdenesController.java` (3; 6 desde F8, ver §4)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 423 | 35 | CONSTRUCTOR | `GatewayOrdenesController(OrdenCorreoService servicio, EvaluacionCorreoService evaluaciones)` (antes: un parámetro; el segundo llegó con F8) | `GatewayOrdenesController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §5` |
| 424 | 41 | METODO | `pendientes(ContextoColector colector)` | `GatewayOrdenesController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §5` |
| 425 | 46 | METODO | `resultado(ContextoColector colector, UUID id, ResultadoOrdenRequest req)` | `GatewayOrdenesController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §5` |
| F8-1 | 52 | METODO | `veredictos(ContextoColector colector)` (`GET /veredictos`, F8) | `GatewayOrdenesController` | INVENTARIADO | `MODULOS/18/22 §5.2` (contrato); sin A–J propia |
| F8-2 | 58 | METODO | `estados(ContextoColector colector, List<String> colas)` (`GET /evaluaciones/estado?cola=`, **nuevo, sin confirmar, D-IA-ARQ-01**) | `GatewayOrdenesController` | INVENTARIADO | `MODULOS/18/22 §5.6`; sin A–J propia |
| F8-3 | 64 | METODO | `resultadoVeredicto(ContextoColector colector, UUID id, ResultadoVeredictoRequest req)` (`POST /veredictos/{id}/resultado`, F8) | `GatewayOrdenesController` | INVENTARIADO | `MODULOS/18/22 §5.3`; sin A–J propia |

### `web/GatewayPoliticasController.java` (3)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 426 | 33 | CONSTRUCTOR | `GatewayPoliticasController(PoliticaCorreoService servicio)` | `GatewayPoliticasController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §6` |
| 427 | 38 | METODO | `pendientes(ContextoColector colector)` | `GatewayPoliticasController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §6` |
| 428 | 43 | METODO | `resultado(ContextoColector colector, UUID id, ResultadoGatewayRequest req)` | `GatewayPoliticasController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §6` |

### `web/IngestaController.java` (3)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 429 | 31 | CONSTRUCTOR | `IngestaController(IngestaService ingesta, CorreoIngestaService correo)` | `IngestaController` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §4` |
| 430 | 38 | METODO | `eventos(ContextoColector colector, LoteRequest lote)` | `IngestaController` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §4` |
| 431 | 44 | METODO | `correo(ContextoColector colector, LoteCorreoRequest lote)` | `IngestaController` | EXPLICADO_COMPLETO | `ARCHIVOS/04 §4` |

### `web/OrdenCorreoController.java` (12)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 432 | 43 | CONSTRUCTOR | `OrdenCorreoController(OrdenCorreoService servicio)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 433 | 49 | METODO | `retenidos(UsuarioAutenticado actor, Authentication auth)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 434 | 55 | METODO | `ordenes(UsuarioAutenticado actor, UUID senalId, String estado)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 435 | 63 | METODO | `liberar(UsuarioAutenticado actor, Authentication auth, UUID senalId, MotivoOrdenRequest req)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 436 | 70 | METODO | `politica(UsuarioAutenticado actor)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 437 | 77 | METODO | `fijarPolitica(UsuarioAutenticado actor, PoliticaLiberacionRequest req)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 438 | 81 | METODO | `permisos(Authentication auth)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 439 | 88 | METODO | `retener(UsuarioAutenticado actor, UUID senalId, MotivoOrdenRequest req)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 440 | 94 | METODO | `aprobar(UsuarioAutenticado actor, UUID id, DecisionRequest req)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 441 | 100 | METODO | `cancelar(UsuarioAutenticado actor, Authentication auth, UUID id, MotivoOrdenRequest req)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 442 | 107 | METODO | `reconciliar(UsuarioAutenticado actor, UUID id, ReconciliarRequest req)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |
| 443 | 113 | METODO | `rechazar(UsuarioAutenticado actor, UUID id, DecisionRequest req)` | `OrdenCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/06 §4` |

### `web/PoliticaCorreoController.java` (9)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 444 | 37 | CONSTRUCTOR | `PoliticaCorreoController(PoliticaCorreoService servicio)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 445 | 43 | METODO | `listar(UsuarioAutenticado actor, UUID fuenteId)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 446 | 50 | METODO | `crear(UsuarioAutenticado actor, UUID fuenteId, CrearPoliticaRequest req)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 447 | 56 | METODO | `actualizar(UsuarioAutenticado actor, UUID fuenteId, UUID id, ActualizarPoliticaRequest req)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 448 | 63 | METODO | `publicar(UsuarioAutenticado actor, UUID fuenteId, UUID id)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 449 | 69 | METODO | `desactivar(UsuarioAutenticado actor, UUID fuenteId, UUID id)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 450 | 76 | METODO | `simular(UsuarioAutenticado actor, UUID fuenteId, SimularRequest req)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 451 | 82 | METODO | `conflictos(UsuarioAutenticado actor, UUID fuenteId)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |
| 452 | 88 | METODO | `despliegues(UsuarioAutenticado actor, UUID fuenteId, UUID id)` | `PoliticaCorreoController` | EXPLICADO_COMPLETO | `ARCHIVOS/07 §5` |

### `web/dto/ContenidoCorreoDtos.java` (1)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 453 | 23 | CONSTRUCTOR | `ContenidoCorreoDtos()` | `ContenidoCorreoDtos` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |

### `web/dto/CorreoDtos.java` (1)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 454 | 19 | CONSTRUCTOR | `CorreoDtos()` | `CorreoDtos` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |

### `web/dto/CredencialesDtos.java` (2)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 455 | 14 | CONSTRUCTOR | `CredencialesDtos()` | `CredencialesDtos` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |
| 456 | 34 | METODO | `toString()` | `CredencialesDtos.CredencialCreada` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |

### `web/dto/FuentesDtos.java` (3)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 457 | 14 | CONSTRUCTOR | `FuentesDtos()` | `FuentesDtos` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |
| 458 | 53 | METODO | `toString()` | `FuentesDtos.CredencialSalienteRequest` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |
| 459 | 60 | METODO | `toString()` | `FuentesDtos.ReautenticacionRequest` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |

### `web/dto/IngestaDtos.java` (1)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 460 | 19 | CONSTRUCTOR | `IngestaDtos()` | `IngestaDtos` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |

### `web/dto/OrdenesCorreoDtos.java` (1)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 461 | 17 | CONSTRUCTOR | `OrdenesCorreoDtos()` | `OrdenesCorreoDtos` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |

### `web/dto/PoliticasCorreoDtos.java` (1)

| # | Línea | Tipo | Elemento | Contenedor | Estado | Documento |
|---:|---:|---|---|---|---|---|
| 462 | 20 | CONSTRUCTOR | `PoliticasCorreoDtos()` | `PoliticasCorreoDtos` | EXPLICADO_COMPLETO | `ARCHIVOS/11` |

## 4. Cobertura pendiente: evaluación de correo F8 y `motor-correo-v2` (registrada el 2026-11-28, D-IA-ARQ-01)

Los totales de §1 a §3 son los de `198693f` (2026-11-24) y **no incluyen** las clases del backend de la evaluación previa a la entrega (F8, V10) que llegaron después. Estado: **INVENTARIADO** (nombre y responsabilidad); **sin sección A–J por método**. La referencia vigente del contrato, del motor y de la explicación asíncrona es `MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md` (§5.6 y §11). Elementos, verificados contra el código del 2026-11-28 (`ab8864b` más el árbol sin confirmar):

| Archivo (`backend/src/main/java/com/incidesec/backend/`) | Elementos pendientes de A–J | Estado | Documento |
|---|---|---|---|
| `integraciones/servicio/MotorCorreo.java` | `MotorCorreo` (v1, consenso de dos IA; intacto), `Resultado`, `Tipo`, `Clasificador` y las constantes `ADJUNTO_PELIGROSO` y `ANALISIS_INCOMPLETO` que reutiliza v2 | INVENTARIADO | doc 22 §6 |
| `integraciones/servicio/MotorCorreoV2.java` (**nuevo, `ab8864b`**) | `VERSION = "motor-correo-v2"`, `record Entrada`, `evaluar(Entrada)` (seis pasos por prioridad) y los auxiliares `decide` e `incierta` | INVENTARIADO | doc 22 §11.2 |
| `integraciones/servicio/EvaluacionCorreoProgramado.java` | constructor (parámetro `motor`: v1 o v2), `procesarV2` (**nuevo**), `explicarSiguiente` (**nuevo**), `lanzarExplicacion` (**nuevo**), `cerrar(…, version, explicacionPendiente)` (sobrecarga **nueva**); `procesarSiguiente`, `crearIncidente` y los demás métodos previos a v2 | INVENTARIADO | doc 22 §11.3 y §11.4 |
| `integraciones/servicio/EvaluacionCorreoService.java` | `estados(ContextoColector, List<String>)` (**nuevo, sin confirmar**), `llm(String)` privado (suma `explicacion_estado` y `recomendaciones`), `pendientes`, `resultado` y los demás | INVENTARIADO | doc 22 §5.6 |
| `integraciones/servicio/EvaluacionCorreoValidador.java`, `integraciones/web/EvaluacionCorreoController.java` | sin cambios en esta pasada | INVENTARIADO | doc 22 §5.1 |
| `integraciones/repositorio/EvaluacionCorreoRepositorio.java` | `cerrar(…, conservarTexto)` (sobrecarga **nueva**), `reclamarExplicacion`, `guardarExplicacion`, `reprogramarExplicacion`, `estadosPorCola` (**nuevo, sin confirmar**), `record Explicable`, `record EstadoCola`; el resto del repositorio previo a v2 | INVENTARIADO | doc 22 §11.3 |
| `integraciones/web/dto/EvaluacionCorreoDtos.java` | `ResumenLlm` (suma `explicacionEstado` y `recomendaciones`), `EstadoEvaluacion` y `EstadosEvaluacion` (**nuevos, sin confirmar**) | INVENTARIADO | doc 22 §5.6 |
| `ia/servicio/EvaluadorCorreoLlm.java` (paquete `ia`, no `integraciones`) | `explicar`, `record Decision`, `record Explicacion`, `contextoDecision`, `validarExplicacion`, `VERSION_EXPLICADOR`; recurso `src/main/resources/ia/explicador-correo-v1.txt` | INVENTARIADO | doc 22 §11.4 |

Pruebas añadidas (sin fila por prueba en `ARCHIVOS/12_PRUEBAS.md`): `MotorCorreoV2Test` (7 `@Test`), `EvaluacionCorreoV2Test` (9 `@Test`, unitarias, ejecutadas por el autor del commit: backend 443/443 en `ab8864b`; la prueba nueva de `estados` está en el árbol sin confirmar y **no consta su ejecución**), `EvaluadorCorreoLlmTest` (11 `@Test`; `ab8864b` añadió las del explicador) y `EvaluacionCorreoV2IT` (6 `@Test`, integración, **ejecutada el 2026-11-28 contra `Incidesec_test`: 6/6**; antes estaba compilada y no ejecutada: escribe en `Incidesec_test` durante F8). Los conteos de `@Test` salen de contar la anotación en los archivos; no son resultados de ejecución.
