package com.incidesec.backend.seguridad.repositorio;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.incidesec.backend.seguridad.entidad.Sesion;

public interface SesionRepository extends JpaRepository<Sesion, UUID> {

    @Query("select s from Sesion s where s.id = :id and s.organizacionId = :org and s.usuarioId = :usuario")
    Optional<Sesion> buscar(@Param("id") UUID id, @Param("org") UUID organizacionId, @Param("usuario") UUID usuarioId);

    Optional<Sesion> findByTokenHash(String tokenHash);

    /** Rotacion atomica compare-and-set: solo si el hash vigente sigue siendo el anterior (0 filas = otra peticion ya roto). */
    @Modifying
    @Query("update Sesion s set s.tokenHash = :nuevo where s.id = :id and s.organizacionId = :org and s.revocadaAt is null and s.tokenHash = :anterior")
    int rotar(@Param("id") UUID id, @Param("org") UUID organizacionId, @Param("anterior") String hashAnterior, @Param("nuevo") String nuevoHash);

    @Modifying
    @Query("update Sesion s set s.revocadaAt = :ahora where s.id = :id and s.organizacionId = :org and s.revocadaAt is null")
    int revocar(@Param("id") UUID id, @Param("org") UUID organizacionId, @Param("ahora") Instant ahora);

    @Modifying
    @Query("update Sesion s set s.expiraAt = :nueva where s.id = :id and s.organizacionId = :org and s.revocadaAt is null and s.expiraAt < :nueva")
    int extender(@Param("id") UUID id, @Param("org") UUID organizacionId, @Param("nueva") Instant nueva);

    /** Revoca las sesiones del usuario salvo la indicada (cambio de contrasena: conserva la sesion actual). */
    @Modifying
    @Query("update Sesion s set s.revocadaAt = :ahora where s.usuarioId = :usuario and s.organizacionId = :org and s.revocadaAt is null and s.id <> :conservar")
    int revocarOtrasDe(@Param("usuario") UUID usuarioId, @Param("org") UUID organizacionId, @Param("conservar") UUID sesionId, @Param("ahora") Instant ahora);

    /** Solo sesiones muertas hace mas que el corte (vencidas o revocadas). */
    @Modifying
    @Query("delete from Sesion s where s.expiraAt < :corte or (s.revocadaAt is not null and s.revocadaAt < :corte)")
    int eliminarVencidasAntesDe(@Param("corte") Instant corte);

    @Modifying
    @Query("update Sesion s set s.revocadaAt = :ahora where s.usuarioId = :usuario and s.organizacionId = :org and s.revocadaAt is null")
    int revocarTodasDe(@Param("usuario") UUID usuarioId, @Param("org") UUID organizacionId, @Param("ahora") Instant ahora);
}
