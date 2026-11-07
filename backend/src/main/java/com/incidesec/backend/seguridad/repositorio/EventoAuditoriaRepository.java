package com.incidesec.backend.seguridad.repositorio;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.incidesec.backend.seguridad.entidad.EventoAuditoria;

public interface EventoAuditoriaRepository extends JpaRepository<EventoAuditoria, UUID> {
}
