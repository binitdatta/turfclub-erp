package com.rollingstone.turfclub.gl.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.rollingstone.turfclub.gl.domain.GlAccount;
import com.rollingstone.turfclub.gl.domain.Journal;
import com.rollingstone.turfclub.gl.domain.JournalLine;
import com.rollingstone.turfclub.gl.service.ReportService;
import com.rollingstone.turfclub.gl.service.TrialBalanceRow;

/** Response records of the GL REST API (no entities leak out). */
public final class GlApiDtos {

    private GlApiDtos() {
    }

    public record AccountDto(Long id, String entityCode, String code, String name, String type, String parentCode,
                             boolean posting, boolean active) {
        public static AccountDto of(GlAccount a) {
            return new AccountDto(a.getId(), a.getEntity().getCode(), a.getAccountCode(), a.getName(), a.getAccountType(),
                    a.getParent() == null ? null : a.getParent().getAccountCode(),
                    Boolean.TRUE.equals(a.getAllowPosting()), Boolean.TRUE.equals(a.getActive()));
        }
    }

    public record JournalLineDto(int lineNo, String accountCode, String accountName, String description,
                                 BigDecimal debit, BigDecimal credit, Long partyId) {
        public static JournalLineDto of(JournalLine l) {
            return new JournalLineDto(l.getLineNo(), l.getAccount().getAccountCode(), l.getAccount().getName(),
                    l.getDescription(), l.getDebit(), l.getCredit(), l.getPartyId());
        }
    }

    public record JournalDto(Long id, String journalNo, String entityCode, String periodCode, LocalDate journalDate,
                             String currency, String sourceModule, String sourceReference, String status,
                             LocalDateTime postedAt, List<JournalLineDto> lines) {
        public static JournalDto of(Journal j) {
            return new JournalDto(j.getId(), j.getJournalNo(), j.getEntity().getCode(), j.getPeriod().getPeriodCode(),
                    j.getJournalDate(), j.getCurrency(), j.getSourceModule(), j.getSourceReference(), j.getStatus(),
                    j.getPostedAt(), j.getLines().stream().map(JournalLineDto::of).toList());
        }
    }

    public record TrialBalanceDto(Long entityId, String currency, LocalDate from, LocalDate to, List<TrialBalanceRow> rows,
                                  BigDecimal totalDebit, BigDecimal totalCredit, boolean balanced) {
        public static TrialBalanceDto of(Long entityId, String currency, LocalDate from, LocalDate to,
                                         ReportService.TrialBalance tb) {
            return new TrialBalanceDto(entityId, currency, from, to, tb.rows(), tb.totalDebit(), tb.totalCredit(), tb.balanced());
        }
    }
}
