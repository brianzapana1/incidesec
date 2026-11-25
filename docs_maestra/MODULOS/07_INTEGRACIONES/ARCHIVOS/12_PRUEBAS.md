# 07_INTEGRACIONES — Pruebas automatizadas del bloque

> Generado a partir del código de `backend/src/test/java/com/incidesec/backend/integraciones/` el 2026-11-24 (`main` en `198693f`). Cada prueba se describe con su nombre, que en este proyecto es una frase en español que dice lo que verifica.
>
> **Estado de ejecución:** en esta tarea **no** se ejecutaron (no hubo cambios de código). Última ejecución documentada: `docs/estado/ESTADO_ACTUAL.md` §0.S20, el 2026-11-18, con la suite **completa** del backend: 387 unitarias y 445 de integración, sin fallos, incluidas `LiberacionDirectaIT` 8, `OrdenesCorreoIT` 9 y `ContenidoCorreoIT` 3. Son cifras **históricas**, no de esta tarea.

## 1. Resumen

| Medida | Valor |
|---|---:|
| Archivos de prueba | 32 (31 clases de prueba y 1 utilidad, `SimuladorWazuh`) |
| Pruebas unitarias (`*Test`, sin PostgreSQL) | 97 |
| Pruebas de integración (`*IT`, perfil `integracion` contra `Incidesec_test`) | 100 |
| **Total de métodos de prueba** | **197** |

Comandos (desde `backend/`): `mvn -B -ntp test` (unitarias) y `mvn -B -ntp verify -Pintegracion` (integración; exige `INCIDESEC_TEST_DB_URL`, `_USER` y `_PASSWORD`).

## 2. Por archivo

### 2.1 `AsignacionesWazuhTest.java` (unitaria, 46 líneas, 2 pruebas)

Objetivo: AsignacionesWazuh.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `asignaPorInstanciaYAgenteYNormalizaLaInstancia` | Asigna por instancia y agente y normaliza la instancia |
| 2 | `unaConfiguracionContradictoriaOMalFormadaAbortaElArranque` | Una configuracion contradictoria o mal formada aborta el arranque |

### 2.2 `ClaveApiTest.java` (unitaria, 74 líneas, 3 pruebas)

Objetivo: ClaveApi y LimitadorColector.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `generaClavesUnicasConFormatoYHuellaSha256` | Genera claves unicas con formato y huella sha256 |
| 2 | `analizaSoloLaFormaExactaYLaHuellaCoincideConElSecretoOriginal` | Analiza solo la forma exacta y la huella coincide con el secreto original |
| 3 | `limitadorConcedeHastaElMaximoPorVentanaYSeReiniciaAlVencer` | Limitador concede hasta el maximo por ventana y se reinicia al vencer |

### 2.3 `ClavesSecretasTest.java` (unitaria, 34 líneas, 2 pruebas)

Objetivo: ClavesSecretas.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `detectaNombresConApariencia` | Detecta nombres con apariencia |
| 2 | `aceptaIdentificadoresLegitimos` | Acepta identificadores legitimos |

### 2.4 `ConsolidacionIntegracionesTest.java` (unitaria, 118 líneas, 4 pruebas)

Objetivo: OperacionesWazuh, VinculacionWazuh y FuenteValidador.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `soloSePermitenLasOperacionesDeLectura` | Solo se permiten las operaciones de lectura |
| 2 | `laModalidadDedicadaSoloAutorizaConPruebaVigenteYSinOtraOrganizacion` | La modalidad dedicada solo autoriza con prueba vigente y sin otra organizacion |
| 3 | `laConfiguracionDelAsistenteSeValida` | La configuracion del asistente se valida |
| 4 | `laAsignacionDelOperadorIndicaSiLaInstanciaEsDeOtra` | La asignacion del operador indica si la instancia es de otra |

### 2.5 `CorreoNormalizadorTest.java` (unitaria, 239 líneas, 12 pruebas)

Objetivo: CorreoNormalizador.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `normalizaDistinguiendoLoPropuestoDeLoEjecutado` | Normaliza distinguiendo lo propuesto de lo ejecutado |
| 2 | `laAccionSmtpNuncaSeDeduceDeLaPropuestaDeRspamd` | La accion smtp nunca se deduce de la propuesta de rspamd |
| 3 | `laIdentidadDependeDeColaDestinatarioFaseYHoraDelLog` | La identidad depende de cola destinatario fase y hora del log |
| 4 | `sinColaNiSesionNoHayIdentidadYElReenvioExigeCola` | Sin cola ni sesion no hay identidad y el reenvio exige cola |
| 5 | `codigoSmtpDebeSerCoherenteConLaAccion` | Codigo smtp debe ser coherente con la accion |
| 6 | `noSeAsumeEntregaDeLoRechazadoRetenidoODescartado` | No se asume entrega de lo rechazado retenido o descartado |
| 7 | `resultadosDeAutenticacionYPuntuacion` | Resultados de autenticacion y puntuacion |
| 8 | `simbolosYAdjuntosSoloMetadatosYAcotados` | Simbolos y adjuntos solo metadatos y acotados |
| 9 | `direccionesYFechas` | Direcciones y fechas |
| 10 | `elTituloNoLlevaElAsuntoYElTextoLibreSeSaneaOSeRechaza` | El titulo no lleva el asunto y el texto libre se sanea o se rechaza |
| 11 | `laHuellaCambiaConLaAccionElCodigoYElMotivo` | La huella cambia con la accion el codigo y el motivo |
| 12 | `elPayloadTecnicoNoLlevaDireccionesNiAsunto` | El payload tecnico no lleva direcciones ni asunto |

