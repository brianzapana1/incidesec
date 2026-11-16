--[[
IncideSec: aplica en Rspamd las politicas de correo publicadas desde IncideSec (D-GW-05).

Lee el archivo que escribe el adaptador (`incidesec_adaptador.py politicas`) al cargar la configuracion: cada publicacion termina en
`rspamadm configtest` y `systemctl reload rspamd`. Evalua las politicas al final del analisis (postfiltro, ya con puntuacion y simbolos),
en orden de prioridad; la primera que coincide fija la accion y deja el simbolo INCIDESEC_POLITICA con "codigo:version", que
metadata_exporter envia a IncideSec (politica aplicada y su version).

Semantica: todas las condiciones presentes deben cumplirse (Y); dentro de una lista basta un valor (O).

ESTADO: NO PROBADO. No habia Lua ni Rspamd en el equipo de desarrollo. [VERIFICAR] en el laboratorio, con rspamd 4.3:
  - que este archivo se cargue desde /etc/rspamd/lua.local.d/ (si no, `dofile` desde /etc/rspamd/rspamd.local.lua);
  - que `task:set_pre_result` en un postfiltro fije la accion (mismo mecanismo que el modulo force_actions);
  - que la accion "quarantine" llegue a Postfix por milter como cuarentena (cola hold, registro "milter-hold");
  - los nombres de los simbolos de SPF/DKIM/DMARC (son los mismos que traduce el adaptador).
]]

local rspamd_logger = require "rspamd_logger"
local ucl = require "ucl"
local cryptobox_hash = require "rspamd_cryptobox_hash"

local RUTA = "/var/lib/incidesec-adaptador/politicas.json"
local ACCION = { ENTREGAR = "no action", ADVERTIR = "add header", RETENER = "quarantine", RECHAZAR = "reject", DIFERIR = "soft reject" }
-- listas ordenadas (no tablas hash): si hay varios simbolos del mismo tipo, el resultado es siempre el primero de la lista
local SPF = { { "R_SPF_ALLOW", "PASS" }, { "R_SPF_FAIL", "FAIL" }, { "R_SPF_SOFTFAIL", "SOFTFAIL" }, { "R_SPF_NEUTRAL", "NEUTRAL" },
  { "R_SPF_NA", "NONE" }, { "R_SPF_DNSFAIL", "TEMPERROR" }, { "R_SPF_PERMFAIL", "PERMERROR" } }
local DKIM = { { "R_DKIM_ALLOW", "PASS" }, { "R_DKIM_REJECT", "FAIL" }, { "R_DKIM_NA", "NONE" }, { "R_DKIM_TEMPFAIL", "TEMPERROR" },
  { "R_DKIM_PERMFAIL", "PERMERROR" } }
local DMARC = { { "DMARC_POLICY_ALLOW", "PASS" }, { "DMARC_POLICY_REJECT", "FAIL" }, { "DMARC_POLICY_QUARANTINE", "FAIL" },
  { "DMARC_POLICY_SOFTFAIL", "FAIL" }, { "DMARC_NA", "NONE" }, { "DMARC_DNSFAIL", "TEMPERROR" }, { "DMARC_BAD_POLICY", "PERMERROR" } }

local function cargar()
  local f = io.open(RUTA, "r")
  if not f then return {} end -- sin archivo: ninguna politica de la organizacion (el analisis normal de Rspamd sigue)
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
  for _, p in pairs(parser:get_object().politicas or {}) do
    if p.config and p.config.activa and ACCION[p.config.accion] then table.insert(lista, p.config) end
  end
  table.sort(lista, function(a, b)
    if a.prioridad == b.prioridad then return a.codigo < b.codigo end
    return a.prioridad < b.prioridad
  end)
  return lista
end

local POLITICAS = cargar()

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
  if c.puntuacionMinima and (task:get_metric_score("default") or { 0 })[1] < tonumber(c.puntuacionMinima) then return false end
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
    local from = (task:get_from("smtp") or {})[1]
    local addr = from and from.addr and string.lower(from.addr) or nil
    local dominio = from and from.domain and ("@" .. string.lower(from.domain)) or nil
    if not (contiene(c.remitentes, addr) or contiene(c.remitentes, dominio)) then return false end
  end
  if c.adjuntosSha256 then
    local alguno = false
    for _, part in ipairs(task:get_parts() or {}) do
      if part:is_attachment() then
        local h = cryptobox_hash.create_specific("sha256", part:get_content()):hex()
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
      if cumple(task, p.condiciones or {}) then
        task:insert_result("INCIDESEC_POLITICA", 0.0, p.codigo .. ":" .. tostring(p.version))
        task:set_pre_result(ACCION[p.accion], "IncideSec: politica " .. p.codigo, "incidesec")
        return
      end
    end
  end,
})
