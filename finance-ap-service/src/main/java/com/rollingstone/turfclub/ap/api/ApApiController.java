package com.rollingstone.turfclub.ap.api;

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

import com.rollingstone.turfclub.ap.domain.ApInvoice;
import com.rollingstone.turfclub.ap.domain.ApInvoiceLine;
import com.rollingstone.turfclub.ap.domain.ApPayment;
import com.rollingstone.turfclub.ap.service.AgeingService;
import com.rollingstone.turfclub.ap.service.InvoiceService;
import com.rollingstone.turfclub.ap.service.InvoiceService.InvoiceFilter;
import com.rollingstone.turfclub.ap.service.PaymentService;

/**
 * Accounts payable REST API (bearer tokens; GET needs SVC_READ or AP_VIEW).
 * <ul>
 *   <li>GET /api/v1/invoices?status=&amp;supplierId= (latest 200), /api/v1/invoices/{id} with lines, payments and balance</li>
 *   <li>GET /api/v1/ageing?asOf= - open payables by bucket, plus the 2100 sub-ledger check</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class ApApiController {

    public record LineDto(int lineNo, String poLine, String account, String description, BigDecimal amount, BigDecimal taxAmount) {
        static LineDto of(ApInvoiceLine l) {
            return new LineDto(l.getLineNo(), l.getPoLine() == null ? null : l.getPoLine().getLabel(), l.getAccount().getAccountCode(),
                    l.getDescription(), l.getAmount(), l.getTaxAmount());
        }
    }

    public record PaymentDto(String reference, LocalDate paidOn, BigDecimal amount, String status, String bank) {
        static PaymentDto of(ApPayment p) {
            return new PaymentDto(p.getPaymentReference(), p.getPaidOn(), p.getAmount(), p.getStatus(),
                    p.getBankAccount() == null ? null : p.getBankAccount().getLabel());
        }
    }

    public record InvoiceDto(Long id, String reference, String invoiceNumber, Long supplierId, String supplierCode, String supplierName,
                             String poNumber, LocalDate invoiceDate, LocalDate dueDate, String currency, BigDecimal grossAmount,
                             BigDecimal balance, String status, List<LineDto> lines, List<PaymentDto> payments) {
    }

    public record BucketDto(String bucket, BigDecimal amount) {
    }

    public record AgeingDto(LocalDate asOf, BigDecimal total, List<BucketDto> buckets, BigDecimal glBalance2100, BigDecimal difference) {
    }

    private final InvoiceService invoices;
    private final PaymentService payments;
    private final AgeingService ageing;

    public ApApiController(InvoiceService invoices, PaymentService payments, AgeingService ageing) {
        this.invoices = invoices;
        this.payments = payments;
        this.ageing = ageing;
    }

    @GetMapping("/invoices")
    public List<InvoiceDto> invoices(@RequestParam(name = "status", required = false) String status,
                                     @RequestParam(name = "supplierId", required = false) Long supplierId) {
        return invoices.search(new InvoiceFilter(null, status, supplierId, null, null), PageRequest.of(0, 200, Sort.by("id").descending()))
                .getContent().stream().map(i -> dto(i, null, null)).toList();
    }

    @GetMapping("/invoices/{id}")
    public InvoiceDto invoice(@PathVariable("id") Long id) {
        ApInvoice i = invoices.get(id);
        return dto(i, invoices.lines(id).stream().map(LineDto::of).toList(), payments.ofInvoice(id).stream().map(PaymentDto::of).toList());
    }

    @GetMapping("/ageing")
    public AgeingDto ageing(@RequestParam(name = "asOf", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        AgeingService.Ageing a = ageing.ageing(asOf, null);
        AgeingService.GlCheck check = ageing.glCheck();
        return new AgeingDto(a.asOf(), a.total(), a.totals().entrySet().stream().map(e -> new BucketDto(e.getKey(), e.getValue())).toList(),
                check.glBalance(), check.difference());
    }

    private InvoiceDto dto(ApInvoice i, List<LineDto> lines, List<PaymentDto> pays) {
        return new InvoiceDto(i.getId(), i.getReference(), i.getInvoiceNumber(), i.getSupplier().getId(), i.getSupplier().getSupplierCode(),
                i.getSupplier().getParty().getDisplayName(), i.getPurchaseOrder() == null ? null : i.getPurchaseOrder().getPoNumber(),
                i.getInvoiceDate(), i.getDueDate(), i.getCurrency(), i.getGrossAmount(), payments.balance(i), i.getStatus(), lines, pays);
    }
}
