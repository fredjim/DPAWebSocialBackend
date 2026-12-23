package com.infsis.socialpagebackend.authentication.repositories;

import com.infsis.socialpagebackend.authentication.models.Token;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface TokenRepository extends JpaRepository<Token, Integer> {

    @Query("select t from Token t inner join t.user u where u.id = :id and (t.isRevoked = false)")
    List<Token> findAllValidTokenByUser(Integer id);

    Optional<Token> findByToken(String token);

    /** Revoca todos los tokens vigentes de los usuarios de una institución. */
    @Modifying
    @Query("update Token t set t.isRevoked = true where t.isRevoked = false " +
           "and t.user.id in (select u.id from Users u where u.institutionId = :institutionId)")
    int revokeAllByInstitutionId(@Param("institutionId") String institutionId);
}