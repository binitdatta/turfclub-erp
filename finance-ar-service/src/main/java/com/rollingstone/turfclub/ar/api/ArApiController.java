package com.rollingstone.turfclub.ar.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.ar.domain.ArInvoice;
import com.rollingstone.turfclub.ar.domain.ArInvoiceLine;
import com.rollingstone.turfclub.ar.domain.ArReceipt;
import com.rollingstone.turfclub.ar.service.AgeingService;
import com.rollingstone.turfclub.ar.service.InvoiceService;
import com.rollingstone.turfclub.ar.service.InvoiceService.InvoiceFilter;
import com.rollingstone.turfclub.ar.service.ReceiptService;

/**
 * Accounts receivable REST API (bearer tokens; GET needs SVC_READ or AR_VIEW).
 * <ul>
 *   <li>GET /api/v1/invoices?status=&amp;customerPartyId=&amp;sourceModule= (latest 200), /api/v1/invoices/{id}</li>
 *   <li>GET /api/v1/customers/{partyId}/balance - open invoices and the total a customer owes</li>
 *   <li>GET /api/v1/ageing?asOf= - buckets and the 1200 / 1210 sub-ledger checks</li>
 *   <li>GET /api/v1/ageing/rows?asOf=&amp;minDaysOverdue=&amp;customerPartyId= - every open invoice with its balance and
 *       days overdue (the collections worklist of the AI Collections Officer)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class ArApiController {

    public record LineDto(int lineNo, String account, String description, BigDecimal amount, BigDecimal taxAmount) {
        static LineDto of(ArInvoiceLine l) {
            return new LineDto(l.getLineNo(), l.getAccount().getAccountCode(), l.getDescription(), l.getAmount(), l.getTaxAmount());
        }
    }

    public record ReceiptDto(String reference, LocalDate receivedOn, BigDecimal amount, String status, boolean fromSourceModule) {
        static ReceiptDto of(ArReceipt r) {
            return new ReceiptDto(r.getReceiptReference(), r.getReceivedOn(), r.getAmount(), r.getStatus(), r.isFromModule());
        }
    }

    public record InvoiceDto(Long id, String invoiceNumber, Long customerPartyId, String customer, String sourceModule, String sourceReference,
                             LocalDate invoiceDate, LocalDate dueDate, String currency, BigDecimal grossAmount, BigDecimal balance,
                             String status, List<LineDto> lines, List<ReceiptDto> receipts) {
    }

    public record CustomerBalanceDto(Long partyId, BigDecimal totalOpen, List<InvoiceDto> openInvoices) {
    }

    public record BucketDto(String bucket, BigDecimal amount) {
    }

    public record AgeingRowDto(Long invoiceId, String invoiceNumber, Long customerPartyId, String customer, String sourceModule,
                               String sourceReference, LocalDate invoiceDate, LocalDate dueDate, String currency, BigDecimal grossAmount,
                               BigDecimal received, BigDecimal balance, long daysOverdue, String bucket) {
        static AgeingRowDto of(AgeingService.Row r) {
            ArInvoice i = r.invoice();
            return new AgeingRowDto(i.getId(), i.getInvoiceNumber(), i.getCustomer().getId(), i.getCustomer().getDisplayName(),
                    i.getSourceModule(), i.getSourceReference(), i.getInvoiceDate(), i.getDueDate(), i.getCurrency(), i.getGrossAmount(),
                    r.received(), r.balance(), r.daysOverdue(), r.bucket());
        }
    }

    public record AgeingDto(LocalDate asOf, BigDecimal total, List<BucketDto> buckets, List<AgeingService.GlCheck> glChecks) {
    }

    private final InvoiceService invoices;
    private final ReceiptService receipts;
    private final AgeingService ageing;

    public ArApiController(InvoiceService invoices, ReceiptService receipts, AgeingService ageing) {
        this.invoices = invoices;
        this.receipts = receipts;
        this.ageing = ageing;
    }

    @GetMapping("/invoices")
    public List<InvoiceDto> invoices(@RequestParam(name = "status", required = false) String status,
                                     @RequestParam(name = "customerPartyId", required = false) Long customerPartyId,
                                     @RequestParam(name = "sourceModule", required = false) String sourceModule) {
        return invoices.search(new InvoiceFilter(null, status, sourceModule, customerPartyId, null, null),
                PageRequest.of(0, 200, Sort.by("id").descending())).getContent().stream().map(i -> dto(i, null, null)).toList();
    }

    @GetMapping("/invoices/{id}")
    public InvoiceDto invoice(@PathVariable("id") Long id) {
        ArInvoice i = invoices.get(id);
        return dto(i, invoices.lines(id).stream().map(LineDto::of).toList(), receipts.ofInvoice(id).stream().map(ReceiptDto::of).toList());
    }

    @GetMapping("/customers/{partyId}/balance")
    public CustomerBalanceDto balance(@PathVariable("partyId") Long partyId) {
        List<InvoiceDto> open = invoices.openOfCustomer(partyId).stream().map(i -> dto(i, null, null)).toList();
        return new CustomerBalanceDto(partyId, open.stream().map(InvoiceDto::balance).reduce(BigDecimal.ZERO, BigDecimal::add), open);
    }

    @GetMapping("/ageing")
    public AgeingDto ageing(@RequestParam(name = "asOf", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        AgeingService.Ageing a = ageing.ageing(asOf, null);
        return new AgeingDto(a.asOf(), a.total(), a.totals().entrySet().stream().map(e -> new BucketDto(e.getKey(), e.getValue())).toList(),
                ageing.glCheck());
    }

    @GetMapping("/ageing/rows")
    public List<AgeingRowDto> ageingRows(@RequestParam(name = "asOf", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
                                         @RequestParam(name = "minDaysOverdue", defaultValue = "0") long minDaysOverdue,
                                         @RequestParam(name = "customerPartyId", required = false) Long customerPartyId) {
        return ageing.ageing(asOf, customerPartyId).rows().stream()
                .filter(r -> r.daysOverdue() >= minDaysOverdue)
                .sorted((a, b) -> Long.compare(b.daysOverdue(), a.daysOverdue()))
                .map(AgeingRowDto::of).toList();
    }

    private InvoiceDto dto(ArInvoice i, List<LineDto> lines, List<ReceiptDto> rs) {
        return new InvoiceDto(i.getId(), i.getInvoiceNumber(), i.getCustomer().getId(), i.getCustomer().getDisplayName(), i.getSourceModule(),
                i.getSourceReference(), i.getInvoiceDate(), i.getDueDate(), i.getCurrency(), i.getGrossAmount(), receipts.balance(i),
                i.getStatus(), lines, rs);
    }
}
