package com.rollingstone.turfclub.treasury.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.GlBalanceReader;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.treasury.domain.BankAccount;
import com.rollingstone.turfclub.treasury.domain.BankTransaction;
import com.rollingstone.turfclub.treasury.domain.TransactionStatus;
import com.rollingstone.turfclub.treasury.form.TransactionForm;
import com.rollingstone.turfclub.treasury.repository.BankAccountRepository;
import com.rollingstone.turfclub.treasury.repository.BankTransactionRepository;

/**
 * Bank statement lines: typed in or uploaded (CSV or XLSX, columns date, reference, amount, description; a header row
 * is skipped; dates yyyy-MM-dd or MM/dd/yyyy; references already on the account are skipped, so a statement can be
 * uploaded twice). A bank charge or interest line that has no GL entry yet is sent to the GL from here
 * (BANK_CHARGE / BANK_INTEREST with the bank's GL account as override) and then matched like any other line.
 */
@Service
@Transactional(readOnly = true)
public class StatementService {

    public record TransactionFilter(Long bankAccountId, String q, String status, LocalDate from, LocalDate to) {
    }

    public record ImportResult(int imported, int duplicates, List<String> errors) {
    }

    private static final DateTimeFormatter US = DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US);

    private final BankTransactionRepository repository;
    private final BankAccountRepository accountRepository;
    private final AccountingEventPublisher publisher;
    private final GlBalanceReader gl;
    private final TreasurySettings settings;

    public StatementService(BankTransactionRepository repository, BankAccountRepository accountRepository,
                            AccountingEventPublisher publisher, GlBalanceReader gl, TreasurySettings settings) {
        this.repository = repository;
        this.accountRepository = accountRepository;
        this.publisher = publisher;
        this.gl = gl;
        this.settings = settings;
    }

    public Page<BankTransaction> search(TransactionFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<BankTransaction> export(TransactionFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public List<BankTransaction> recent(Long accountId) {
        return repository.findRecent(accountId, PageRequest.of(0, 15));
    }

    public long countUnmatched(Long accountId) {
        return repository.countUnmatched(accountId);
    }

    public BankTransaction get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Bank transaction " + id));
    }

    @Transactional
    public BankTransaction add(Long accountId, TransactionForm form) {
        BankAccount account = activeAccount(accountId);
        String ref = form.getBankReference().trim();
        if (repository.countReference(accountId, ref) > 0) {
            throw new IllegalArgumentException("Reference " + ref + " is already on this account.");
        }
        if (form.getAmount().signum() == 0) {
            throw new IllegalArgumentException("The amount cannot be zero.");
        }
        return save(account, form.getValueDate(), ref, form.getAmount(), form.getDescription());
    }

    @Transactional
    public ImportResult importFile(Long accountId, MultipartFile file) throws IOException {
        BankAccount account = activeAccount(accountId);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose the statement file (CSV or XLSX).");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        List<String[]> rows;
        try (InputStream in = file.getInputStream()) {
            rows = name.endsWith(".xlsx") || name.endsWith(".xls") ? readExcel(in) : readCsv(in);
        }
        if (rows.size() > settings.maxStatementLines()) {
            throw new IllegalArgumentException("The file has " + rows.size() + " lines - at most " + settings.maxStatementLines() + " per upload.");
        }
        int imported = 0;
        int duplicates = 0;
        List<String> errors = new ArrayList<>();
        int lineNo = 0;
        for (String[] r : rows) {
            lineNo++;
            if (r.length == 0 || (r.length == 1 && r[0].isBlank())) {
                continue;
            }
            if (r.length < 3) {
                errors.add("line " + lineNo + ": needs date, reference and amount");
                continue;
            }
            LocalDate date = parseDate(r[0]);
            if (date == null) {
                if (lineNo == 1) {
                    continue; // header
                }
                errors.add("line " + lineNo + ": date '" + r[0] + "' not understood");
                continue;
            }
            String ref = r[1].trim();
            BigDecimal amount;
            try {
                amount = new BigDecimal(r[2].trim().replace(",", "").replace("$", "")).setScale(2, RoundingMode.HALF_UP);
            } catch (NumberFormatException ex) {
                errors.add("line " + lineNo + ": amount '" + r[2] + "' not understood");
                continue;
            }
            if (ref.isEmpty() || ref.length() > 120 || amount.signum() == 0) {
                errors.add("line " + lineNo + ": reference missing / too long or amount zero");
                continue;
            }
            if (repository.countReference(accountId, ref) > 0) {
                duplicates++;
                continue;
            }
            save(account, date, ref, amount, r.length > 3 ? r[3] : null);
            repository.flush();
            imported++;
        }
        return new ImportResult(imported, duplicates, errors);
    }

    @Transactional
    public void delete(Long id) {
        BankTransaction t = repository.lockById(id).orElseThrow(() -> new NotFoundException("Bank transaction " + id));
        if (!t.is(TransactionStatus.IMPORTED)) {
            throw new IllegalStateException("Only an unmatched line can be deleted - remove its match first.");
        }
        if (!gl.events("TREASURY", t.getGlReference()).isEmpty()) {
            throw new IllegalStateException("This line was sent to the GL (" + t.getGlReference() + ") - match it instead of deleting it.");
        }
        repository.delete(t);
    }

    /** A bank charge (negative) or interest (positive) without a GL entry: BANK_CHARGE / BANK_INTEREST. */
    @Transactional
    public String postToGl(Long id) {
        BankTransaction t = repository.lockById(id).orElseThrow(() -> new NotFoundException("Bank transaction " + id));
        if (!t.is(TransactionStatus.IMPORTED)) {
            throw new IllegalStateException("The line is already matched.");
        }
        if (!gl.events("TREASURY", t.getGlReference()).isEmpty()) {
            throw new IllegalStateException("Already sent to the GL as " + t.getGlReference() + " - match it once the GL has posted it.");
        }
        BankAccount b = accountRepository.findWithGl(t.getBankAccount().getId()).orElseThrow();
        String bank = b.getGlAccount().getAccountCode();
        boolean charge = t.getAmount().signum() < 0;
        String text = (charge ? "Bank charge " : "Bank interest ") + b.getLabel() + " " + t.getBankReference()
                + (t.getDescription() == null ? "" : " " + t.getDescription());
        publisher.publish(b.getEntityId(), charge ? "BANK_CHARGE" : "BANK_INTEREST", t.getGlReference(), t.getValueDate(), b.getCurrency(),
                t.getAmount().abs(), null, text.length() > 255 ? text.substring(0, 255) : text,
                charge ? null : bank, charge ? bank : null);
        return charge ? "BANK_CHARGE" : "BANK_INTEREST";
    }

    private BankTransaction save(BankAccount account, LocalDate date, String ref, BigDecimal amount, String description) {
        BankTransaction t = new BankTransaction();
        t.setBankAccount(account);
        t.setValueDate(date);
        t.setBankReference(ref);
        t.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        String d = description == null || description.isBlank() ? null : description.trim();
        t.setDescription(d != null && d.length() > 250 ? d.substring(0, 250) : d);
        return repository.save(t);
    }

    private BankAccount activeAccount(Long id) {
        BankAccount a = accountRepository.findWithGl(id).orElseThrow(() -> new NotFoundException("Bank account " + id));
        if (!a.isActive()) {
            throw new IllegalStateException(a.getLabel() + " is CLOSED.");
        }
        return a;
    }

    static LocalDate parseDate(String s) {
        String v = s == null ? "" : s.trim();
        if (v.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(v.length() > 10 ? v.substring(0, 10) : v);
        } catch (DateTimeParseException ex) {
            try {
                return LocalDate.parse(v, US);
            } catch (DateTimeParseException ex2) {
                return null;
            }
        }
    }

    /** Minimal CSV: comma or semicolon separated, double-quoted fields with "" escapes. */
    static List<String[]> readCsv(InputStream in) throws IOException {
        List<String[]> rows = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.startsWith("﻿")) {
                line = line.substring(1);
            }
            char sep = line.indexOf(';') >= 0 && line.indexOf(',') < 0 ? ';' : ',';
            List<String> fields = new ArrayList<>();
            StringBuilder cur = new StringBuilder();
            boolean quoted = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (quoted) {
                    if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else if (c == '"') {
                        quoted = false;
                    } else {
                        cur.append(c);
                    }
                } else if (c == '"') {
                    quoted = true;
                } else if (c == sep) {
                    fields.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(c);
                }
            }
            fields.add(cur.toString());
            rows.add(fields.toArray(new String[0]));
        }
        return rows;
    }

    static List<String[]> readExcel(InputStream in) throws IOException {
        List<String[]> rows = new ArrayList<>();
        DataFormatter fmt = new DataFormatter(Locale.US);
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            for (Row row : sheet) {
                String[] cells = new String[Math.max(4, row.getLastCellNum() < 0 ? 0 : row.getLastCellNum())];
                for (int i = 0; i < cells.length; i++) {
                    Cell c = row.getCell(i);
                    if (c == null) {
                        cells[i] = "";
                    } else if (i == 0 && c.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(c)) {
                        cells[i] = c.getLocalDateTimeCellValue().toLocalDate().toString();
                    } else if (c.getCellType() == CellType.NUMERIC && i == 2) {
                        cells[i] = BigDecimal.valueOf(c.getNumericCellValue()).toPlainString();
                    } else {
                        cells[i] = fmt.formatCellValue(c);
                    }
                }
                rows.add(cells);
            }
        }
        return rows;
    }

    private Specification<BankTransaction> spec(TransactionFilter f) {
        return Specs.<BankTransaction>all()
                .and(Specs.equal("bankAccount.id", f.bankAccountId()))
                .and(Specs.containsAny(f.q(), "bankReference", "description"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("valueDate", f.from()))
                .and(Specs.dateTo("valueDate", f.to()));
    }
}