### 2.6 `DestinoSalienteTest.java` (unitaria, 228 líneas, 12 pruebas)

Objetivo: DestinoSaliente.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `aceptaUnDestinoPublicoHttpsConPuertoPermitidoYDevuelveLaDireccionFijada` | Acepta un destino publico https con puerto permitido y devuelve la direccion fijada |
| 2 | `rechazaEsquemasCredencialesConsultaYPuertosNoPermitidos` | Rechaza esquemas credenciales consulta y puertos no permitidos |
| 3 | `rechazaDireccionesInternasMetadatosYFormasEngananosas` | Rechaza direcciones internas metadatos y formas engananosas |
| 4 | `unRecursoConfiableAdministradoSoloAbreEseParHostPuerto` | Un recurso confiable administrado solo abre ese par host puerto |
| 5 | `prefijosIpv6EIpv4ReservadosSeRechazanComoFormasEngananosas` | Prefijos ipv6 e ipv4 reservados se rechazan como formas engananosas |
| 6 | `laExcepcionConfiableSoloRelajaDireccionPrivadaYNoLoopbackMetadatosMulticastOMixtas` | La excepcion confiable solo relaja direccion privada y no loopback metadatos multicast o mixtas |
| 7 | `puertoVacioYHostConPuntoFinalYMayusculas` | Puerto vacio y host con punto final y mayusculas |
| 8 | `formasNumericasDeIpv4NoSeAceptanComoHost` | Formas numericas de ipv4 no se aceptan como host |
| 9 | `unaRedireccionSeValidaComoDestinoNuevo` | Una redireccion se valida como destino nuevo |
| 10 | `unDestinoConIpFijadaCgnatSeAdmiteSinDnsYVerificaTlsContraElNombre` | Un destino con ip fijada cgnat se admite sin dns y verifica tls contra el nombre |
| 11 | `cgnatSoloParaLaDireccionYElPuertoExactosConfigurados` | Cgnat solo para la direccion y el puerto exactos configurados |
| 12 | `laConfiguracionDeDestinosFijadosEsEstricta` | La configuracion de destinos fijados es estricta |

### 2.7 `FuenteServiceTest.java` (unitaria, 96 líneas, 5 pruebas)

Objetivo: FuenteService (Mockito).

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `activarSinReferenciaDa409IncompletaYNoCambiaNiAudita` | Activar sin referencia da409 incompleta y no cambia ni audita |
| 2 | `activarCompletaAuditaUnaVezYReactivarNoDuplicaAuditoria` | Activar completa audita una vez y reactivar no duplica auditoria |
| 3 | `actualizarUnaFuenteActivaDa409YUnaAjenaDa404` | Actualizar una fuente activa da409 y una ajena da404 |
| 4 | `crearConClaveDuplicadaDa409YNoAudita` | Crear con clave duplicada da409 y no audita |
| 5 | `validacionFallidaNoLlegaAlRepositorio` | Validacion fallida no llega al repositorio |

### 2.8 `FuenteValidadorTest.java` (unitaria, 140 líneas, 10 pruebas)

Objetivo: FuenteValidador.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `tipoYModoCombinados` | Tipo y modo combinados |
| 2 | `wazuhAdmiteLaUrlDelManagerSinCredencialesNiConsulta` | Wazuh admite la url del manager sin credenciales ni consulta |
| 3 | `intervaloSegunModo` | Intervalo segun modo |
| 4 | `claveYNombre` | Clave y nombre |
| 5 | `endpointSinCredencialesNiConsulta` | Endpoint sin credenciales ni consulta |
| 6 | `referenciaSecretoEsSoloUnIdentificador` | Referencia secreto es solo un identificador |
| 7 | `configuracionAceptaSoloElEsquemaPermitidoPorTipo` | Configuracion acepta solo el esquema permitido por tipo |
| 8 | `configuracionRechazaSecretosEnCualquierForma` | Configuracion rechaza secretos en cualquier forma |
| 9 | `configuracionRechazaAnidadosTiposIncorrectosYValoresPeligrosos` | Configuracion rechaza anidados tipos incorrectos y valores peligrosos |
| 10 | `faltantesParaActivar` | Faltantes para activar |

