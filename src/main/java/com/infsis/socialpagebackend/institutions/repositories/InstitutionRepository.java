package com.infsis.socialpagebackend.institutions.repositories;

import com.infsis.socialpagebackend.institutions.models.Institution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface InstitutionRepository extends JpaRepository<Institution, Integer> {

    @Query("SELECT i FROM Institution i WHERE i.uuid = ?1")
    Institution findOneByUuid(String Uuid);

    @Query("SELECT i FROM Institution i WHERE i.id = ?1")
    Institution findOneById(Integer id);

    @Query("SELECT i FROM Institution i WHERE i.slug = ?1 AND i.deleted = false")
    Optional<Institution> findBySlug(String slug);

    // Consultas nativas: @Where(deleted = false) de la entidad oculta las eliminadas a JPQL.
    @Query(value = "SELECT * FROM institution WHERE deleted = true ORDER BY last_modified_date DESC NULLS LAST",
            nativeQuery = true)
    List<Institution> findAllDeleted();

    @Query(value = "SELECT * FROM institution WHERE uuid = ?1 AND deleted = true", nativeQuery = true)
    Optional<Institution> findDeletedByUuid(String uuid);
}
