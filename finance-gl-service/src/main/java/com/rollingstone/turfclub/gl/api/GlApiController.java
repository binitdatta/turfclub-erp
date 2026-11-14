package com.rollingstone.turfclub.gl.api;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.common.integration.AccountingEventRequest;
import com.rollingstone.turfclub.common.integration.AccountingEventResult;
import com.rollingstone.turfclub.gl.api.GlApiDtos.AccountDto;
import com.rollingstone.turfclub.gl.api.GlApiDtos.JournalDto;
import com.rollingstone.turfclub.gl.api.GlApiDtos.TrialBalanceDto;
import com.rollingstone.turfclub.gl.service.AccountService;
import com.rollingstone.turfclub.gl.service.AccountingEventService;
import com.rollingstone.turfclub.gl.service.JournalService;
import com.rollingstone.turfclub.gl.service.ReportService;

import jakarta.validation.Valid;

/**
 * GL REST API (bearer tokens from Keycloak).
 * <ul>
 *   <li>POST /api/v1/accounting-events - SVC_GL_POST (service accounts) or GL_MANAGE. 201 = posted, 200 = already posted.</li>
 *   <li>GET  /api/v1/accounts, /journals/{id}, /trial-balance - SVC_READ or GL_VIEW.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class GlApiController {

    private final AccountingEventService eventService;
    private final AccountService accountService;
    private final JournalService journalService;
    private final ReportService reportService;

    public GlApiController(AccountingEventService eventService, AccountService accountService,
                           JournalService journalService, ReportService reportService) {
        this.eventService = eventService;
        this.accountService = accountService;
        this.journalService = journalService;
        this.reportService = reportService;
    }

    @PostMapping("/accounting-events")
    @PreAuthorize("hasAnyRole('SVC_GL_POST', 'GL_MANAGE')")
    public ResponseEntity<AccountingEventResult> post(@Valid @RequestBody AccountingEventRequest request) {
        AccountingEventResult result = eventService.process(request);
        return ResponseEntity.status(result.duplicate() ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    @GetMapping("/accounts")
    public List<AccountDto> accounts(@RequestParam(name = "entityId") Long entityId) {
        return accountService.accountsOf(entityId).stream().map(AccountDto::of).toList();
    }

    @GetMapping("/journals/{id}")
    public JournalDto journal(@PathVariable("id") Long id) {
        return JournalDto.of(journalService.get(id));
    }

    @GetMapping("/trial-balance")
    public TrialBalanceDto trialBalance(@RequestParam(name = "entityId") Long entityId,
                                        @RequestParam(name = "currency", defaultValue = "USD") String currency,
                                        @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to == null ? LocalDate.now() : to;
        return TrialBalanceDto.of(entityId, currency, from, end, reportService.trialBalance(entityId, currency, from, end));
    }
}