### 2.9 `NormalizadorSenalTest.java` (unitaria, 102 líneas, 5 pruebas)

Objetivo: NormalizadorSenal.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `normalizaRecortandoYCalculandoHuella` | Normaliza recortando y calculando huella |
| 2 | `camposOpcionalesPuedenFaltar` | Campos opcionales pueden faltar |
| 3 | `rechazaConCodigosFijos` | Rechaza con codigos fijos |
| 4 | `permiteSaltosDeLineaEnLaDescripcion` | Permite saltos de linea en la descripcion |
| 5 | `redactaValoresBajoNombresSecretosEnCualquierNivelYConservaElEvento` | Redacta valores bajo nombres secretos en cualquier nivel y conserva el evento |

### 2.10 `PoliticaCorreoValidadorTest.java` (unitaria, 76 líneas, 4 pruebas)

Objetivo: PoliticaCorreoValidador.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `lasCondicionesQuedanEnFormaCanonicaYEstable` | Las condiciones quedan en forma canonica y estable |
| 2 | `elEsquemaEsCerrado` | El esquema es cerrado |
| 3 | `niTodoElCorreoNiUnaListaBlancaPorRemitenteSinDmarc` | Ni todo el correo ni una lista blanca por remitente sin dmarc |
| 4 | `laConfiguracionPublicadaTieneOrdenFijo` | La configuracion publicada tiene orden fijo |

### 2.11 `WazuhNormalizadorTest.java` (unitaria, 273 líneas, 15 pruebas)

Objetivo: WazuhNormalizador.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `normalizaUnaAlertaDeDefenderConSusCamposTecnicos` | Normaliza una alerta de defender con sus campos tecnicos |
| 2 | `noConservaElLogCompletoNiElDocumentoYSoloUnDetalleTecnicoAcotado` | No conserva el log completo ni el documento y solo un detalle tecnico acotado |
| 3 | `laIdentidadEsElIdDeLaAlertaYNoElAgenteNiLaReglaNiElNombre` | La identidad es el id de la alerta y no el agente ni la regla ni el nombre |
| 4 | `laHuellaCambiaSiCambiaElContenidoConLaMismaIdentidad` | La huella cambia si cambia el contenido con la misma identidad |
| 5 | `validaReglaNivelAgenteYFecha` | Valida regla nivel agente y fecha |
| 6 | `textosConControlOBidiOExcesivosSeRechazan` | Textos con control o bidi o excesivos se rechazan |
| 7 | `sinProveedorDefenderNoSeInventaUnaAmenaza` | Sin proveedor defender no se inventa una amenaza |
| 8 | `nivelesNoEnterosOQueDesbordanSeRechazanYLosNumerosNoSustituyenATexto` | Niveles no enteros o que desbordan se rechazan y los numeros no sustituyen a texto |
| 9 | `elTituloCabeEnVarchar250YNoPartePares` | El titulo cabe en varchar250 y no parte pares |
| 10 | `agente000DelManagerSeAceptaYUnaAlertaSinAgenteSeRechaza` | Agente000 del manager se acepta y una alerta sin agente se rechaza |
| 11 | `ipv4ConCerosALaIzquierdaSeDescartaYUnSurrogateSueltoSeRechaza` | Ipv4 con ceros a la izquierda se descarta y un surrogate suelto se rechaza |
| 12 | `sinCampoDeOrganizacionEnElContratoDeSalida` | Sin campo de organizacion en el contrato de salida |
| 13 | `ipDeOrigenSoloSeAceptaComoLiteral` | Ip de origen solo se acepta como literal |
| 14 | `alertasWindowsYDefenderDelLaboratorioSeNormalizanSinDatosPersonalesNiMensajeCompleto` | Alertas windows y defender del laboratorio se normalizan sin datos personales ni mensaje completo |
| 15 | `laFechaAceptaDesfaseConDosPuntosYZuluComoElMismoInstante` | La fecha acepta desfase con dos puntos y zulu como el mismo instante |

### 2.12 `servicio/CifradoCredencialesTest.java` (unitaria, 124 líneas, 5 pruebas)

Objetivo: CifradoCredenciales (y la caída a la referencia).

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `idaYVueltaYNonceDistintoEnCadaCifrado` | Ida y vuelta y nonce distinto en cada cifrado |
| 2 | `alteracionClaveIncorrectaYSustitucionEntreFilasFallan` | Alteracion clave incorrecta y sustitucion entre filas fallan |
| 3 | `reinicioYRotacionDeLaClaveMaestra` | Reinicio y rotacion de la clave maestra |
| 4 | `sinClaveNoHayCifradoYUnaClaveInvalidaAbortaElArranque` | Sin clave no hay cifrado y una clave invalida aborta el arranque |
| 5 | `unaCredencialV7RevocadaNoCaeALaReferenciaDelOperador` | Una credencial v7 revocada no cae a la referencia del operador |

