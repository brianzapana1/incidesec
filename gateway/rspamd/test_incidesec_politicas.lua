--[[
Prueba de escritorio del modulo incidesec_politicas.lua SIN Rspamd: sustituye rspamd_logger, ucl, rspamd_cryptobox_hash, rspamd_config y la
tarea por dobles. Prueba la LOGICA del modulo (carga, validacion, precedencia, condiciones, acciones, errores); NO prueba la integracion
con Rspamd, el postfiltro real ni Postfix (eso es SMTP-06).

Uso (Ubuntu; no corre en el equipo de desarrollo Windows, sin interprete Lua):
  sudo apt install lua5.4        # o luajit
  lua5.4 gateway/rspamd/test_incidesec_politicas.lua
Sale con codigo 0 si todo pasa, 1 si algo falla. No lee ni escribe nada de /var/lib ni de /etc.
ESTADO: ESCRITA el 2026-11-16, NO EJECUTADA (ningun interprete Lua disponible donde se escribio).
]]

local dir = (arg and arg[0] or ""):match("^(.*)[/\\]") or "."
local fallos, total = 0, 0
local logs = {}

local function registro(nivel)
  return function(_, fmt, ...) logs[#logs + 1] = nivel .. ": " .. string.format(fmt, ...) end
end
package.preload["rspamd_logger"] = function() return { errx = registro("err"), warnx = registro("warn"), infox = registro("info") } end

local objeto_actual
package.preload["ucl"] = function()
  return { parser = function()
    return {
      parse_string = function(_, texto) if texto == "ROTO" then return false, "sintaxis" end return true end,
      get_object = function() return objeto_actual end,
    }
  end }
end
package.preload["rspamd_cryptobox_hash"] = function()
  return { create_specific = function(_, datos) return { hex = function() return "sha:" .. datos end } end }
end

local registrado
rspamd_config = { register_symbol = function(_, def) registrado = def end }

local function esperar(cond, nombre)
  total = total + 1
  if not cond then
    fallos = fallos + 1
    print("FALLA: " .. nombre)
  end
end

--- Carga el modulo con un archivo de politicas; devuelve el callback registrado (o nil) y si la carga lanzo error.
local function cargar_modulo(politicas, texto)
  logs, registrado = {}, nil
  local ruta = os.tmpname()
  local f = io.open(ruta, "w")
  f:write(texto or "{}")
  f:close()
  _G.INCIDESEC_RUTA_POLITICAS = ruta
  objeto_actual = { politicas = politicas }
  local ok = pcall(dofile, dir .. "/incidesec_politicas.lua")
  os.remove(ruta)
  return registrado and registrado.callback, ok
end

local function tarea(o)
  o = o or {}
  local t = { resultados = {} }
  function t:has_symbol(s) return (o.simbolos or {})[s] == true end
  function t:get_metric_score() return { o.score or 0, 15 } end
  function t:get_recipients() return o.rcpt or {} end
  function t:get_from() return o.from and { o.from } or nil end
  function t:get_parts() return o.partes or {} end
  function t:insert_result(nombre, puntos, opcion) self.resultados[#self.resultados + 1] = { nombre, puntos, opcion } end
  function t:set_pre_result(tabla)
    if o.falla_pre and (o.falla_pre == true or o.falla_pre == tabla.action) then error("unknown action " .. tabla.action) end
    self.pre = tabla
  end
  return t
end

local function pol(codigo, prioridad, accion, condiciones, extra)
  local c = { codigo = codigo, prioridad = prioridad, accion = accion, activa = true, version = 1, politicaId = codigo,
    condiciones = condiciones or { simbolos = { "GTUBE" } } }
  for k, v in pairs(extra or {}) do c[k] = v end
  return { hash = "h", config = c }
end

local function hay_log(parte)
  for _, l in ipairs(logs) do if string.find(l, parte, 1, true) then return true end end
  return false
end

-- 1. sin archivo: ninguna politica, sin error y sin ruido
do
  logs, registrado = {}, nil
  _G.INCIDESEC_RUTA_POLITICAS = os.tmpname() .. ".no-existe"
  objeto_actual = { politicas = {} }
  local ok = pcall(dofile, dir .. "/incidesec_politicas.lua")
  esperar(ok, "sin archivo: la carga no debe fallar")
  esperar(hay_log("0 politicas cargadas"), "sin archivo: informa 0 politicas")
  esperar(not hay_log("err:"), "sin archivo: no es un error")
end

-- 2. archivo ilegible: error ruidoso (la recarga debe fallar, no aplicar a medias)
do
  local _, ok = cargar_modulo({}, "ROTO")
  esperar(not ok, "archivo ilegible: la carga debe lanzar error")
  esperar(hay_log("err: incidesec: archivo de politicas ilegible"), "archivo ilegible: queda en el registro")
end

-- 3. validacion: solo la politica valida se carga; las activas invalidas se avisan; las inactivas no
do
  local sinprioridad = pol("B-sin-prioridad", 1, "RETENER", nil, { prioridad = false })
  sinprioridad.config.prioridad = nil
  local cb = cargar_modulo({
    a = pol("A-valida", 5, "RETENER"),
    b = sinprioridad,
    c = pol("C-accion", 1, "ABRIR"),
    d = pol("D-inactiva", 1, "RETENER", nil, { activa = false }),
    e = pol("E-version", 1, "RETENER", nil, { version = 1.5 }),
    f = pol("F-sin-condiciones", 1, "RETENER", false, { condiciones = "x" }),
  })
  esperar(cb ~= nil, "validacion: el modulo se registra")
  esperar(hay_log("1 politicas cargadas: A-valida:1"), "validacion: solo A-valida, con su version")
  local avisos = 0
  for _, l in ipairs(logs) do if l:find("^warn:") then avisos = avisos + 1 end end
  esperar(avisos == 4, "validacion: 4 activas invalidas avisadas (B, C, E, F) y la inactiva no, vistas=" .. avisos)
end

-- 4. precedencia: menor prioridad numerica primero; empate por codigo; la primera que coincide manda
do
  local cb = cargar_modulo({
    x = pol("Z-retener", 2, "RETENER"),
    y = pol("B-diferir", 1, "DIFERIR"),
    z = pol("A-rechazar", 1, "RECHAZAR"),
  })
  local t = tarea({ simbolos = { GTUBE = true } })
  cb(t)
  esperar(t.pre and t.pre.action == "reject", "precedencia: A-rechazar (prioridad 1, codigo menor) gana")
  esperar(t.resultados[1] and t.resultados[1][3] == "A-rechazar:1", "precedencia: simbolo INCIDESEC_POLITICA con codigo:version")
end

-- 5. RETENER: quarantine con message nil y modulo incidesec
do
  local cb = cargar_modulo({ a = pol("RET", 1, "RETENER") })
  local t = tarea({ simbolos = { GTUBE = true } })
  cb(t)
  esperar(t.pre and t.pre.action == "quarantine", "RETENER: accion quarantine")
  esperar(t.pre and t.pre.message == nil, "RETENER: message debe ser nil (requisito de Rspamd para quarantine)")
  esperar(t.pre and t.pre.module == "incidesec", "RETENER: module incidesec")
end

-- 6. otras acciones llevan mensaje; ENTREGAR y ADVERTIR usan las acciones documentadas
do
  local mapa = { ENTREGAR = "no action", ADVERTIR = "add header", RECHAZAR = "reject", DIFERIR = "soft reject" }
  for accion, esperada in pairs(mapa) do
    local cb = cargar_modulo({ a = pol("P-" .. accion, 1, accion) })
    local t = tarea({ simbolos = { GTUBE = true } })
    cb(t)
    esperar(t.pre and t.pre.action == esperada, accion .. " -> " .. esperada)
    esperar(t.pre and type(t.pre.message) == "string", accion .. ": lleva mensaje")
  end
end

-- 7. condiciones: Y entre claves, O dentro de una lista; remitente por direccion y por dominio; varios destinatarios
do
  local cb = cargar_modulo({ a = pol("COND", 1, "RETENER", {
    remitentes = { "hold-test@lab.invalid" }, dominiosDestino = { "ventas.lab.invalid" } }) })
  local ok = tarea({ from = { addr = "Hold-Test@Lab.Invalid", domain = "Lab.Invalid" },
    rcpt = { { domain = "otro.lab.invalid" }, { domain = "Ventas.Lab.Invalid" } } })
  cb(ok)
  esperar(ok.pre ~= nil, "condiciones: coincide por remitente (sin distinguir mayusculas) y por cualquiera de los destinatarios")
  local sin_dest = tarea({ from = { addr = "hold-test@lab.invalid", domain = "lab.invalid" }, rcpt = { { domain = "otro.lab.invalid" } } })
  cb(sin_dest)
  esperar(sin_dest.pre == nil, "condiciones: Y entre claves (falta el destinatario)")
  local otro = tarea({ from = { addr = "x@lab.invalid", domain = "lab.invalid" }, rcpt = { { domain = "ventas.lab.invalid" } } })
  cb(otro)
  esperar(otro.pre == nil, "condiciones: remitente distinto no coincide")

  local cb2 = cargar_modulo({ a = pol("DOM", 1, "RETENER", { remitentes = { "@lab.invalid" } }) })
  local t2 = tarea({ from = { addr = "cualquiera@lab.invalid", domain = "lab.invalid" } })
  cb2(t2)
  esperar(t2.pre ~= nil, "condiciones: remitente por dominio (@dominio)")

  local cb3 = cargar_modulo({ a = pol("PUNT", 1, "RETENER", { puntuacionMinima = 10 }) })
  local bajo, alto = tarea({ score = 3 }), tarea({ score = 12 })
  cb3(bajo)
  cb3(alto)
  esperar(bajo.pre == nil and alto.pre ~= nil, "condiciones: puntuacionMinima")

  local cb4 = cargar_modulo({ a = pol("SPF", 1, "RETENER", { spf = { "FAIL", "SOFTFAIL" } }) })
  local t4, t5 = tarea({ simbolos = { R_SPF_SOFTFAIL = true } }), tarea({ simbolos = { R_SPF_ALLOW = true } })
  cb4(t4)
  cb4(t5)
  esperar(t4.pre ~= nil and t5.pre == nil, "condiciones: spf (lista O)")

  local cb5 = cargar_modulo({ a = pol("ADJ", 1, "RETENER", { adjuntosSha256 = { "sha:contenido" } }) })
  local adjunto = { is_attachment = function() return true end, get_content = function() return "contenido" end }
  local t6 = tarea({ partes = { adjunto } })
  cb5(t6)
  esperar(t6.pre ~= nil, "condiciones: adjunto por SHA-256")
end

-- 8. una politica que falla al evaluarse no impide las siguientes (fallo abierto SOLO para esa politica) y queda en el registro
do
  local mala = pol("MALA", 1, "RETENER", { simbolos = 5 }) -- simbolos debia ser lista: ipairs(5) lanza error
  local cb = cargar_modulo({ m = mala, b = pol("BUENA", 2, "DIFERIR") })
  local t = tarea({ simbolos = { GTUBE = true } })
  cb(t)
  esperar(t.pre and t.pre.action == "soft reject", "errores: la politica siguiente se aplica")
  esperar(hay_log("err: incidesec: error evaluando MALA:1"), "errores: el fallo queda en el registro")
end

-- 9. la version se informa como entero aunque llegue como numero decimal entero
do
  local cb = cargar_modulo({ a = pol("VER", 1, "RETENER", nil, { version = 3.0 }) })
  local t = tarea({ simbolos = { GTUBE = true } })
  cb(t)
  esperar(t.resultados[1] and t.resultados[1][3] == "VER:3", "version: se informa 3, no 3.0")
end

-- 10. sin politicas el callback no hace nada
do
  local cb = cargar_modulo({})
  local t = tarea({ simbolos = { GTUBE = true } })
  cb(t)
  esperar(t.pre == nil and #t.resultados == 0, "sin politicas: el correo sigue su curso")
end

-- 11. SMTP-06A: set_pre_result lanza "unknown action quarantine": el fallo no escapa, queda en registro y simbolo, no hay accion efectiva
do
  local cb = cargar_modulo({ a = pol("RET", 1, "RETENER", { remitentes = { "hold-test@lab.invalid" } }) })
  local t = tarea({ falla_pre = true, from = { addr = "hold-test@lab.invalid", domain = "lab.invalid" } })
  local ok = pcall(cb, t)
  esperar(ok, "fallo de set_pre_result: el callback no lanza")
  esperar(t.pre == nil, "fallo de set_pre_result: no hay accion efectiva")
  esperar(hay_log("err: incidesec: no se pudo aplicar quarantine en RET:1: "), "fallo de set_pre_result: queda en el registro")
  esperar(t.resultados[1] and t.resultados[1][3] == "RET:1" and t.resultados[1][4] == "FALLO_APLICAR", "fallo: el simbolo dice FALLO_APLICAR")
  local bien = tarea({ from = { addr = "hold-test@lab.invalid", domain = "lab.invalid" } })
  cb(bien)
  esperar(bien.resultados[1][4] == "ACCION_SOLICITADA" and bien.pre.action == "quarantine", "exito: ACCION_SOLICITADA y quarantine")
  local no = tarea({ from = { addr = "otro@lab.invalid", domain = "lab.invalid" } })
  cb(no)
  esperar(no.pre == nil and #no.resultados == 0, "remitente no coincidente: sin simbolo ni accion")
end

-- 12. alternativa de cierre seguro (apagada por defecto): RETENER fallido -> soft reject solo si se activa
do
  _G.INCIDESEC_FALLO_RETENER_DIFIERE = true
  local cb = cargar_modulo({ a = pol("RET", 1, "RETENER"), })
  _G.INCIDESEC_FALLO_RETENER_DIFIERE = nil
  local t = tarea({ falla_pre = "quarantine", simbolos = { GTUBE = true } })
  cb(t)
  esperar(t.pre and t.pre.action == "soft reject" and t.resultados[1][4] == "FALLO_APLICAR_DIFERIDO", "cierre seguro activo: soft reject")
  local t2 = tarea({ falla_pre = true, simbolos = { GTUBE = true } })
  cb(t2)
  esperar(t2.pre == nil and t2.resultados[1][4] == "FALLO_APLICAR", "cierre seguro activo pero tambien falla soft reject: FALLO_APLICAR")
  local cb0 = cargar_modulo({ a = pol("RET", 1, "RETENER") })
  local t3 = tarea({ falla_pre = "quarantine", simbolos = { GTUBE = true } })
  cb0(t3)
  esperar(t3.pre == nil, "por defecto el cierre seguro esta apagado")
end

-- 13. varios destinatarios: la accion es por MENSAJE (basta que uno coincida) y la primera politica por prioridad manda
do
  local cb = cargar_modulo({ a = pol("DEST", 1, "RETENER", { dominiosDestino = { "ventas.lab.invalid" } }) })
  local t = tarea({ rcpt = { { domain = "rrhh.lab.invalid" }, { domain = "ventas.lab.invalid" } } })
  cb(t)
  esperar(t.pre and t.pre.action == "quarantine", "varios destinatarios: uno coincide, se retiene el mensaje completo")
end

print(string.format("%d comprobaciones, %d fallos", total, fallos))
os.exit(fallos == 0 and 0 or 1)
