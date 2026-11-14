package com.rollingstone.turfclub.gl.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.gl.domain.GlAccount;

public interface GlAccountRepository extends JpaRepository<GlAccount, Long>, JpaSpecificationExecutor<GlAccount> {

    @Override
    @EntityGraph(attributePaths = {"entity", "parent"})
    Page<GlAccount> findAll(Specification<GlAccount> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"entity", "parent"})
    List<GlAccount> findAll(Specification<GlAccount> spec, Sort sort);

    @Query("select a from GlAccount a join fetch a.entity left join fetch a.parent where a.id = :id")
    Optional<GlAccount> findWithRelations(@Param("id") Long id);

    @Query("select a from GlAccount a where a.entity.id = :entityId and a.allowPosting = true and a.active = true "
            + "order by a.accountCode")
    List<GlAccount> findPostingAccounts(@Param("entityId") Long entityId);

    @Query("select a from GlAccount a join fetch a.entity where a.allowPosting = true and a.active = true "
            + "order by a.entity.code, a.accountCode")
    List<GlAccount> findAllPostingAccounts();

    @Query("select a from GlAccount a where a.entity.id = :entityId and a.allowPosting = false order by a.accountCode")
    List<GlAccount> findHeaderAccounts(@Param("entityId") Long entityId);

    @Query("select a from GlAccount a join fetch a.entity left join fetch a.parent where a.entity.id = :entityId "
            + "order by a.accountCode")
    List<GlAccount> findByEntityOrdered(@Param("entityId") Long entityId);

    @Query("select a from GlAccount a where a.entity.id = :entityId and a.accountCode = :code")
    Optional<GlAccount> findByCode(@Param("entityId") Long entityId, @Param("code") String code);

    @Query("select count(a) from GlAccount a where a.parent.id = :parentId")
    long countChildren(@Param("parentId") Long parentId);
}