### 2.13 `servicio/ClienteHttpsFijadoTest.java` (unitaria, 143 líneas, 6 pruebas)

Objetivo: ClienteHttpsFijado (servidor TLS local).

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `conectaALaIpFijadaVerificaElNombreYLeeChunked` | Conecta a la ip fijada verifica el nombre y lee chunked |
| 2 | `certificadoDeOtroNombreOAutofirmadoNoConfiableSeRechaza` | Certificado de otro nombre o autofirmado no confiable se rechaza |
| 3 | `noSigueRedireccionesNiAceptaRespuestasGrandesNiLentas` | No sigue redirecciones ni acepta respuestas grandes ni lentas |
| 4 | `elPlazoTotalCortaUnHandshakeQueNuncaTermina` | El plazo total corta un handshake que nunca termina |
| 5 | `cabecerasYRutasConSaltosDeLineaSeRechazan` | Cabeceras y rutas con saltos de linea se rechazan |
| 6 | `certificadoVencidoYPuertoCerradoDanCodigosDeDiagnosticoSinDatos` | Certificado vencido y puerto cerrado dan codigos de diagnostico sin datos |

### 2.14 `servicio/PoliticaCorreoSimuladorTest.java` (unitaria, 119 líneas, 9 pruebas)

Objetivo: PoliticaCorreoSimulador.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `casosDeParidadConElLua` | Casos de paridad con el lua |
| 2 | `empateDePrioridadGanaElCodigoMenor` | Empate de prioridad gana el codigo menor |
| 3 | `conflictoSombreada` | Conflicto sombreada |
| 4 | `conflictoRedundante` | Conflicto redundante |
| 5 | `sinConflictoCuandoLaAnteriorEsMasEstrecha` | Sin conflicto cuando la anterior es mas estrecha |
| 6 | `remitenteDeDireccionCubiertoPorSuDominio` | Remitente de direccion cubierto por su dominio |
| 7 | `puntuacionMinimaMasAltaImplicaALaMasBaja` | Puntuacion minima mas alta implica a la mas baja |
| 8 | `prioridadIgualConAccionesDistintas` | Prioridad igual con acciones distintas |
| 9 | `prioridadIgualSinSolapamientoNoEsConflicto` | Prioridad igual sin solapamiento no es conflicto |

### 2.15 `servicio/VerificacionGatewayServiceTest.java` (unitaria, 102 líneas, 3 pruebas)

Objetivo: VerificacionGatewayService (Mockito).

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `estadosDelGateway` | Estados del gateway |
| 2 | `soloFuentesDeCorreoYDeLaOrganizacion` | Solo fuentes de correo y de la organizacion |
| 3 | `registrosMx` | Registros mx |

### 2.16 `ColectorIngestaIT.java` (IT, 443 líneas, 11 pruebas)

Objetivo: Cadena del colector, credenciales de entrada e ingesta.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `laClaveSeMuestraUnaVezSoloSeGuardaSuHuellaYLasLecturasNoLaRevelan` | La clave se muestra una vez solo se guarda su huella y las lecturas no la revelan |
| 2 | `soloLasFuentesPushTienenClaveYSeExigePermisoYSeAislaPorOrganizacion` | Solo las fuentes push tienen clave y se exige permiso y se aisla por organizacion |
| 3 | `ingestaConClaveValidaUsaLaOrganizacionDeLaCredencialNuncaLaDelCuerpo` | Ingesta con clave valida usa la organizacion de la credencial nunca la del cuerpo |
| 4 | `credencialesInvalidasRevocadasVencidasOConFuenteInactivaRecibenElMismo401` | Credenciales invalidas revocadas vencidas o con fuente inactiva reciben el mismo401 |
| 5 | `laClaveDeUnTipoNoSirveParaOtroContrato` | La clave de un tipo no sirve para otro contrato |
| 6 | `idempotenciaDeLoteYDeduplicacionPorIdentificadorExterno` | Idempotencia de lote y deduplicacion por identificador externo |
| 7 | `peticionesConcurrentesConElMismoEventoRegistranUnaSolaSenal` | Peticiones concurrentes con el mismo evento registran una sola senal |
| 8 | `rotacionConSolapamientoLimiteDeVigentesYRevocacionDeLaAnterior` | Rotacion con solapamiento limite de vigentes y revocacion de la anterior |
| 9 | `limitesDeTamanoDeCuerpoYDeFrecuencia` | Limites de tamano de cuerpo y de frecuencia |
| 10 | `unaOrganizacionInactivaDejaDeAceptarIngesta` | Una organizacion inactiva deja de aceptar ingesta |
| 11 | `elMapeoDeAgentesWazuhSoloLoDaUnaVinculacionAprobadaDeEsaFuenteYOrganizacion` | El mapeo de agentes wazuh solo lo da una vinculacion aprobada de esa fuente y organizacion |

