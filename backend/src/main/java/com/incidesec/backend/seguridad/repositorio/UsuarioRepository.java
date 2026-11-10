package com.incidesec.backend.seguridad.repositorio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.incidesec.backend.seguridad.entidad.Usuario;

import jakarta.persistence.LockModeType;

public interface UsuarioRepository extends JpaRepository<Usuario, UUID> {

    @Query("select u from Usuario u where u.organizacionId = :org and lower(u.correo) = :correo and u.deletedAt is null")
    Optional<Usuario> buscarPorCorreo(@Param("org") UUID organizacionId, @Param("correo") String correoMinusculas);

    Optional<Usuario> findByIdAndOrganizacionIdAndDeletedAtIsNull(UUID id, UUID organizacionId);

    List<Usuario> findByOrganizacionIdAndDeletedAtIsNullOrderByCorreo(UUID organizacionId);

    /** Permisos efectivos: solo roles vigentes de la propia organizacion. */
    @Query(value = """
            SELECT DISTINCT p.codigo FROM usuario_roles ur
              JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
              JOIN rol_permisos rp ON rp.organizacion_id = ur.organizacion_id AND rp.rol_id = ur.rol_id
              JOIN permisos p ON p.id = rp.permiso_id
             WHERE ur.organizacion_id = :org AND ur.usuario_id = :usuario
            """, nativeQuery = true)
    List<String> permisosDe(@Param("org") UUID organizacionId, @Param("usuario") UUID usuarioId);

    @Query(value = """
            SELECT r.codigo FROM usuario_roles ur
              JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
             WHERE ur.organizacion_id = :org AND ur.usuario_id = :usuario ORDER BY r.codigo
            """, nativeQuery = true)
    List<String> rolesDe(@Param("org") UUID organizacionId, @Param("usuario") UUID usuarioId);

    /** Filas (usuario_id, codigo de rol) de toda la organizacion, para listar sin N+1. */
    @Query(value = """
            SELECT ur.usuario_id, r.codigo FROM usuario_roles ur
              JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
             WHERE ur.organizacion_id = :org ORDER BY r.codigo
            """, nativeQuery = true)
    List<Object[]> rolesDeOrganizacion(@Param("org") UUID organizacionId);

    /** Administradores activos (rol ADMIN vigente) de la organizacion, sin contar a {@code excluir}. */
    @Query(value = """
            SELECT count(DISTINCT u.id) FROM usuarios u
              JOIN usuario_roles ur ON ur.organizacion_id = u.organizacion_id AND ur.usuario_id = u.id
              JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
             WHERE u.organizacion_id = :org AND u.activo AND u.deleted_at IS NULL
               AND lower(r.codigo) = 'admin' AND u.id <> :excluir
            """, nativeQuery = true)
    long contarAdminsActivos(@Param("org") UUID organizacionId, @Param("excluir") UUID excluirUsuarioId);

    /** Serializa los cambios de contrasena de un mismo usuario (patron de OrganizacionRepository.bloquear). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.id = :id and u.organizacionId = :org and u.deletedAt is null")
    Optional<Usuario> bloquear(@Param("id") UUID id, @Param("org") UUID organizacionId);

    @Query("select count(u) from Usuario u where u.organizacionId = :org and u.activo = true and u.deletedAt is null")
    long contarActivos(@Param("org") UUID organizacionId);

    @Query("select count(u) from Usuario u where u.organizacionId = :org and u.activo = true and u.deletedAt is null and u.passwordCambiadaAt is null")
    long contarActivosSinFechaDeCambio(@Param("org") UUID organizacionId);

    @Modifying
    @Query(value = "DELETE FROM usuario_roles WHERE organizacion_id = :org AND usuario_id = :usuario", nativeQuery = true)
    void quitarRoles(@Param("org") UUID organizacionId, @Param("usuario") UUID usuarioId);

    @Modifying
    @Query(value = """
            INSERT INTO usuario_roles (organizacion_id, usuario_id, rol_id) VALUES (:org, :usuario, :rol)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    void asignarRol(@Param("org") UUID organizacionId, @Param("usuario") UUID usuarioId, @Param("rol") UUID rolId);

    /** Inicios de sesion completados (LOGIN_EXITOSO, ya con MFA) del usuario: la auditoria es inmutable, no se purga como las sesiones. */
    @Query(value = "SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = :org AND actor_id = :usuario AND accion = 'LOGIN_EXITOSO'", nativeQuery = true)
    long contarInicios(@Param("org") UUID organizacionId, @Param("usuario") UUID usuarioId);
}
