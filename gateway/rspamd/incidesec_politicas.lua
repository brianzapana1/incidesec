--[[
IncideSec: aplica en Rspamd las politicas de correo publicadas desde IncideSec (D-GW-05).

Lee el archivo que escribe el adaptador (`incidesec_adaptador.py politicas`) al cargar la configuracion: cada publicacion termina en
`rspamadm configtest` y `systemctl reload rspamd`. Evalua las politicas al final del analisis (postfiltro, ya con puntuacion y simbolos),
en orden de prioridad; la primera que coincide fija la accion y deja el simbolo INCIDESEC_POLITICA con "codigo:version", que
metadata_exporter envia a IncideSec (politica aplicada y su version).

Semantica: todas las condiciones presentes deben cumplirse (Y); dentro de una lista basta un valor (O).

ESTADO: NO PROBADO en Rspamd (sin Lua ni Rspamd en el equipo de desarrollo). Contrastado el 2026-11-16 con docs.rspamd.com:
  CONFIRMADO: register_symbol con type='postfilter'; insert_result; has_symbol; get_recipients('smtp'); get_parts; is_attachment;
    rspamd_cryptobox_hash.create_specific('sha256', ...):hex(); ucl.parser():parse_string/get_object; acciones "no action", "add header",
    "soft reject", "reject" y "quarantine" ("depending on the MTA, it can be done via HOLD. Note: the message parameter must be nil").
  NO DOCUMENTADO, [VERIFICAR] en la VM con rspamd 4.3.0:
  - carga automatica de /etc/rspamd/lua.local.d/ (la documentacion no la afirma): al cargar se escribe "incidesec: N politicas cargadas" en el
    registro de Rspamd; si no aparece, incluir el archivo con dofile desde /etc/rspamd/rspamd.local.lua;
  - que set_pre_result fije la accion desde un postfiltro: la documentacion lo describe "para prefiltros" y no lo prohibe en postfiltros; el
    plugin oficial force_actions.lua (src/plugins/lua/force_actions.lua) lo llama con la forma de tabla desde simbolos postfilter (raction,
    honor, composites). El cuerpo de lua_task_set_pre_result en C NO se pudo leer (2026-11-16): sigue [VERIFICAR] en la VM;
  - que "quarantine" llegue a Postfix por milter como HOLD (registro "milter-hold" y `postqueue -j` con "queue_name": "hold");
  - get_from('smtp'): la referencia dice tabla unica y los ejemplos indexan [1] (se aceptan ambas formas).
]]

local rspamd_logger = require "rspamd_logger"
local ucl = require "ucl"
local cryptobox_hash = require "rspamd_cryptobox_hash"

-- la variable global solo la fija la prueba de escritorio (test_incidesec_politicas.lua); en Rspamd no existe y rige la ruta fija
local RUTA = rawget(_G, "INCIDESEC_RUTA_POLITICAS") or "/var/lib/incidesec-adaptador/politicas.json"
local ACCION = { ENTREGAR = "no action", ADVERTIR = "add header", RETENER = "quarantine", RECHAZAR = "reject", DIFERIR = "soft reject" }
-- listas ordenadas (no tablas hash): si hay varios simbolos del mismo tipo, el resultado es siempre el primero de la lista
local SPF = { { "R_SPF_ALLOW", "PASS" }, { "R_SPF_FAIL", "FAIL" }, { "R_SPF_SOFTFAIL", "SOFTFAIL" }, { "R_SPF_NEUTRAL", "NEUTRAL" },
  { "R_SPF_NA", "NONE" }, { "R_SPF_DNSFAIL", "TEMPERROR" }, { "R_SPF_PERMFAIL", "PERMERROR" } }
local DKIM = { { "R_DKIM_ALLOW", "PASS" }, { "R_DKIM_REJECT", "FAIL" }, { "R_DKIM_NA", "NONE" }, { "R_DKIM_TEMPFAIL", "TEMPERROR" },
  { "R_DKIM_PERMFAIL", "PERMERROR" } }
local DMARC = { { "DMARC_POLICY_ALLOW", "PASS" }, { "DMARC_POLICY_REJECT", "FAIL" }, { "DMARC_POLICY_QUARANTINE", "FAIL" },
  { "DMARC_POLICY_SOFTFAIL", "FAIL" }, { "DMARC_NA", "NONE" }, { "DMARC_DNSFAIL", "TEMPERROR" }, { "DMARC_BAD_POLICY", "PERMERROR" } }

-- version como entero legible: en LuaJIT tostring(1) es "1", pero en Lua 5.3+ tostring(1.0) es "1.0"
local function ver(p) return string.format("%d", p.version) end

-- una politica escrita a mano o corrupta no debe romper la carga ni la evaluacion de las demas (el adaptador ya valida el esquema antes de instalar)
local function valida(c)
  return type(c) == "table" and c.activa == true and type(c.accion) == "string" and ACCION[c.accion] ~= nil
    and type(c.codigo) == "string" and c.codigo ~= "" and type(c.prioridad) == "number"
    and type(c.version) == "number" and c.version % 1 == 0 and type(c.condiciones) == "table"
end

