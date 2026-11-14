package com.rollingstone.turfclub.common.lookup;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BankAccountRefRepository extends JpaRepository<BankAccountRef, Long> {

    @Query("select b from BankAccountRef b join fetch b.glAccount where b.status = 'ACTIVE' order by b.bankName")
    List<BankAccountRef> findActive();

    @Query("select b from BankAccountRef b join fetch b.glAccount where b.id = :id")
    Optional<BankAccountRef> findWithAccount(@Param("id") Long id);
}
