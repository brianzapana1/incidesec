# 11_PLATAFORMA — `InvitacionService`

> Código: `servicio/InvitacionService.java` (81 líneas, 6 métodos y el record `Datos`). Verificado el 2026-11-24.

## 0. La clase (líneas 16–33)

- **A.** `public class InvitacionService`. La crea `PlataformaConfig`. Campos: `repo`, `encoder`, `limitador` y `tx`.
- **B.** **Activación del ADMIN inicial** de una organización. Verifica el **correo** (quien recibe el enlace), **no** la propiedad del dominio.
- **H. Reglas del Javadoc (líneas 16–24):**
  - **abrir el enlace no activa nada:** el token va en el fragmento, y la página lo envía por `POST`;
  - `validar` solo informa a quien posee el token;
  - `aceptar` exige elegir una contraseña y consume el token de forma **atómica**;
  - **no crea sesión:** la persona inicia sesión después, por el flujo normal, con el dominio, el correo, la contraseña y el MFA de su organización;
  - un token desconocido, usado, revocado o vencido recibe la **misma** respuesta.
- **Record `Datos(String organizacion, String dominio, String correo)`** (líneas 27–28): 0 métodos explícitos. Es la respuesta de los dos endpoints.
- **J.** «¿Por qué no se inicia sesión directamente tras activar?» Para que el primer acceso pase por **todos** los controles normales (`AuthService`, la política de MFA y el limitador), y no por un atajo propio de la invitación.

## 1. `public InvitacionService(repo, encoder, limitador, tx)` (líneas 35–40)

Trivial: asigna los 4 campos.

## 2. `private static ApiException noValida()` (líneas 42–44)

Trivial: `404 INVITACION_NO_VALIDA` («El enlace no es valido, ya se uso o vencio. Pida uno nuevo.»).
- **H.** Usar `404` y un único mensaje impide distinguir un token desconocido de uno usado o vencido (no hay oráculo).

## 3. `private void limitar(String ip)` (líneas 46–49)

Un cupo `inv:ip:<ip>` con un máximo de 20 por ventana. Lleno, da `429 DEMASIADOS_INTENTOS` con `Retry-After`.
- **H.** Los endpoints son **públicos**: el límite por IP frena los intentos de adivinar tokens, aunque con 256 bits eso ya es inviable.
- **Riesgo:** detrás de un proxy sin `forward-headers-strategy`, todos los clientes comparten la IP del proxy (H-PLA-05).

## 4. `private Invitacion vigente(String token)` (líneas 51–56)

- **D.**
  1. Si el token es `null` o no cumple `Tokens.FORMATO`, `noValida()`, sin consultar la BD.
  2. `repo.invitacionPorHash(Tokens.hash(token))`, o `noValida()`.
  3. Si el estado no es `PENDIENTE` o `expiraAt` no es futura, `noValida()`.
- **F.** La invitación vigente.

## 5. `public Datos validar(String token, String ip)` (líneas 58–62)

- **D.** `limitar(ip)` y `vigente(token)`. Devuelve `Datos(organización, dominio, correo)`.
- **E.** `POST /api/invitaciones/validar`, desde `ActivarPage`, al cargar la página.
- **F.** **No modifica nada.**
- **H.** Revela el nombre, el dominio y el correo **solo** a quien posee el token. La página los muestra para que la persona confirme que la invitación es para ella.

## 6. `public Datos aceptar(String token, String password, String ip)` (líneas 64–80)

- **A.** Público; lo llama `POST /api/invitaciones/aceptar`.
- **B.** Activar al ADMIN con la contraseña que **él** elige, una sola vez.
- **D.**
  1. `limitar(ip)` y `previa = vigente(token)`.
  2. `PoliticaPassword.validar(password, previa.correo())`. Si falla, `400 PASSWORD_DEBIL`.
  3. `hash = encoder.encode(password)`, **fuera** de la transacción, porque BCrypt es lento y no se debe retener el bloqueo mientras tanto.
  4. `tx.executeWithoutResult`:
     - `repo.bloquearOrganizacion(org)`: el mismo orden de bloqueo que en el reenvío, así que no hay interbloqueo;
     - si `!repo.consumir(previa.id())` (otra petición la consumió, se revocó o venció entre medio), `noValida()`;
     - si `!repo.activarAdmin(org, usuario, hash)` (el ADMIN ya estaba activo), `noValida()`, sin sobrescribir su contraseña;
     - evento `ADMIN_INICIAL_ACTIVADO` (sin actor).
  5. Devuelve `Datos`.
- **F.**
  - `200`.
  - Efectos:
    - la invitación pasa a `USADA`;
    - el usuario queda activo, con la contraseña y `password_cambiada_at`;
    - la organización queda **activa**;
    - se escriben un evento de auditoría de la organización y uno de la plataforma.
  - Cualquier fallo revierte la transacción completa.
- **H.**
  - **Doble activación imposible:** `consumir` es un `UPDATE` condicionado. De dos peticiones simultáneas con el mismo enlace, solo una afecta a la fila.
  - `vigente` se comprueba **antes** de la transacción, para dar un error rápido, y **de nuevo** de forma atómica en `consumir`, por si cambió entre medio.
- **I.**
  - `PlataformaBdTemporalIT.altaDeOrganizacionInvitacionYActivacionDeUnSoloUso`;
  - `dosActivacionesSimultaneasDelMismoEnlaceSoloUnaGana`.
- **J.** «¿Qué pasa si alguien intercepta el correo?» Puede activar la cuenta en lugar del destinatario: esa es la frontera del modelo, que **verifica el correo**. Mitigaciones:
  - la vigencia es corta (72 h);
  - el enlace es de un solo uso;
  - el SUPERADMIN ve el estado de la invitación y puede reenviarla, lo que revoca la anterior;
  - el primer acceso exige el MFA que fije la política de la organización.
