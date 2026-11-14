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

import com.rollingstone.turfclub.treasury.domain.BankTransaction;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, Long>, JpaSpecificationExecutor<BankTransaction> {

    @Query("select t from BankTransaction t join fetch t.bankAccount b join fetch b.glAccount where t.id = :id")
    Optional<BankTransaction> findDetailed(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from BankTransaction t where t.id = :id")
    Optional<BankTransaction> lockById(@Param("id") Long id);

    @Query("select count(t) from BankTransaction t where t.bankAccount.id = :accountId and t.bankReference = :ref")
    long countReference(@Param("accountId") Long accountId, @Param("ref") String reference);

    /** Unmatched statement lines of the account up to a date. */
    @Query("select t from BankTransaction t where t.bankAccount.id = :accountId and t.status = 'IMPORTED' and t.valueDate <= :upTo "
            + "order by t.valueDate, t.id")
    List<BankTransaction> findUnmatched(@Param("accountId") Long accountId, @Param("upTo") LocalDate upTo);

    @Query("select count(t) from BankTransaction t where t.bankAccount.id = :accountId and t.status = 'IMPORTED'")
    long countUnmatched(@Param("accountId") Long accountId);

    @Query("select t from BankTransaction t where t.bankAccount.id = :accountId order by t.valueDate desc, t.id desc")
    List<BankTransaction> findRecent(@Param("accountId") Long accountId, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"bankAccount"})
    Page<BankTransaction> findAll(Specification<BankTransaction> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"bankAccount"})
    List<BankTransaction> findAll(Specification<BankTransaction> spec, Sort sort);
}
