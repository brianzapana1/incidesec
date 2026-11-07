package com.incidesec.backend.seguridad.repositorio;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.incidesec.backend.seguridad.entidad.Organizacion;

import jakarta.persistence.LockModeType;

public interface OrganizacionRepository extends JpaRepository<Organizacion, UUID> {

    Optional<Organizacion> findByIdAndDeletedAtIsNull(UUID id);

    /** Serializa las operaciones que cambian administradores de una organizacion (evita dejarla sin admin por carrera). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Organizacion o where o.id = :id")
    Optional<Organizacion> bloquear(@Param("id") UUID id);

    @Query("select o from Organizacion o where lower(o.dominio) = :dominio and o.deletedAt is null")
    Optional<Organizacion> buscarPorDominio(@Param("dominio") String dominioMinusculas);
}
