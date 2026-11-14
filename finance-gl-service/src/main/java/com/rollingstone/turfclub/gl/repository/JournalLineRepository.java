package com.rollingstone.turfclub.gl.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.gl.domain.JournalLine;
import com.rollingstone.turfclub.gl.service.TrialBalanceRow;

/** Reporting queries: posted and reversed journals both count (a reversal nets its original to zero). */
public interface JournalLineRepository extends JpaRepository<JournalLine, Long> {

    @Query("select new com.rollingstone.turfclub.gl.service.TrialBalanceRow("
            + "a.id, a.accountCode, a.name, a.accountType, sum(l.debit), sum(l.credit)) "
            + "from JournalLine l join l.journal j join l.account a "
            + "where j.entity.id = :entityId and j.currency = :currency and j.status in ('POSTED','REVERSED') "
            + "and j.journalDate between :from and :to "
            + "group by a.id, a.accountCode, a.name, a.accountType order by a.accountCode")
    List<TrialBalanceRow> trialBalance(@Param("entityId") Long entityId, @Param("currency") String currency,
                                       @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select l from JournalLine l join fetch l.journal j where l.account.id = :accountId "
            + "and j.status in ('POSTED','REVERSED') and j.journalDate between :from and :to "
            + "order by j.journalDate, j.journalNo, l.lineNo")
    List<JournalLine> ledger(@Param("accountId") Long accountId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select sum(l.debit) - sum(l.credit) from JournalLine l join l.journal j where l.account.id = :accountId "
            + "and j.status in ('POSTED','REVERSED') and j.journalDate < :before")
    BigDecimal balanceBefore(@Param("accountId") Long accountId, @Param("before") LocalDate before);
}
