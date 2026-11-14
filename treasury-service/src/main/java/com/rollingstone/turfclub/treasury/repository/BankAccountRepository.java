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

import com.rollingstone.turfclub.treasury.domain.BankAccount;

public interface BankAccountRepository extends JpaRepository<BankAccount, Long> {

    @Query("select b from BankAccount b join fetch b.glAccount order by b.status, b.bankName")
    List<BankAccount> findAllWithGl();

    @Query("select b from BankAccount b join fetch b.glAccount where b.status = 'ACTIVE' order by b.bankName")
    List<BankAccount> findActive();

    @Query("select b from BankAccount b join fetch b.glAccount where b.id = :id")
    Optional<BankAccount> findWithGl(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BankAccount b where b.id = :id")
    Optional<BankAccount> lockById(@Param("id") Long id);

    @Query("select count(b) from BankAccount b where b.glAccount.id = :glId")
    long countGl(@Param("glId") Long glAccountId);
}