local function cargar()
  local f, ferr = io.open(RUTA, "r")
  if not f then
    -- archivo ausente = aun no hay politicas (normal; el analisis normal de Rspamd sigue). Cualquier otro motivo (permisos) se registra como error:
    -- sin lectura no hay politicas aplicadas y la linea "N politicas cargadas" lo mostrara al adaptador y a quien revise el registro
    if ferr and not string.find(ferr, "No such file", 1, true) then
      rspamd_logger.errx(rspamd_config, "incidesec: no se puede leer %s: %s", RUTA, ferr)
    end
    return {}
  end
  local texto = f:read("*a")
  f:close()
  local parser = ucl.parser()
  local ok, err = parser:parse_string(texto)
  if not ok then
    -- ruidoso a proposito: configtest o la recarga deben fallar para que el adaptador informe FALLIDO, no APLICADA [VERIFICAR]
    rspamd_logger.errx(rspamd_config, "incidesec: archivo de politicas ilegible: %s", err)
    error("incidesec: archivo de politicas ilegible")
  end
  local lista = {}
  local objeto = parser:get_object()
  local fuente = type(objeto) == "table" and type(objeto.politicas) == "table" and objeto.politicas or {}
  for _, p in pairs(fuente) do
    local c = type(p) == "table" and p.config or nil
    if valida(c) then
      table.insert(lista, c)
    elseif type(c) == "table" and c.activa == true then -- una politica inactiva no es un error; una activa e invalida si
      rspamd_logger.warnx(rspamd_config, "incidesec: politica activa omitida por invalida: %s", tostring(c.codigo))
    end
  end
  table.sort(lista, function(a, b)
    if a.prioridad == b.prioridad then return a.codigo < b.codigo end
    return a.prioridad < b.prioridad
  end)
  return lista
end

local POLITICAS = cargar()
-- Linea que el adaptador y la persona buscan en /var/log/rspamd/rspamd.log para comprobar QUE se cargo: cantidad y codigo:version de cada una
-- (versiones cargadas, para compararlas con la deseada y la confirmada).
do
  local partes = {}
  for _, p in ipairs(POLITICAS) do table.insert(partes, p.codigo .. ":" .. ver(p)) end
  rspamd_logger.infox(rspamd_config, "incidesec: %s politicas cargadas%s", #POLITICAS, #partes > 0 and (": " .. table.concat(partes, ",")) or "")
end

local function contiene(lista, valor)
  if valor == nil then return false end
  for _, v in ipairs(lista) do if v == valor then return true end end
  return false
end

local function resultado(task, tabla)
  for _, par in ipairs(tabla) do if task:has_symbol(par[1]) then return par[2] end end
  return nil
end

local function cumple(task, c)
  if c.puntuacionMinima then
    local s = task:get_metric_score("default") -- documentado como {score, requerido}: se acepta tabla o numero
    if type(s) == "table" then s = s[1] end
    if (tonumber(s) or 0) < tonumber(c.puntuacionMinima) then return false end
  end
  if c.spf and not contiene(c.spf, resultado(task, SPF)) then return false end
  if c.dkim and not contiene(c.dkim, resultado(task, DKIM)) then return false end
  if c.dmarc and not contiene(c.dmarc, resultado(task, DMARC)) then return false end
  if c.simbolos then
    local alguno = false
    for _, s in ipairs(c.simbolos) do if task:has_symbol(s) then alguno = true break end end
    if not alguno then return false end
  end
  if c.dominiosDestino then
    local alguno = false
    for _, r in ipairs(task:get_recipients("smtp") or {}) do
      if r.domain and contiene(c.dominiosDestino, string.lower(r.domain)) then alguno = true break end
    end
    if not alguno then return false end
  end
  if c.remitentes then
    local from = task:get_from("smtp")
    if from and from[1] then from = from[1] end
    local addr = from and from.addr and string.lower(from.addr) or nil
    local dominio = from and from.domain and ("@" .. string.lower(from.domain)) or nil
    if not (contiene(c.remitentes, addr) or contiene(c.remitentes, dominio)) then return false end
  end
  if c.adjuntosSha256 then
    local alguno = false
    for _, part in ipairs(task:get_parts() or {}) do
      if part:is_attachment() then
        local h = cryptobox_hash.create_specific("sha256", tostring(part:get_content())):hex() -- get_content devuelve rspamd_text
        if contiene(c.adjuntosSha256, h) then alguno = true break end
      end
    end
    if not alguno then return false end
  end
  return true
end

rspamd_config:register_symbol({
  name = "INCIDESEC_POLITICA",
  type = "postfilter",
  score = 0.0,
  callback = function(task)
    for _, p in ipairs(POLITICAS) do
      -- pcall: una condicion mal formada no debe impedir evaluar las demas politicas (fallo ABIERTO para esa politica: el correo sigue su curso
      -- normal; el error queda en el registro de Rspamd)
      local ok, coincide = pcall(cumple, task, p.condiciones)
      if not ok then
        rspamd_logger.errx(task, "incidesec: error evaluando %s:%s: %s", p.codigo, ver(p), tostring(coincide))
      elseif coincide then
        task:insert_result("INCIDESEC_POLITICA", 0.0, p.codigo .. ":" .. ver(p))
        -- "quarantine" exige message = nil (docs.rspamd.com, set_pre_result)
        local mensaje = "IncideSec: politica " .. p.codigo
        if p.accion == "RETENER" then mensaje = nil end -- (en Lua `c and nil or x` siempre da x)
        -- forma de tabla (Rspamd >= 2.6), la misma que usa force_actions.lua desde simbolos postfilter: una clave nil se omite
        task:set_pre_result({ action = ACCION[p.accion], message = mensaje, module = "incidesec" })
        return
      end
    end
  end,
})
