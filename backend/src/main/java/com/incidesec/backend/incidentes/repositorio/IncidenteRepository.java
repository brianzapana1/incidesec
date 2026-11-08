package com.incidesec.backend.incidentes.repositorio;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.incidesec.backend.incidentes.entidad.Incidente;

/** Toda consulta lleva organizacion_id: el aislamiento no depende de que el servicio "se acuerde". */
public interface IncidenteRepository extends JpaRepository<Incidente, UUID> {

    Optional<Incidente> findByIdAndOrganizacionIdAndDeletedAtIsNull(UUID id, UUID organizacionId);

    Page<Incidente> findByOrganizacionIdAndDeletedAtIsNullOrderByAbiertoAtDesc(UUID organizacionId, Pageable p);

    Page<Incidente> findByOrganizacionIdAndEstadoAndDeletedAtIsNullOrderByAbiertoAtDesc(UUID organizacionId, String estado,
            Pageable p);

    /** Incluye eliminados: el codigo (UNIQUE por organizacion) nunca se reutiliza. */
    @Query("select count(i) from Incidente i where i.organizacionId = :org")
    long contarTodos(@Param("org") UUID organizacionId);

    @Query(value = "SELECT count(*) FROM categorias_incidente WHERE organizacion_id = :org AND id = :id AND deleted_at IS NULL",
            nativeQuery = true)
    long contarCategoria(@Param("org") UUID organizacionId, @Param("id") UUID id);

    @Query(value = "SELECT count(*) FROM activos WHERE organizacion_id = :org AND id = :id AND deleted_at IS NULL",
            nativeQuery = true)
    long contarActivo(@Param("org") UUID organizacionId, @Param("id") UUID id);
}
