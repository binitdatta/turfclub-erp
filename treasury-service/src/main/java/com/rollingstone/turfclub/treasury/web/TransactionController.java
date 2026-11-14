package com.rollingstone.turfclub.treasury.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.treasury.domain.BankTransaction;
import com.rollingstone.turfclub.treasury.domain.TransactionStatus;
import com.rollingstone.turfclub.treasury.service.BankAccountService;
import com.rollingstone.turfclub.treasury.service.StatementService;
import com.rollingstone.turfclub.treasury.service.StatementService.TransactionFilter;

import jakarta.servlet.http.HttpServletResponse;

/** All statement lines with filter / export; delete an unmatched line; send a bank charge or interest to the GL. */
@Controller
@RequestMapping("/transactions")
public class TransactionController {

    private final StatementService service;
    private final BankAccountService accounts;
    private final ExcelExporter excel;

    public TransactionController(StatementService service, BankAccountService accounts, ExcelExporter excel) {
        this.service = service;
        this.accounts = accounts;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "bankAccountId", required = false) Long bankAccountId,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 50, sort = "valueDate", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        TransactionFilter filter = new TransactionFilter(bankAccountId, q, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", TransactionStatus.values());
        model.addAttribute("accounts", accounts.all());
        return "treasury/transactions/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "bankAccountId", required = false) Long bankAccountId,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "valueDate", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<BankTransaction>> columns = List.of(
                ExcelColumn.of("Bank Account", (BankTransaction t) -> t.getBankAccount().getLabel(), 32),
                ExcelColumn.of("Value Date", BankTransaction::getValueDate, 12),
                ExcelColumn.of("Reference", BankTransaction::getBankReference, 22),
                ExcelColumn.of("Description", BankTransaction::getDescription, 34),
                ExcelColumn.of("Amount", BankTransaction::getAmount, 13),
                ExcelColumn.of("Status", BankTransaction::getStatus, 11),
                ExcelColumn.of("Imported By", BankTransaction::getCreatedBy, 16));
        excel.export(response, "bank-transactions", "Bank Transactions", columns,
                service.export(new TransactionFilter(bankAccountId, q, status, from, to), pageable.getSort()));
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable("id") Long id, @RequestParam(name = "back", required = false) Long accountId,
                         RedirectAttributes redirect) {
        try {
            service.delete(id);
            redirect.addFlashAttribute("success", "Statement line deleted.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return accountId == null ? "redirect:/transactions" : "redirect:/accounts/" + accountId;
    }

    @PostMapping("/{id}/post-gl")
    public String postToGl(@PathVariable("id") Long id, @RequestParam(name = "back", required = false) String back,
                           RedirectAttributes redirect) {
        try {
            String code = service.postToGl(id);
            redirect.addFlashAttribute("success", code + " sent to the GL - match the line once the journal is posted (a few seconds).");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return back != null && back.startsWith("/") ? "redirect:" + back : "redirect:/transactions";
    }
}
