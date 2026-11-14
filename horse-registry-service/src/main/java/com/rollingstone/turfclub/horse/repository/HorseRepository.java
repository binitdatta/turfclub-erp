package com.rollingstone.turfclub.horse.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.horse.domain.Horse;

import jakarta.persistence.LockModeType;

public interface HorseRepository extends JpaRepository<Horse, Long>, JpaSpecificationExecutor<Horse> {

    @EntityGraph(attributePaths = {"sire", "dam"})
    @Query("select h from Horse h where h.id = :id")
    Optional<Horse> findWithParents(@Param("id") Long id);

    /** SELECT ... FOR UPDATE - serialises ownership changes and status changes of one horse. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Horse h where h.id = :id")
    Optional<Horse> lockById(@Param("id") Long id);

    Optional<Horse> findByRegistrationNo(String registrationNo);

    boolean existsByRegistrationNoAndIdNot(String registrationNo, Long id);

    boolean existsByRegistrationNo(String registrationNo);

    @Query("select h from Horse h left join fetch h.sire s left join fetch h.dam d where s.id = :id or d.id = :id "
            + "order by h.birthDate, h.registeredName")
    List<Horse> findOffspring(@Param("id") Long id);

    @Query("select count(h) from Horse h where h.sire.id = :id")
    long countAsSire(@Param("id") Long id);

    @Query("select count(h) from Horse h where h.dam.id = :id")
    long countAsDam(@Param("id") Long id);

    long countByStatus(String status);

    @Override
    @EntityGraph(attributePaths = {"sire", "dam"})
    Page<Horse> findAll(Specification<Horse> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"sire", "dam"})
    List<Horse> findAll(Specification<Horse> spec, Sort sort);
}
