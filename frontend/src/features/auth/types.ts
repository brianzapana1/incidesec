/** Contratos reales de Spring Boot (seguridad/web/dto/Dtos.java y MfaController). */

export interface LoginRequest {
  dominio: string
  correo: string
  password: string
}

export interface LoginResponse {
  accessToken: string | null
  tokenType: string | null
  expiresIn: number
  mfaRequerido: boolean
  desafioId: string | null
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
}
