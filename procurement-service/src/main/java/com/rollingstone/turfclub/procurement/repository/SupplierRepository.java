package com.rollingstone.turfclub.procurement.repository;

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

import com.rollingstone.turfclub.procurement.domain.Supplier;

public interface SupplierRepository extends JpaRepository<Supplier, Long>, JpaSpecificationExecutor<Supplier> {

    @Query("select s from Supplier s join fetch s.party where s.id = :id")
    Optional<Supplier> findWithParty(@Param("id") Long id);

    @Query("select s from Supplier s join fetch s.party where s.status = 'ACTIVE' order by s.supplierCode")
    List<Supplier> findActive();

    @Query("select count(s) from Supplier s where s.supplierCode = :code")
    long countCode(@Param("code") String code);

    @Query("select count(s) from Supplier s where s.party.id = :partyId")
    long countParty(@Param("partyId") Long partyId);

    @Query("select count(s) from Supplier s where s.status = 'ACTIVE'")
    long countActive();

    @Override
    @EntityGraph(attributePaths = {"party"})
    Page<Supplier> findAll(Specification<Supplier> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"party"})
    List<Supplier> findAll(Specification<Supplier> spec, Sort sort);
}
