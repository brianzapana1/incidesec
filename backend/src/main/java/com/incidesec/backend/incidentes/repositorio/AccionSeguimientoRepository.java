package com.incidesec.backend.incidentes.repositorio;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.incidesec.backend.incidentes.entidad.AccionSeguimiento;

public interface AccionSeguimientoRepository extends JpaRepository<AccionSeguimiento, UUID> {

    Page<AccionSeguimiento> findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(UUID organizacionId, UUID incidenteId,
            Pageable p);
}
