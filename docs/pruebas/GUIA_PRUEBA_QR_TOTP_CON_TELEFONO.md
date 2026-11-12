# Guía: probar el QR de TOTP con Google Authenticator o Microsoft Authenticator

Estado: **el QR está IMPLEMENTADO y PROBADO por software** (se genera en SVG localmente y las pruebas automáticas comprueban que existe, que no hay peticiones externas ni uso de storage y que se descarta al cancelar). **Que un teléfono real lo lea y acepte el código NO está validado**: esta guía es para que usted lo compruebe. No copie el secreto ni los códigos a Git, chats, capturas ni documentos.

## Preparación

1. Arranque el laboratorio: `cd backend; .\scripts\iniciar.cmd lab`. Desde el 2026-11-12 **TOTP viene habilitado sin `-Totp`**. Las claves MFA se guardan cifradas una sola vez y no se regeneran; si sus factores fueron cifrados con otra clave, el arranque se detiene con un diagnóstico sin borrar nada.
2. En otra consola: `cd frontend; pnpm dev` y abra `http://localhost:5173`.
3. Instale en el teléfono Google Authenticator o Microsoft Authenticator (tienda oficial).
4. Use un usuario **de laboratorio** (no una cuenta real). Sin una política que permita TOTP en su organización, el método aparece como «No disponible». `lab-brian-a.example` ya lo permite; para `lab-brian-b.example` actívelo en **Seguridad → Política** como su ADMIN («Permitir aplicación autenticadora»). MFA obligatorio debe seguir **apagado**.

## Pasos

1. Inicie sesión → **Mi cuenta y seguridad** → **Verificación en dos pasos** → *Activar* en "Aplicación autenticadora (TOTP)".
2. Escriba su contraseña actual → *Continuar*.
3. Debe ver: instrucciones, el **QR**, "Emisor: IncideSec", "Cuenta: <su correo>", la clave manual y la dirección `otpauth`. La clave solo se muestra **una vez**.
4. En la app: *Agregar cuenta* → *Escanear código QR* → apunte la cámara al QR. La cuenta debe aparecer como **IncideSec** con su correo.
   - Si no logra escanear: use la **clave manual** (tipo "basada en tiempo").
5. Escriba el código de 6 dígitos que muestra la app → *Confirmar*. Deben aparecer **10 códigos de recuperación**: guárdelos en un lugar privado (se muestran una sola vez) y marque la casilla para poder cerrar.
6. Cierre sesión e inicie otra vez: debe pedir el código de la app; un código usado no debe aceptarse dos veces dentro del mismo intervalo.
7. **Código inválido:** escriba `000000` (o cualquier código que no muestre la app): debe rechazarse con un mensaje, sin revelar nada más.
8. **Recuperación:** en el desafío, elija «Usar un código de recuperación» y use uno de los 10. Funciona una vez; el mismo código, una segunda vez, se rechaza.
9. **Persistencia tras reiniciar:** detenga el backend (Ctrl+C) y vuelva a ejecutar `.\scripts\iniciar.cmd lab`. Debe decir «claves existentes (no se regeneran)». Inicie sesión: el código de la app **sigue funcionando**. Si el arranque se detiene con «factor(es) … cifrados con OTRA clave», no borre nada: restaure la clave con `.\scripts\mfa-lab.ps1 Importar`.

## Qué anotar (sin secretos)

| Comprobación | Resultado (sí/no) | Fecha y app/versión |
|---|---|---|
| El teléfono leyó el QR |  |  |
| Mostró emisor "IncideSec" y su cuenta |  |  |
| El código confirmó la inscripción |  |  |
| El login con TOTP funcionó |  |  |
| Un código de recuperación funcionó una vez y no dos |  |  |
| Retirar TOTP con factores activos muestra el mensaje "…primero deben revocarse de forma autorizada" |  |  |

No adjunte capturas del QR, de la clave ni de los códigos. Registre solo "sí/no", fecha y la app usada.

## Retirar el método (política)

Con usuarios que tienen un factor activo, la política **no permite desactivar TOTP**: se muestra el mensaje `METODO_MFA_EN_USO` (409) y no hay forma forzada de saltarlo. Primero se revocan los factores de manera autorizada (restablecer MFA por un administrador) y después se puede retirar el método.
