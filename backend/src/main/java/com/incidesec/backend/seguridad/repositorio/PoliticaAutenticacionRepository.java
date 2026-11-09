package com.incidesec.backend.seguridad.repositorio;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion;

/** La PK es la organizacion: no existe lectura cruzada entre organizaciones. */
public interface PoliticaAutenticacionRepository extends JpaRepository<PoliticaAutenticacion, UUID> {
}
