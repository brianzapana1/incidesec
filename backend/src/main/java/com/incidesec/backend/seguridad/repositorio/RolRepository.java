package com.incidesec.backend.seguridad.repositorio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.incidesec.backend.seguridad.entidad.Rol;

public interface RolRepository extends JpaRepository<Rol, UUID> {

    List<Rol> findByOrganizacionIdAndDeletedAtIsNullOrderByCodigo(UUID organizacionId);

    List<Rol> findByOrganizacionIdAndIdInAndDeletedAtIsNull(UUID organizacionId, java.util.Collection<UUID> ids);

    @Query("select r from Rol r where r.organizacionId = :org and lower(r.codigo) = :codigo and r.deletedAt is null")
    Optional<Rol> buscarPorCodigo(@Param("org") UUID organizacionId, @Param("codigo") String codigoMinusculas);

    /** Filas (rol_id, codigo de permiso) de toda la organizacion. */
    @Query(value = """
            SELECT rp.rol_id, p.codigo FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id
             WHERE rp.organizacion_id = :org ORDER BY p.codigo
            """, nativeQuery = true)
    List<Object[]> permisosDeOrganizacion(@Param("org") UUID organizacionId);

    Optional<Rol> findByIdAndOrganizacionIdAndDeletedAtIsNull(UUID id, UUID organizacionId);

    @Query(value = """
            SELECT p.codigo FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id
             WHERE rp.organizacion_id = :org AND rp.rol_id = :rol ORDER BY p.codigo
            """, nativeQuery = true)
    List<String> permisosDeRol(@Param("org") UUID organizacionId, @Param("rol") UUID rolId);

    @Modifying
    @Query(value = "DELETE FROM rol_permisos WHERE organizacion_id = :org AND rol_id = :rol", nativeQuery = true)
    void quitarPermisos(@Param("org") UUID organizacionId, @Param("rol") UUID rolId);

    @Modifying
    @Query(value = """
            INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id) VALUES (:org, :rol, :permiso)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    void asignarPermiso(@Param("org") UUID organizacionId, @Param("rol") UUID rolId, @Param("permiso") UUID permisoId);
}
