package com.infsis.socialpagebackend.sections.repositories;

import com.infsis.socialpagebackend.sections.models.Article;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface ArticleRepository extends JpaRepository<Article, Integer> {

    @Query("SELECT a FROM Article a WHERE a.uuid = ?1")
    Article findOneByUuid(String uuid);

    List<Article> findAllByInstitutionId(String institutionId);

    @Query("SELECT a FROM Article a WHERE a.institutionId = ?1 AND a.section.uuid = ?2 AND a.deleted = false " +
            "ORDER BY a.orderIndex ASC, a.id ASC")
    List<Article> findBySectionOrdered(String institutionId, String sectionUuid);

    @Query("SELECT COALESCE(MAX(a.orderIndex), 0) FROM Article a WHERE a.section.uuid = ?1 AND a.deleted = false")
    Integer findMaxOrderIndexBySectionUuid(String sectionUuid);

    // Hace espacio para insertar/mover un artículo a `fromIndex`: desplaza +1 todo lo que esté en o después de esa posición.
    // excludeUuid permite ignorar el propio artículo al moverlo dentro de la sección (null en creación).
    @Modifying
    @Transactional
    @Query("UPDATE Article a SET a.orderIndex = a.orderIndex + 1 " +
            "WHERE a.section.uuid = ?1 AND a.orderIndex >= ?2 AND a.deleted = false AND (?3 IS NULL OR a.uuid <> ?3)")
    void incrementOrderIndexFrom(String sectionUuid, int fromIndex, String excludeUuid);

    // Cierra el hueco dejado al remover/mover un artículo de `afterIndex`: desplaza -1 todo lo posterior.
    @Modifying
    @Transactional
    @Query("UPDATE Article a SET a.orderIndex = a.orderIndex - 1 " +
            "WHERE a.section.uuid = ?1 AND a.orderIndex > ?2 AND a.deleted = false AND (?3 IS NULL OR a.uuid <> ?3)")
    void decrementOrderIndexAfter(String sectionUuid, int afterIndex, String excludeUuid);
}
