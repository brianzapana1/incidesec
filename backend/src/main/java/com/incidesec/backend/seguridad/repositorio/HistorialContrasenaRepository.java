package com.incidesec.backend.seguridad.repositorio;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.incidesec.backend.seguridad.entidad.HistorialContrasena;

public interface HistorialContrasenaRepository extends JpaRepository<HistorialContrasena, UUID> {

    /** Hashes mas recientes primero; el limite lo da el Pageable. */
    @Query("select h.passwordHash from HistorialContrasena h where h.organizacionId = :org and h.usuarioId = :usuario order by h.reemplazadaAt desc, h.id")
    List<String> ultimos(@Param("org") UUID organizacionId, @Param("usuario") UUID usuarioId, Pageable limite);
}
