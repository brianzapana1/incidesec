package com.incidesec.backend.organizaciones.repositorio;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.incidesec.backend.organizaciones.entidad.ConfiguracionOrganizacion;

/** La clave primaria ES la organizacion: no hay consulta por otro identificador, asi que no existe lectura cruzada. */
public interface ConfiguracionOrganizacionRepository extends JpaRepository<ConfiguracionOrganizacion, UUID> {
}