### 2.17 `ContenidoCorreoIT.java` (IT, 194 líneas, 3 pruebas)

Objetivo: ContenidoCorreoService y su controlador.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `cicloCompletoPedirTirarResponderConsultarConAuditoriaSinContenidoYSinPersistirlo` | Ciclo completo pedir tirar responder consultar con auditoria sin contenido y sin persistirlo |
| 2 | `permisosAislamientoPorOrganizacionYPersona` | Permisos aislamiento por organizacion y persona |
| 3 | `resultadoInvalidoOExcesivoSeRechazaYUnErrorDelGatewayLlegaALaPersona` | Resultado invalido o excesivo se rechaza y un error del gateway llega a la persona |

### 2.18 `CorreoIngestaIT.java` (IT, 281 líneas, 12 pruebas)

Objetivo: CorreoIngestaService y CorreoNormalizador con BD.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `registraSenalConExtensionDistinguiendoPropuestaYAccionEjecutada` | Registra senal con extension distinguiendo propuesta y accion ejecutada |
| 2 | `sinAccionSmtpInformadaQuedaDesconocidaYNoSeInventaLaEntrega` | Sin accion smtp informada queda desconocida y no se inventa la entrega |
| 3 | `deduplicaPorColaDestinatarioFaseYHoraPeroNoFusionaDestinatariosDistintos` | Deduplica por cola destinatario fase y hora pero no fusiona destinatarios distintos |
| 4 | `laMismaColaEnOtraInstanciaOOrganizacionEsOtraSenal` | La misma cola en otra instancia o organizacion es otra senal |
| 5 | `guardaAdjuntosSoloComoMetadatos` | Guarda adjuntos solo como metadatos |
| 6 | `ingestaParcialConRechazosPorIncoherenciaConCodigosFijos` | Ingesta parcial con rechazos por incoherencia con codigos fijos |
| 7 | `mismaIdentidadConContenidoDistintoEsConflictoYNoSobrescribeLaSenalOriginal` | Misma identidad con contenido distinto es conflicto y no sobrescribe la senal original |
| 8 | `laEntregaExigeUnFiltradoPrevioYNoContradiceRechazosNiDescartes` | La entrega exige un filtrado previo y no contradice rechazos ni descartes |
| 9 | `laPropuestaDeRspamdYLaAccionEfectivaDelMismoSegundoSonDosEventosEnCualquierOrden` | La propuesta de rspamd y la accion efectiva del mismo segundo son dos eventos en cualquier orden |
| 10 | `unaColaReutilizadaNoHeredaElRechazoDeUnMensajeAntiguo` | Una cola reutilizada no hereda el rechazo de un mensaje antiguo |
| 11 | `soloAceptaFuentesDeTipoCorreoActivasDeLaOrganizacion` | Solo acepta fuentes de tipo correo activas de la organizacion |
| 12 | `reintentoDelLoteConLaMismaClaveNoReprocesa` | Reintento del lote con la misma clave no reprocesa |

### 2.19 `FuentesIT.java` (IT, 218 líneas, 7 pruebas)

Objetivo: FuenteController y FuenteService con BD.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `sinTokenDa401SinPermisoDa403` | Sin token da401 sin permiso da403 |
| 2 | `creaInactivaNoDevuelveSecretoYAudita` | Crea inactiva no devuelve secreto y audita |
| 3 | `rechazaConfiguracionInvalida` | Rechaza configuracion invalida |
| 4 | `claveDuplicadaDa409YOtraOrganizacionPuedeUsarla` | Clave duplicada da409 y otra organizacion puede usarla |
| 5 | `activarExigeConfiguracionCompletaYDesactivarPermiteEditar` | Activar exige configuracion completa y desactivar permite editar |
| 6 | `filtraPorTipoYNoVeFuentesDeOtraOrganizacion` | Filtra por tipo y no ve fuentes de otra organizacion |
| 7 | `creacionConcurrenteConLaMismaClaveSoloCreaUna` | Creacion concurrente con la misma clave solo crea una |

### 2.20 `GatewayAdaptadorSimulacionIT.java` (IT, 228 líneas, 1 pruebas)

Objetivo: Adaptador Python del gateway contra el backend (Postfix simulado).

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `cicloCompletoDelAdaptadorContraElBackendConPostfixSimulado` | Ciclo completo del adaptador contra el backend con postfix simulado |

### 2.21 `IngestaIT.java` (IT, 250 líneas, 13 pruebas)

