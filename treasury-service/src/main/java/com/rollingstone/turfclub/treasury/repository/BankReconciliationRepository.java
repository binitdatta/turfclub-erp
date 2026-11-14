package com.rollingstone.turfclub.treasury.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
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

import jakarta.persistence.LockModeType;

import com.rollingstone.turfclub.treasury.domain.BankReconciliation;

public interface BankReconciliationRepository extends JpaRepository<BankReconciliation, Long> {

    @Query("select r from BankReconciliation r join fetch r.bankAccount b join fetch b.glAccount order by r.statementDate desc, r.id desc")
    List<BankReconciliation> findAllWithAccount();

    @Query("select r from BankReconciliation r join fetch r.bankAccount b join fetch b.glAccount where r.id = :id")
    Optional<BankReconciliation> findDetailed(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from BankReconciliation r where r.id = :id")
    Optional<BankReconciliation> lockById(@Param("id") Long id);

    @Query("select r from BankReconciliation r where r.bankAccount.id = :accountId and r.status = 'COMPLETED' "
            + "order by r.statementDate desc")
    List<BankReconciliation> findCompleted(@Param("accountId") Long accountId, Pageable pageable);

    @Query("select count(r) from BankReconciliation r where r.status = 'OPEN'")
    long countOpen();
}
