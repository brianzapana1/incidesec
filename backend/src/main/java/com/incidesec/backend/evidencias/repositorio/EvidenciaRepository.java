package com.incidesec.backend.evidencias.repositorio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.incidesec.backend.evidencias.entidad.Evidencia;

/** Toda consulta lleva organizacion_id e incidente_id: el aislamiento no depende de que el servicio "se acuerde". */
public interface EvidenciaRepository extends JpaRepository<Evidencia, UUID> {

    List<Evidencia> findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(UUID organizacionId, UUID incidenteId);

    Optional<Evidencia> findByIdAndOrganizacionIdAndIncidenteId(UUID id, UUID organizacionId, UUID incidenteId);
}
