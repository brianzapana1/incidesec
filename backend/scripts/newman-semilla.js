// Siembra, con PETICIONES REALES a la API (sin ids inventados), las precondiciones de las carpetas 8i, Agentes, 8j, 8o, 8r, 8s y 8g. Opera sobre la COPIA temporal de la
// coleccion (la original no se modifica). Cada peticion sembrada lleva sus propias aserciones y se cuenta en el informe; ninguna asercion existente se elimina.
// Uso: require('./newman-semilla.js')(coleccion, protocolProfileBehavior)
'use strict';

function peticion(nombre, metodo, ruta, o = {}) {
  const cab = [];
  if (o.cuerpo !== undefined) cab.push({ key: 'Content-Type', value: 'application/json' });
  for (const [k, v] of Object.entries(o.cabeceras || {})) cab.push({ key: k, value: v });
  const eventos = [];
  if (o.previo) eventos.push({ listen: 'prerequest', script: { type: 'text/javascript', exec: o.previo.split('\n') } });
  if (o.prueba) eventos.push({ listen: 'test', script: { type: 'text/javascript', exec: o.prueba.split('\n') } });
  const token = o.token === undefined ? '{{accessToken}}' : o.token;
  return {
    name: 'Semilla Newman: ' + nombre,
    event: eventos,
    protocolProfileBehavior: o.perfil,
    request: {
      method: metodo, header: cab,
      auth: token ? { type: 'bearer', bearer: [{ key: 'token', value: token, type: 'string' }] } : { type: 'noauth' },
      body: o.cuerpo !== undefined ? { mode: 'raw', raw: JSON.stringify(o.cuerpo) } : undefined,
      url: '{{baseUrl}}' + ruta,
    },
  };
}

// Un usuario creado por la API nace con cambioPasswordRequerido=true y permisos vacios hasta que cambia su contrasena (primer acceso). Tres pasos: login, cambio de contrasena y login nuevo.
const activarUsuario = (etiqueta, correoVar, passVar, tokenVar) => [
  peticion('login inicial de ' + etiqueta + ' (primer acceso)', 'POST', '/api/auth/login', {
    token: null, cabeceras: { 'X-Incidesec-Token-Mode': 'body' },
    cuerpo: { dominio: '{{dominio}}', correo: '{{' + correoVar + '}}', password: '{{' + passVar + '}}' },
    prueba: ESTADO(200, "pm.collectionVariables.set('" + tokenVar + "', pm.response.json().accessToken);"),
  }),
  peticion('cambio de contrasena de ' + etiqueta + ' (primer acceso)', 'POST', '/api/auth/password', {
    token: '{{' + tokenVar + '}}',
    previo: "pm.collectionVariables.set('" + passVar + "Nueva', pm.collectionVariables.get('" + passVar + "') + 'x');",
    cuerpo: { passwordActual: '{{' + passVar + '}}', passwordNueva: '{{' + passVar + 'Nueva}}' },
    prueba: ESTADO(204),
  }),
  peticion('login de ' + etiqueta + ' con la contrasena nueva (permisos efectivos)', 'POST', '/api/auth/login', {
    token: null, cabeceras: { 'X-Incidesec-Token-Mode': 'body' },
    cuerpo: { dominio: '{{dominio}}', correo: '{{' + correoVar + '}}', password: '{{' + passVar + 'Nueva}}' },
    prueba: ESTADO(200, "pm.collectionVariables.set('" + tokenVar + "', pm.response.json().accessToken);"),
  }),
];

const ESTADO = (codigo, extra = '') => `pm.test('[semilla] ${codigo}', () => pm.response.to.have.status(${codigo}));\n` + extra;