Objetivo: IngestaService e IngestaController.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `registraSenalesPendientesConProcedenciaYAudita` | Registra senales pendientes con procedencia y audita |
| 2 | `duplicadoDentroYFueraDelLoteNoCreaSenalNueva` | Duplicado dentro y fuera del lote no crea senal nueva |
| 3 | `mismoIdentificadorEnOtraFuenteOOtraOrganizacionEsOtraSenal` | Mismo identificador en otra fuente o otra organizacion es otra senal |
| 4 | `ingestaParcialConservaLosValidosYReportaMotivosFijos` | Ingesta parcial conserva los validos y reporta motivos fijos |
| 5 | `metadatosConSecretosSeGuardanRedactados` | Metadatos con secretos se guardan redactados |
| 6 | `reintentoConLaMismaClaveDeIdempotenciaDevuelveElResultadoGuardadoSinReprocesar` | Reintento con la misma clave de idempotencia devuelve el resultado guardado sin reprocesar |
| 7 | `fuenteInactivaAjenaOInexistenteSeRechazaConElMismoError` | Fuente inactiva ajena o inexistente se rechaza con el mismo error |
| 8 | `metadatosConNulSeRechazanSinTumbarElLote` | Metadatos con nul se rechazan sin tumbar el lote |
| 9 | `trasDesactivarLaFuenteLaIngestaSeRechazaYNoSeRegistranSenales` | Tras desactivar la fuente la ingesta se rechaza y no se registran senales |
| 10 | `elContratoGenericoSoloAceptaFuentesDeTipoAPI` | El contrato generico solo acepta fuentes de tipo api |
| 11 | `loteVacioOExcesoDeEventosDa400` | Lote vacio o exceso de eventos da400 |
| 12 | `lotesConcurrentesConElMismoEventoCreanUnaSolaSenal` | Lotes concurrentes con el mismo evento crean una sola senal |
| 13 | `lotesConcurrentesConLaMismaClaveDeIdempotenciaSeProcesanUnaVez` | Lotes concurrentes con la misma clave de idempotencia se procesan una vez |

### 2.22 `LiberacionDirectaIT.java` (IT, 343 líneas, 8 pruebas)

Objetivo: Liberación DIRECTA (V9).

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `adminAutorizadoLiberaDirectoSinSegundaAprobacionYElGatewayLaEjecutaUnaSolaVezSoloEseMensaje` | Admin autorizado libera directo sin segunda aprobacion y el gateway la ejecuta una sola vez solo ese mensaje |
| 2 | `sinElPermisoOSinLaPoliticaNoHayLiberacionDirectaYLaOrganizacionAjenaNoSeToca` | Sin el permiso o sin la politica no hay liberacion directa y la organizacion ajena no se toca |
| 3 | `elTopeDePuntuacionMantieneLaDobleAprobacionDeLoMasRiesgosoYFallaCerradoSinPuntuacion` | El tope de puntuacion mantiene la doble aprobacion de lo mas riesgoso y falla cerrado sin puntuacion |
| 4 | `laBaseSoloAdmiteLaMismaPersonaCuandoLaFilaDeclaraDirectaYNuncaLaDejaSolicitada` | La base solo admite la misma persona cuando la fila declara directa y nunca la deja solicitada |
| 5 | `siElGatewayNoTomaLaOrdenSeMarcaRetrasadaYNoSeFingeLiberacion` | Si el gateway no toma la orden se marca retrasada y no se finge liberacion |
| 6 | `elTopeNoSeBorraEnSilencioYElPutValidaSusLimites` | El tope no se borra en silencio y el put valida sus limites |
| 7 | `laPuntuacionDeUnaColaReutilizadaNoSirveParaElTopeYLaAuditoriaDejaLaEvidenciaUsada` | La puntuacion de una cola reutilizada no sirve para el tope y la auditoria deja la evidencia usada |
| 8 | `laEvidenciaDeComoSeAutorizoNoSeReescribePorUpdate` | La evidencia de como se autorizo no se reescribe por update |

### 2.23 `OrdenesCorreoBarridoProgramadoIT.java` (IT, 73 líneas, 1 pruebas)

Objetivo: OrdenesCorreoProgramado.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `elPlanificadorEjecutaElBarridoSolo` | El planificador ejecuta el barrido solo |

### 2.24 `OrdenesCorreoIT.java` (IT, 481 líneas, 9 pruebas)

