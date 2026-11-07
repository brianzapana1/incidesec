package com.incidesec.backend.seguridad.repositorio;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.incidesec.backend.seguridad.entidad.Permiso;

public interface PermisoRepository extends JpaRepository<Permiso, UUID> {

    java.util.List<Permiso> findByCodigoIn(java.util.Collection<String> codigos);
}