module.exports = function (c, perfil) {
  const carpeta = (prefijo) => c.item.find((i) => i.name.startsWith(prefijo));
  const anteponer = (prefijo, items) => {
    const f = carpeta(prefijo);
    if (!f) throw new Error('no existe la carpeta ' + prefijo);
    items.forEach((i) => { i.protocolProfileBehavior = perfil; });
    f.item.unshift(...items);
  };
  const credencial = (fuenteVar, ambito, claveVar, idVar) => peticion('clave de API ' + ambito, 'POST', `/api/integraciones/fuentes/{{${fuenteVar}}}/credenciales`, {
    cuerpo: { passwordActual: '{{passwordActual}}', expiraEnDias: 30, ambito },
    prueba: ESTADO(201, `const j = pm.response.json(); pm.test('[semilla] clave isc_ de ${ambito}', () => pm.expect(j.claveApi).to.match(/^isc_/));\n`
      + `pm.collectionVariables.set('${claveVar}', j.claveApi);` + (idVar ? ` pm.collectionVariables.set('${idVar}', j.id);` : '')),
  });

  // ---- 8i: fuente CORREO activa con sus tres claves, usuario sin contenido y dos correos reales por la ingesta
  anteponer('8i.', [
    peticion('crear fuente CORREO', 'POST', '/api/integraciones/fuentes', {
      cuerpo: { tipo: 'CORREO', clave: 'correo-semilla-{{$timestamp}}', nombre: 'Correo semilla Newman', modo: 'PUSH', configuracion: { dominio: 'soporte.newman.example' }, referenciaSecreto: 'newman/correo-semilla' },
      prueba: ESTADO(201, "pm.collectionVariables.set('fuenteCorreoId', pm.response.json().id);"),
    }),
    peticion('activar fuente CORREO', 'POST', '/api/integraciones/fuentes/{{fuenteCorreoId}}/activar', { prueba: ESTADO(200) }),
    credencial('fuenteCorreoId', 'INGESTA', 'claveCorreoIngesta', null),
    credencial('fuenteCorreoId', 'POLITICAS', 'claveApiPoliticas', null),
    credencial('fuenteCorreoId', 'ORDENES', 'claveApiOrdenes', null),
    peticion('ingesta de dos correos FILTRADO (uno normal, uno RETENER)', 'POST', '/api/ingesta/correo', {
      token: null, cabeceras: { 'X-Incidesec-Api-Key': '{{claveCorreoIngesta}}' },
      previo: "pm.collectionVariables.set('semillaFecha', new Date(Date.now() - 5000).toISOString());",
      cuerpo: {
        idempotenciaClave: 'newman-semilla-{{$timestamp}}',
        eventos: [
          { smtpQueueId: 'NWM00000000000000001', remitente: 'remitente@externo.example', destinatario: 'soporte@soporte.newman.example', asunto: 'Mensaje sintetico normal',
            fase: 'FILTRADO', fechaEvento: '{{semillaFecha}}', resultadoSpf: 'PASS', resultadoDkim: 'NONE', resultadoDmarc: 'PASS', puntuacionRspamd: 2.05, accionRspamd: 'no action', accionSmtp: 'ENTREGAR' },
          { smtpQueueId: 'NWM00000000000000002', remitente: 'otro@externo.example', destinatario: 'soporte@soporte.newman.example', asunto: 'Mensaje sintetico retenido',
            fase: 'FILTRADO', fechaEvento: '{{semillaFecha}}', accionSmtp: 'RETENER', motivoTecnico: 'milter-hold', referenciaLog: 'postfix/cleanup NWM00000000000000002' },
          { smtpQueueId: 'NWM00000000000000003', remitente: 'tercero@externo.example', destinatario: 'soporte@soporte.newman.example', asunto: 'Retenido para cancelar',
            fase: 'FILTRADO', fechaEvento: '{{semillaFecha}}', accionSmtp: 'RETENER', motivoTecnico: 'milter-hold', referenciaLog: 'postfix/cleanup NWM00000000000000003' },
          { smtpQueueId: 'NWM00000000000000004', remitente: 'cuarto@externo.example', destinatario: 'soporte@soporte.newman.example', asunto: 'Retenido para reconciliar',
            fase: 'FILTRADO', fechaEvento: '{{semillaFecha}}', accionSmtp: 'RETENER', motivoTecnico: 'milter-hold', referenciaLog: 'postfix/cleanup NWM00000000000000004' },
        ],
      },
      prueba: ESTADO(200, "const j = pm.response.json(); pm.test('[semilla] COMPLETADA con 4 registrados', () => { pm.expect(j.estado).to.eql('COMPLETADA'); pm.expect(j.registrados).to.eql(4); });"),
    }),
    peticion('evaluacion preentrega con adjunto ejecutable (INGESTA; regla tecnica 1 del motor => BLOQUEAR; la procesa el planificador)', 'POST', '/api/ingesta/correo/evaluaciones', {
      token: null, cabeceras: { 'X-Incidesec-Api-Key': '{{claveCorreoIngesta}}' },
      previo: "pm.collectionVariables.set('semillaFecha', new Date(Date.now() - 4000).toISOString());",
      cuerpo: { smtpQueueId: 'NWM00000000000000001', sha256: '1111111111111111111111111111111111111111111111111111111111111111', remitente: 'remitente@externo.example', destinatarios: ['soporte@soporte.newman.example'],
        asunto: 'Mensaje sintetico normal', texto: 'Texto SINTETICO de prueba para Newman: reunion de coordinacion del equipo, sin enlaces ni datos reales.', urls: [], adjuntos: [{ nombre: 'factura.pdf.exe', tipo: 'application/x-msdownload', tamano: 2048 }],
        autenticacion: { spf: 'PASS', dkim: 'NONE', dmarc: 'PASS' }, indicadores: ['ISC_ADJUNTO_EJECUTABLE'], accionPolitica: 'ENTREGAR', versionPolitica: 'local', truncado: false, fechaAceptacion: '{{semillaFecha}}' },
      prueba: ESTADO(202),
    }),
    peticion('rol solo SENALES_LEER (sin contenido)', 'POST', '/api/admin/roles', {
      cuerpo: { codigo: 'SENALES_SIN_CONTENIDO_{{$timestamp}}', nombre: 'Senales sin contenido (semilla Newman)', permisos: ['SENALES_LEER'] },
      prueba: ESTADO(201, "pm.collectionVariables.set('rolSinContenidoId', pm.response.json().id);"),
    }),
    peticion('usuario con ese rol', 'POST', '/api/admin/usuarios', {
      previo: "pm.collectionVariables.set('passwordSinContenido', 'Nw-' + pm.variables.replaceIn('{{$guid}}').replace(/-/g, '').slice(0, 20) + '-9aZ!');\n"
        + "pm.collectionVariables.set('correoSinContenido', 'sincontenido-' + Date.now() + '@' + pm.variables.get('dominio'));",
      cuerpo: { correo: '{{correoSinContenido}}', nombre: 'Sin contenido (semilla)', password: '{{passwordSinContenido}}', rolIds: ['{{rolSinContenidoId}}'] },
      prueba: ESTADO(201),
    }),
    ...activarUsuario('usuario sin contenido', 'correoSinContenido', 'passwordSinContenido', 'accessTokenSinContenido'),
    peticion('perfil del usuario sin contenido (deja constancia de sus permisos)', 'GET', '/api/auth/me', {
      token: '{{accessTokenSinContenido}}',
      prueba: ESTADO(200, "const j = pm.response.json(); pm.test('[semilla] permisos efectivos del usuario sin contenido: ' + JSON.stringify(j.permisos || j.roles || null), () => pm.expect(true).to.eql(true));"),
    }),
    peticion('segundo administrador APROBADOR (otra persona de la misma organizacion)', 'POST', '/api/admin/usuarios', {
      previo: "pm.collectionVariables.set('passwordAprobador', 'Nw-' + pm.variables.replaceIn('{{$guid}}').replace(/-/g, '').slice(0, 20) + '-9aZ!'); pm.collectionVariables.set('correoAprobador', 'aprobador-' + Date.now() + '@' + pm.variables.get('dominio'));",
      cuerpo: { correo: '{{correoAprobador}}', nombre: 'Aprobador (semilla)', password: '{{passwordAprobador}}', rolIds: ['{{rolAdminId}}'] },
      prueba: ESTADO(201),
    }),
    ...activarUsuario('aprobador', 'correoAprobador', 'passwordAprobador', 'accessTokenAprobador'),
  ]);

  // ---- 8j: fuente API PUSH activa (el contrato de 8j la exige activa)
  anteponer('8j.', [
    peticion('crear fuente API PUSH', 'POST', '/api/integraciones/fuentes', {
      cuerpo: { tipo: 'API', clave: 'api-semilla-{{$timestamp}}', nombre: 'API semilla Newman', modo: 'PUSH', configuracion: { version: '1' }, referenciaSecreto: 'newman/api-semilla' },
      prueba: ESTADO(201, "pm.collectionVariables.set('fuenteApiId', pm.response.json().id);"),
    }),
    peticion('activar fuente API', 'POST', '/api/integraciones/fuentes/{{fuenteApiId}}/activar', { prueba: ESTADO(200) }),
  ]);

  // ---- Agentes Wazuh: con endpoint la fuente tiene INSTANCIA y exige que el operador (SUPERADMIN) asigne el agente a la organizacion (409 AGENTE_NO_ASIGNADO, cubierto por AgentesIT).
  // Sin endpoint no hay instancia y AgenteService permite registrar: se siembra una fuente WAZUH PULL sin endpoint para recorrer solicitud, aprobacion, rechazo y revocacion.
  anteponer('Agentes Wazuh', [
    peticion('conservar la fuente WAZUH con endpoint de 8h (para la prueba de la asignacion)', 'GET', '/api/auth/me', { prueba: ESTADO(200, "pm.collectionVariables.set('fuenteWazuhConEndpointId', pm.collectionVariables.get('fuenteId'));") }),
    peticion('crear fuente WAZUH sin endpoint (sin instancia)', 'POST', '/api/integraciones/fuentes', {
      cuerpo: { tipo: 'WAZUH', clave: 'wazuh-agentes-{{$timestamp}}', nombre: 'Wazuh agentes (semilla Newman)', modo: 'PULL', configuracion: { indice: 'wazuh-alerts-*' }, referenciaSecreto: 'newman/wazuh-semilla', intervaloSegundos: 300 },
      prueba: ESTADO(201, "pm.collectionVariables.set('fuenteId', pm.response.json().id);"),
    }),
  ]);
  // «Aprobar agente no asignado por el operador» necesita un agente de una fuente CON instancia (endpoint): se solicita uno sin id tecnico (permitido) en la fuente de 8h y esa peticion lo usa.
  {
    const fa = carpeta('Agentes Wazuh');
    const k = fa.item.findIndex((r) => /^Aprobar agente no asignado/.test(r.name));
    if (k < 0) throw new Error('Agentes sin «Aprobar agente no asignado»');
    const sem = peticion('agente sin id tecnico en la fuente con endpoint', 'POST', '/api/integraciones/agentes-wazuh', { cuerpo: { fuenteId: '{{fuenteWazuhConEndpointId}}', nombreEquipo: 'PC-LAB-GUARDA' }, prueba: ESTADO(201, "pm.collectionVariables.set('agenteIdGuarda', pm.response.json().id);") });
    sem.protocolProfileBehavior = perfil;
    fa.item.splice(k, 0, sem);
    const r = fa.item[k + 1];
    const q = r.request;
    if (typeof q.url === 'string') q.url = q.url.replace('{{agenteId}}', '{{agenteIdGuarda}}');
    else { q.url.raw = q.url.raw.replace('{{agenteId}}', '{{agenteIdGuarda}}'); q.url.path = (q.url.path || []).map((p) => (p === '{{agenteId}}' ? '{{agenteIdGuarda}}' : p)); }
  }

  // ---- 8s: claveApiColector debe ser la clave INGESTA de la fuente CORREO; hay dos ordenes reales para cancelar y reconciliar; y «OTRA sesion» aprobadora es otra persona de la MISMA
  // organizacion (accessTokenB es de la organizacion B y por diseno recibe 404).
  const retenido = (asunto, variable) => "{ const ret = (pm.response.json() || []).find((x) => x.asunto === '" + asunto + "'); pm.test('[semilla] retenido " + asunto + " listado', () => pm.expect(ret).to.be.ok); if (ret) pm.collectionVariables.set('" + variable + "', ret.senalId); }";
  anteponer('8s.', [
    peticion('usar la clave INGESTA de la fuente CORREO y una cola valida', 'GET', '/api/auth/me', {
      prueba: ESTADO(200, "pm.collectionVariables.set('claveApiColector', pm.collectionVariables.get('claveCorreoIngesta')); pm.collectionVariables.set('evaluacionCola', 'NWM00000000000000001');\n"
        + "pm.test('[semilla] clave de la fuente CORREO disponible', () => pm.expect(pm.collectionVariables.get('claveApiColector')).to.match(/^isc_/));"),
    }),
    peticion('localizar los retenidos sembrados', 'GET', '/api/correo/retenidos', { prueba: ESTADO(200, retenido('Retenido para cancelar', 'senalParaCancelarId') + '\n' + retenido('Retenido para reconciliar', 'senalParaReconciliarId') + '\n' + retenido('Mensaje sintetico retenido', 'senalParaSolicitarId')) }),
    // S100: delegar=true fuerza el flujo DOBLE (otra persona aprueba) aunque quien pide tenga CORREO_LIBERAR_DIRECTO (D-F8-PERM-04: con ese permiso la orden nace APROBADA/DIRECTA y 'aprobar' daria 409 ORDEN_NO_PENDIENTE)
    peticion('solicitar liberacion del retenido a cancelar', 'POST', '/api/correo/senales/{{senalParaCancelarId}}/liberar', { cuerpo: { motivo: 'Orden sembrada para probar la cancelacion', delegar: true }, prueba: ESTADO(201, "pm.collectionVariables.set('ordenCorreoCancelarId', pm.response.json().id);") }),
    peticion('solicitar liberacion del retenido a reconciliar', 'POST', '/api/correo/senales/{{senalParaReconciliarId}}/liberar', { cuerpo: { motivo: 'Orden sembrada para probar la reconciliacion', delegar: true }, prueba: ESTADO(201, "pm.collectionVariables.set('ordenCorreoReconciliarId', pm.response.json().id);") }),
    peticion('aprobar esa orden con OTRA persona (aprobador)', 'POST', '/api/correo/ordenes/{{ordenCorreoReconciliarId}}/aprobar', { token: '{{accessTokenAprobador}}', prueba: ESTADO(200) }),
    peticion('el gateway toma la orden aprobada (queda EN_PROCESO, sin resultado)', 'GET', '/api/ingesta/correo/ordenes', {
      token: null, cabeceras: { 'X-Incidesec-Api-Key': '{{claveApiOrdenes}}' },
      prueba: ESTADO(200, "pm.test('[semilla] la orden a reconciliar fue tomada', () => pm.expect(pm.response.text()).to.include(pm.collectionVariables.get('ordenCorreoReconciliarId')));"),
    }),
  ]);
  for (const r of carpeta('8s.').item) if (/^Aprobar liberacion con OTRA sesion/.test(r.name) && r.request.auth && r.request.auth.bearer) r.request.auth.bearer[0].value = '{{accessTokenAprobador}}';
  // S100: «Solicitar liberacion» de la coleccion tomaba el PRIMER retenido de la lista (senalCorreoId = [0]), que coincide con 'Retenido para reconciliar' ya usado por la semilla (ORDEN_EN_CURSO: ordenCorreoId
  // quedaba vacio y encadenaba las pruebas de aprobar/resultado). Usa el retenido sembrado y LIBRE 'Mensaje sintetico retenido' (senalParaSolicitarId); no se cambia ninguna asercion.
  for (const r of carpeta('8s.').item) if (/^Solicitar liberacion \(201/.test(r.name)) {
    const q = r.request;
    if (typeof q.url === 'string') q.url = q.url.replace('{{senalCorreoId}}', '{{senalParaSolicitarId}}');
    else { q.url.raw = q.url.raw.replace('{{senalCorreoId}}', '{{senalParaSolicitarId}}'); q.url.path = (q.url.path || []).map((x) => (x === '{{senalCorreoId}}' ? '{{senalParaSolicitarId}}' : x)); }
  }

  // ---- 8k: sin modelo VALIDADO de incidentes la clasificacion responde 503 MODELO_NO_DISPONIBLE y no hay sugerenciaId. La peticion que modifica ESA clasificacion se OMITE
  // (queda como omitida en el informe; no se inventa ningun id ni se elimina su asercion). Cubre la limitacion declarada: no hay clasificador de incidentes validado.
  const f8k = carpeta('8k.');
  for (const r of f8k.item) if (/^Modificar la clasificacion/.test(r.name)) r.event = [{ listen: 'prerequest', script: { type: 'text/javascript', exec: ["if (!pm.collectionVariables.get('sugerenciaId')) { pm.execution.skipRequest(); }"] } }, ...(r.event || [])];

  // ---- 8e: dos sesiones frescas del usuario nuevo. La carpeta 3 lo desactiva (revoca su sesion) y las peticiones de politica de 8e tambien cierran sesiones: se crean justo antes del cambio de
  // contrasena. La primera es la «anterior» que ese cambio debe revocar; la segunda es la actual.
  const loginNuevo = (nombre, variable) => peticion(nombre, 'POST', '/api/auth/login', {
    token: null, cabeceras: { 'X-Incidesec-Token-Mode': 'body' },
    cuerpo: { dominio: '{{dominio}}', correo: '{{usuarioNuevoCorreo}}', password: '{{usuarioNuevoPassword}}' },
    prueba: ESTADO(200, "pm.collectionVariables.set('" + variable + "', pm.response.json().accessToken);"),
  });
  {
    const f8e = carpeta('8e.');
    const k = f8e.item.findIndex((r) => /^Cambio de contrasena sin token/.test(r.name));
    if (k < 0) throw new Error('8e sin «Cambio de contrasena sin token»');
    const sem = [loginNuevo('sesion anterior del usuario nuevo', 'accessTokenNuevoAnterior'), loginNuevo('sesion actual del usuario nuevo', 'accessTokenNuevo')];
    sem.forEach((x) => { x.protocolProfileBehavior = perfil; });
    f8e.item.splice(k, 0, ...sem);
  }

  // ---- 8g: otro administrador de la misma organizacion
  anteponer('8g.', [
    peticion('segundo administrador (rol ADMIN)', 'POST', '/api/admin/usuarios', {
      previo: "pm.collectionVariables.set('passwordAdmin2', 'Nw-' + pm.variables.replaceIn('{{$guid}}').replace(/-/g, '').slice(0, 20) + '-9aZ!');",
      cuerpo: { correo: 'admin2-{{$timestamp}}@{{dominio}}', nombre: 'Segundo administrador (semilla)', password: '{{passwordAdmin2}}', rolIds: ['{{rolAdminId}}'] },
      prueba: ESTADO(201, "pm.collectionVariables.set('usuarioAdminId', pm.response.json().id);"),
    }),
  ]);

  // ---- 8p: credencial de servicio SINTETICA (usuario y secreto aleatorios; se cifran con una clave maestra aleatoria solo en memoria de la prueba y se destruyen con la base desechable)
  anteponer('8p.', [
    peticion('datos sinteticos de la credencial de servicio', 'GET', '/api/auth/me', {
      // 8p exige una fuente WAZUH CON endpoint (FUENTE_SIN_DESTINO si no): se vuelve a la fuente de 8h, que Agentes sustituyo por una sin endpoint
      prueba: ESTADO(200, "pm.collectionVariables.set('fuenteId', pm.collectionVariables.get('fuenteWazuhConEndpointId')); pm.collectionVariables.set('credUsuario', 'newman-lector'); pm.collectionVariables.set('credSecreto', 'Nw-' + pm.variables.replaceIn('{{$guid}}').replace(/-/g, '') );"),
    }),
  ]);

  // ---- Cookies: la copia de Newman desactiva la jarra de cookies en cada peticion (postman-runtime no hereda protocolProfileBehavior); estas carpetas existen precisamente para probar la cookie.
  for (const pref of ['Sesion por cookie', '8m.']) {
    const f = carpeta(pref);
    if (f) for (const r of f.item) if (r.request) r.protocolProfileBehavior = { disableCookies: false };
  }

  // ---- Plano de plataforma (SUPERADMIN): exige activacion con TOTP, un codigo distinto por inicio de sesion y el enlace del correo de invitacion (Mailpit). No se simula: si la prueba no lo habilita
  // (variable plataformaHabilitada), esas peticiones se OMITEN y el informe las cuenta como omitidas. Su cobertura real es Playwright plataforma (5/5) y PlataformaIT.
  const omitirSinPlataforma = "if (pm.collectionVariables.get('plataformaHabilitada') !== 'true') { pm.execution.skipRequest(); }";
  const omitir = (r) => { r.event = [{ listen: 'prerequest', script: { type: 'text/javascript', exec: [omitirSinPlataforma] } }, ...(r.event || [])]; };
  for (const r of carpeta('8m.').item) omitir(r);
  for (const r of carpeta('8p.').item) { const u = typeof r.request.url === 'string' ? r.request.url : r.request.url.raw; if (/\/api\/plataforma\//.test(u)) omitir(r); }
};
