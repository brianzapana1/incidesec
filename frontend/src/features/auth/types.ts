/** Contratos reales de Spring Boot (seguridad/web/dto/Dtos.java y MfaController). */

export interface LoginRequest {
  dominio: string
  correo: string
  password: string
}

export type MetodoMfa = 'TOTP' | 'CORREO'

/** La sesion viaja en cookies HttpOnly: el cuerpo nunca trae token (accessToken/tokenType llegan null). */
export interface LoginResponse {
  accessToken: null
  tokenType: null
  expiresIn: number
  mfaRequerido: boolean
  desafioId: string | null
  metodoMfa: MetodoMfa | null
}

export interface DesafioMfa {
  desafioId: string
  metodo: MetodoMfa
}

export interface Perfil {
  usuarioId: string
  organizacionId: string
  organizacion: string
  correo: string
  nombre: string
  roles: string[]
  permisos: string[]
  /** true = el backend solo admite /me, /logout y /auth/password hasta que se cambie la contrasena. */
  cambioPasswordRequerido: boolean
  passwordVenceEn: string | null
  /** true = sesion restringida (permisos []): solo permite inscribir un segundo factor, /password y /logout. */
  mfaInscripcionRequerida: boolean
  /** true = es el primer inicio de sesion completado del usuario (muestra la bienvenida omitible). */
  primerAcceso: boolean
}