Objetivo: OrdenCorreoService, repositorio y controladores.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `retenidoUneLaPropuestaDeRspamdYLaRetencionRealDePostfixSinMezclarlasNiInventarDatos` | Retenido une la propuesta de rspamd y la retencion real de postfix sin mezclarlas ni inventar datos |
| 2 | `liberacionConCuatroOjosGatewayResultadoYEntregaConfirmada` | Liberacion con cuatro ojos gateway resultado y entrega confirmada |
| 3 | `rechazoRetencionYReglasDelMensaje` | Rechazo retencion y reglas del mensaje |
| 4 | `ordenesVencidasSeCancelanYLasPendientesSePuedenCancelar` | Ordenes vencidas se cancelan y las pendientes se pueden cancelar |
| 5 | `concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway` | Concurrencia dos aprobadores cancelar contra aprobar y dos sondeos del gateway |
| 6 | `barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar` | Barrido cancela vencidas alerta atascadas una vez y reconcilia sin ejecutar |
| 7 | `lasGuardasDeEstadoDevuelvenCeroFilasCuandoLaOrdenYaCambio` | Las guardas de estado devuelven cero filas cuando la orden ya cambio |
| 8 | `estresDeBloqueosTomarExpirarCancelarYAprobarNoDanErrores` | Estres de bloqueos tomar expirar cancelar y aprobar no dan errores |
| 9 | `permisosAislamientoYOtroGateway` | Permisos aislamiento y otro gateway |

### 2.25 `PoliticasCorreoIT.java` (IT, 285 líneas, 5 pruebas)

Objetivo: Políticas de correo de punta a punta.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `cadaClaveSirveSoloParaSuFuncionYLaFuenteDeCorreoAdmiteUnSoloGateway` | Cada clave sirve solo para su funcion y la fuente de correo admite un solo gateway |
| 2 | `cicloCompletoPublicarTirarConfirmarYDesactivar` | Ciclo completo publicar tirar confirmar y desactivar |
| 3 | `unaHuellaDistintaOUnFalloDejanLaPoliticaEnErrorSinFigurarComoAplicada` | Una huella distinta o un fallo dejan la politica en error sin figurar como aplicada |
| 4 | `aislamientoEntreOrganizacionesFuentesYPermisos` | Aislamiento entre organizaciones fuentes y permisos |
| 5 | `simularConflictosYSincronizacionSonSoloDeIncidesecYAisladosPorOrganizacion` | Simular conflictos y sincronizacion son solo de incidesec y aislados por organizacion |

### 2.26 `servicio/CredencialesSalientesIT.java` (IT, 265 líneas, 5 pruebas)

Objetivo: CredencialSalienteService con BD.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `registraRotaYRevocaSinExponerElSecretoYSobreviveAlReinicio` | Registra rota y revoca sin exponer el secreto y sobrevive al reinicio |
| 2 | `otraOrganizacionNoVeNiUsaLaCredencial` | Otra organizacion no ve ni usa la credencial |
| 3 | `permisosYEntradasManipuladas` | Permisos y entradas manipuladas |
| 4 | `sinClaveMaestraFallaDeFormaSegura` | Sin clave maestra falla de forma segura |
| 5 | `registrosConcurrentesDejanUnaSolaActiva` | Registros concurrentes dejan una sola activa |

### 2.27 `servicio/MultiempresaWazuhIT.java` (IT, 324 líneas, 5 pruebas)

Objetivo: Aislamiento multiorganización de Wazuh.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `cadaOrganizacionSoloIncorporaSuAgenteYNingunaSeApropiaDelAjeno` | Cada organizacion solo incorpora su agente y ninguna se apropia del ajeno |
| 2 | `elSondeoDeCadaOrganizacionSoloImportaSuAgenteNiConRegistrosHeredadosNiConUnIndexerQueIgnoraElFiltro` | El sondeo de cada organizacion solo importa su agente ni con registros heredados ni con un indexer que ignora el filtro |
| 3 | `unAgenteRevocadoDejaDeImportarseParaLaOrganizacionQuePerdioLaAutorizacion` | Un agente revocado deja de importarse para la organizacion que perdio la autorizacion |
| 4 | `dosInstalacionesWazuhPuedenRepetirElIdDeAgenteSinConfundirse` | Dos instalaciones wazuh pueden repetir el id de agente sin confundirse |
| 5 | `aprobacionesSimultaneasDeLaMismaIdentidadSoloDejanUnaVigente` | Aprobaciones simultaneas de la misma identidad solo dejan una vigente |

### 2.28 `servicio/PrecongelacionBdTemporalIT.java` (IT, 228 líneas, 2 pruebas)

Objetivo: V7 y confirmación del SUPERADMIN en una base temporal.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `v7CifraRotaAislaRevocaYRecifraConLaClaveNueva` | V7 cifra rota aisla revoca y recifra con la clave nueva |
| 2 | `elSuperadminConfirmaDesdeLaInterfazSinTransferenciasNiBloqueosPermanentes` | El superadmin confirma desde la interfaz sin transferencias ni bloqueos permanentes |

### 2.29 `servicio/SimuladorWazuh.java` (utilidad, 197 líneas, 0 pruebas)

Objetivo: Utilidad: simulador HTTPS de Wazuh (sin pruebas).

Sin métodos `@Test`: servidor HTTPS en *loopback* que imita al Wazuh Indexer y al Manager. Lo usan `WazuhPullIT`, `VerificacionWazuhIT` y `MultiempresaWazuhIT`.

