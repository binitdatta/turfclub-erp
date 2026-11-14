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

import com.rollingstone.turfclub.gl.domain.PostingRule;

public interface PostingRuleRepository extends JpaRepository<PostingRule, Long>, JpaSpecificationExecutor<PostingRule> {

    @Override
    @EntityGraph(attributePaths = {"entity", "debitAccount", "creditAccount"})
    Page<PostingRule> findAll(Specification<PostingRule> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"entity", "debitAccount", "creditAccount"})
    List<PostingRule> findAll(Specification<PostingRule> spec, Sort sort);

    @Query("select r from PostingRule r join fetch r.entity join fetch r.debitAccount join fetch r.creditAccount "
            + "where r.id = :id")
    Optional<PostingRule> findWithRelations(@Param("id") Long id);

    @Query("select r from PostingRule r join fetch r.debitAccount join fetch r.creditAccount "
            + "where r.entity.id = :entityId and r.sourceModule = :module and r.eventCode = :eventCode and r.active = true")
    Optional<PostingRule> findActive(@Param("entityId") Long entityId, @Param("module") String module,
                                     @Param("eventCode") String eventCode);
}
