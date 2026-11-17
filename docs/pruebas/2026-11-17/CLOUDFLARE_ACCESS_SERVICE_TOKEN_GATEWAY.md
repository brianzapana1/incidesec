# Gateway de Azure → backend protegido por Cloudflare Access (Service Token), 2026-11-17

Estado: adaptador **IMPLEMENTADO y PROBADO automáticamente** (`AccesoCloudflareTest`, sintético). **NO VALIDADO** contra Cloudflare real: los pasos de §2 a §4 los hace el estudiante. Esto no elimina Access ni abre `/api/ingesta/*` a anónimos.

## 1. Qué cambió en el código

`gateway/adaptador/incidesec_adaptador.py`: función `cabeceras_acceso()`. Si el entorno tiene `INCIDESEC_CF_ACCESS_CLIENT_ID` e `INCIDESEC_CF_ACCESS_CLIENT_SECRET`, las tres funciones (`enviar`, `politicas`, `ordenes`) añaden `CF-Access-Client-Id` y `CF-Access-Client-Secret` a cada petición, **además** de `X-Incidesec-Api-Key`.

- Sin las dos variables: comportamiento anterior (compatible).
- Solo una variable, o valores con caracteres fuera de `A-Za-z0-9._-` (por ejemplo saltos de línea): el adaptador no arranca (código 2) y no imprime el secreto.
- El Service Token solo deja pasar por Cloudflare Access. La autenticación y los permisos siguen siendo la clave técnica de la fuente (una por función: INGESTA, POLITICAS, ORDENES). Con el token y sin clave, IncideSec responde 401; con la clave equivocada para la función, 403.
- Sin cambios en el backend. El adaptador no sigue redirecciones: un rechazo de Access (302) se informa como `HTTP_302` y los eventos no se pierden (quedan en la cola).

## 2. Qué debe hacer usted en Cloudflare (Zero Trust)

1. **Crear el Service Token.** Zero Trust › Access › Service credentials (Service Tokens) › Create Service Token. Nombre: `incidesec-gateway-azure`. Duración: la que decida (anote la fecha de vencimiento; al vencer, el gateway recibe 302 hasta rotarlo). Copie **Client ID** y **Client Secret** en el momento: el secreto no se vuelve a mostrar.
2. **Aplicación limitada a la ruta técnica.** Zero Trust › Access › Applications › Add application › Self-hosted:
   - Dominio `app.mayecy.com`, ruta `api/ingesta/*`. (Cloudflare aplica la aplicación con la ruta más específica; la aplicación existente que protege el resto sigue igual.)
   - Una sola política: Action **Service Auth**; Include: Service Token `incidesec-gateway-azure`.
   - No añada Bypass ni «Everyone». No cambie la aplicación de las personas.
3. Guarde y espere unos segundos a que se propague.

Alcance resultante: solo `/api/ingesta/correo`, `/politicas` y `/ordenes` (y demás rutas bajo `/api/ingesta/`) aceptan ese token; todas siguen exigiendo la clave técnica de IncideSec. La API que usa React (`/api/integraciones/...`) sigue únicamente tras el login de personas de Access.

## 3. Qué hacer en la VM de Azure

Copie la versión nueva de `incidesec_adaptador.py` a `/opt/incidesec-adaptador/` (respaldo previo con `sudo cp -a`). Añada al archivo de entorno (modo 0640, grupo del usuario del adaptador; **nunca** en Git ni en el chat):

```bash
sudo cp -a /etc/incidesec-adaptador.env /root/incidesec-adaptador.env.$(date +%F-%H%M).previo
sudo tee -a /etc/incidesec-adaptador.env >/dev/null <<'EOF'
INCIDESEC_CF_ACCESS_CLIENT_ID=<pegue aqui el Client ID>
INCIDESEC_CF_ACCESS_CLIENT_SECRET=<pegue aqui el Client Secret>
EOF
sudo chmod 0640 /etc/incidesec-adaptador.env && ls -l /etc/incidesec-adaptador.env
```

## 4. Verificación (VM; primero sin credenciales, después con ellas)

```bash
URL=https://app.mayecy.com/api/ingesta/correo/politicas
# a) Sin nada: Access debe bloquear (302 a login o 403).
curl -sS -o /dev/null -w 'a) %{http_code}\n' "$URL"
# b) Con el Service Token y SIN clave de IncideSec: Access pasa y responde IncideSec: 401 application/json.
set -a; . /etc/incidesec-adaptador.env; set +a
curl -sS -o /dev/null -w 'b) %{http_code} %{content_type}\n' -H "CF-Access-Client-Id: $INCIDESEC_CF_ACCESS_CLIENT_ID" -H "CF-Access-Client-Secret: $INCIDESEC_CF_ACCESS_CLIENT_SECRET" "$URL"
# c) Con ambos: 200 y {"despliegues": [...]}.
curl -sS -w '\nc) %{http_code}\n' -H "CF-Access-Client-Id: $INCIDESEC_CF_ACCESS_CLIENT_ID" -H "CF-Access-Client-Secret: $INCIDESEC_CF_ACCESS_CLIENT_SECRET" -H "X-Incidesec-Api-Key: $INCIDESEC_CLAVE_POLITICAS" "$URL"
# d) El token NO abre la API de las personas: debe seguir bloqueada (302/403).
curl -sS -o /dev/null -w 'd) %{http_code}\n' -H "CF-Access-Client-Id: $INCIDESEC_CF_ACCESS_CLIENT_ID" -H "CF-Access-Client-Secret: $INCIDESEC_CF_ACCESS_CLIENT_SECRET" https://app.mayecy.com/api/integraciones/fuentes
```

Esperado: a) 302 o 403; b) 401 JSON; c) 200; d) 302 o 403. Si b) da 302/403: la aplicación de §2 no cubre la ruta o el token no está en su política. Después, una vuelta real: `sudo -u incidesec-adaptador bash -c 'set -a; . /etc/incidesec-adaptador.env; set +a; /usr/bin/python3 /opt/incidesec-adaptador/incidesec_adaptador.py politicas'` debe terminar sin `HTTP_302`.

## 5. Rotación y revocación

- Si el secreto se expone o el token vence: cree uno nuevo (o use la rotación de Cloudflare), actualice las dos variables en la VM y elimine el anterior en Zero Trust. Mientras el token no sirva, los eventos se quedan en `/var/spool/incidesec-adaptador` y se reenvían después.
- Revocar el token corta solo el canal del gateway; las claves técnicas de IncideSec se rotan por separado desde la aplicación.

## 6. Límites

- El Service Token es una credencial de máquina compartida por las tres funciones del gateway: quien lo robe pasa Access, pero sin una clave técnica válida solo recibe 401/403.
- No se probó contra Cloudflare: el resultado de §4 es la prueba.
