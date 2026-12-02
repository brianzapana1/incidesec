// Copia la coleccion para Newman SIN modificar la original: (1) postman-runtime no hereda protocolProfileBehavior de la coleccion (Postman si): se copia disableCookies a cada
// peticion que no lo declare; (2) las peticiones que suben archivo (logotipo y evidencias) reciben archivos sinteticos creados en la carpeta de la corrida.
// Uso: node newman-preparar-coleccion.js <coleccion.json> <salida.json> <carpeta_archivos>
const fs = require('fs'), path = require('path');
const [, , origen, destino, dir] = process.argv;
const c = JSON.parse(fs.readFileSync(origen, 'utf8'));
const h = c.protocolProfileBehavior || {};
const png = path.join(dir, 'logo-sintetico.png'), txt = path.join(dir, 'evidencia-sintetica.txt');
fs.writeFileSync(png, Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==', 'base64'));
fs.writeFileSync(txt, 'Evidencia sintetica de prueba de la coleccion (sin datos reales).\n');
(function w(a) {
  for (const i of a) {
    if (i.item) { w(i.item); continue; }
    if (!i.request) continue;
    if (!i.protocolProfileBehavior) i.protocolProfileBehavior = h;
    for (const p of (i.request.body && i.request.body.formdata) || []) if (p.type === 'file' && p.key === 'archivo') p.src = /logo/i.test(i.name) ? png : txt;
  }
})(c.item);
// (3) La carpeta Evidencias exige un incidente ABIERTO en {{incidenteId}}, pero el flujo de 8b lo deja cerrado: se antepone una copia de su primera peticion («Crear incidente»).
const f8b = c.item.find(i => i.name.startsWith('8b.')), fev = c.item.find(i => i.name.startsWith('Evidencias'));
const crear = f8b && f8b.item && f8b.item.find(i => /^Crear incidente/.test(i.name));
if (fev && crear) fev.item.unshift(JSON.parse(JSON.stringify({ ...crear, name: 'Crear incidente abierto para evidencias (copia de 8b, solo Newman)' })));
// (4) 8e y 8g CAMBIAN la contrasena del administrador y cierran sus sesiones, y «Sesion por cookie» inicia otra sesion del mismo usuario: las carpetas posteriores fallarian con 401 por ORDEN, no por defecto. Se mueven al final (antes de Logout).
const mover = c.item.filter(i => /^8[eg]\./.test(i.name) || i.name.startsWith('Sesion por cookie')); c.item = c.item.filter(i => !mover.includes(i));
const iLogout = c.item.findIndex(i => i.name.startsWith('9.')); c.item.splice(iLogout < 0 ? c.item.length : iLogout, 0, ...mover);
// (5) Semilla de precondiciones con PETICIONES REALES (8i, 8j, 8s, 8g): ver newman-semilla.js
require('./newman-semilla.js')(c, h);
fs.writeFileSync(destino, JSON.stringify(c));