### 2.30 `servicio/VerificacionGatewayIT.java` (IT, 84 líneas, 2 pruebas)

Objetivo: Asistente del gateway con BD.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `delGatewayConfiguradoSinEventosAOperativoYLaOtraOrganizacionNoLoVe` | Del gateway configurado sin eventos a operativo y la otra organizacion no lo ve |
| 2 | `losEndpointsDelAsistenteExigenGestionarYNoCruzanOrganizaciones` | Los endpoints del asistente exigen gestionar y no cruzan organizaciones |

### 2.31 `servicio/VerificacionWazuhIT.java` (IT, 287 líneas, 7 pruebas)

Objetivo: VerificacionWazuhService y VinculacionWazuh.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `laVerificacionEsDeSoloLecturaRegistraLaPruebaYPermiteIncorporarAgentesDeLaInstalacionDedicada` | La verificacion es de solo lectura registra la prueba y permite incorporar agentes de la instalacion dedicada |
| 2 | `siOtraOrganizacionDemuestraAccesoALaMismaInstanciaEsCompartidaYNadieIncorporaSinAsignacion` | Si otra organizacion demuestra acceso a la misma instancia es compartida y nadie incorpora sin asignacion |
| 3 | `elClienteNoPuedeEscribirLaPruebaYEditarLaFuenteLaBorra` | El cliente no puede escribir la prueba y editar la fuente la borra |
| 4 | `credencialIncorrectaOTlsNoConfiableFallanSinRegistrarPrueba` | Credencial incorrecta o tls no confiable fallan sin registrar prueba |
| 5 | `moduloDeshabilitadoYFuenteAjena` | Modulo deshabilitado y fuente ajena |
| 6 | `sinConfirmacionDelOperadorLaVerificacionNoBastaNiMuestraEquiposAjenos` | Sin confirmacion del operador la verificacion no basta ni muestra equipos ajenos |
| 7 | `sinPermisoDeLecturaNoSeRegistraLaPrueba` | Sin permiso de lectura no se registra la prueba |

### 2.32 `servicio/WazuhPullIT.java` (IT, 388 líneas, 9 pruebas)

Objetivo: WazuhPullService contra SimuladorWazuh.

| # | Prueba | Qué verifica |
|---:|---|---|
| 1 | `sondeoPaginadoIncrementalDeduplicadoSoloDeAgentesAprobadosYSinIncidentes` | Sondeo paginado incremental deduplicado solo de agentes aprobados y sin incidentes |
| 2 | `aislamientoCredencialLigadaYDestinosNoPermitidos` | Aislamiento credencial ligada y destinos no permitidos |
| 3 | `sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos` | Sondeo automatico respeta intervalo no duplica y espera tras fallos |
| 4 | `dosSondeosSimultaneosDeLaMismaFuenteNoSeSolapan` | Dos sondeos simultaneos de la misma fuente no se solapan |
| 5 | `wazuhCaidoDa502AuditadoYApagadoDa503PorHttp` | Wazuh caido da502 auditado y apagado da503 por http |
| 6 | `unIndexerQueIgnoraElFiltroNoColaAlertasDeAgentesNoAprobados` | Un indexer que ignora el filtro no cola alertas de agentes no aprobados |
| 7 | `unAgenteAprobadoDespuesRecuperaSusAlertasConElSolapeORecuperarHoras` | Un agente aprobado despues recupera sus alertas con el solape o recuperar horas |
| 8 | `masDeMilAlertasPendientesAvanzanSinEstancarseNiPerderNada` | Mas de mil alertas pendientes avanzan sin estancarse ni perder nada |
| 9 | `sinAgentesAprobadosNoSeDescargaNingunaAlerta` | Sin agentes aprobados no se descarga ninguna alerta |

## 3. Lo que estas pruebas NO cubren

- **Wazuh real:** se prueba contra `SimuladorWazuh`. La validación real con el laboratorio está registrada aparte (`ESTADO_ACTUAL.md` §0.WZ), no en esta tarea.
- **Gateway real de Azure:** `GatewayAdaptadorSimulacionIT` simula Postfix. La ejecución real de una orden y la entrega al buzón figuran como **NO VALIDADO** en `ESTADO_ACTUAL.md` §0.S20.
- **Paridad con el Lua:** `casos-paridad.json` solo se ejecuta en Java; contra `incidesec_politicas.lua` se ejecuta a mano en Ubuntu.
- **Servidor SMTP propio (F1):** no tiene ninguna prueba de integración con el backend, porque no hay integración.
- **Sin prueba dedicada:** el método sin llamadores `CredencialSalienteService.recifrarPendientes` solo se prueba en `PrecongelacionBdTemporalIT` (H-INT-08); el llenado del mapa de `LimitadorColector` (H-INT-09); la cuenta de credenciales de cualquier ámbito en `VerificacionGatewayService` (H-INT-13).
