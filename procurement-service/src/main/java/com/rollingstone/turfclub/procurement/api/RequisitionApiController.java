package com.rollingstone.turfclub.procurement.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.procurement.domain.PurchaseRequisition;
import com.rollingstone.turfclub.procurement.domain.RequisitionLine;
import com.rollingstone.turfclub.procurement.service.RequisitionService;
import com.rollingstone.turfclub.procurement.service.RequisitionService.RequisitionFilter;
import com.rollingstone.turfclub.procurement.service.RequisitionService.RequisitionRequest;

import jakarta.validation.Valid;

/**
 * Purchase requisitions over REST (bearer tokens).
 * <ul>
 *   <li>GET /api/v1/requisitions?status= (latest 200, with lines) and /api/v1/requisitions/{id} - SVC_READ or PROCUREMENT_VIEW</li>
 *   <li>POST /api/v1/requisitions - creates a requisition with its lines and SUBMITS it for a buyer's approval. Needs
 *       SVC_REQUISITION_CREATE (the AI Stores Replenisher's service account) or PROCUREMENT_MANAGE. The requisition is
 *       audited as created by the caller (service-account-ai-replenisher), and it is approved and ordered in the
 *       procurement UI exactly like one raised by a person.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class RequisitionApiController {

    public record RequisitionLineDto(int lineNo, Long itemId, String sku, String description, String uom, BigDecimal quantity,
                                     BigDecimal estimatedUnitCost, BigDecimal estimatedTotal, LocalDate neededBy) {
        static RequisitionLineDto of(RequisitionLine l) {
            return new RequisitionLineDto(l.getLineNo(), l.getItem().getId(), l.getItem().getSku(), l.getItem().getDescription(),
                    l.getItem().getUom(), l.getQuantity(), l.getEstimatedUnitCost(), l.getEstimatedTotal(), l.getNeededBy());
        }
    }

    public record RequisitionDto(Long id, String requisitionNo, Long entityId, Long requesterPartyId, String requester, LocalDate requestedOn,
                                 String status, BigDecimal estimatedTotal, String createdBy, LocalDateTime createdAt, Long versionNo,
                                 List<RequisitionLineDto> lines) {
    }

    private final RequisitionService requisitions;

    public RequisitionApiController(RequisitionService requisitions) {
        this.requisitions = requisitions;
    }

    @GetMapping("/requisitions")
    public List<RequisitionDto> requisitions(@RequestParam(name = "status", required = false) String status) {
        return requisitions.search(new RequisitionFilter(null, status, null, null), PageRequest.of(0, 200, Sort.by("id").descending()))
                .getContent().stream().map(this::dto).toList();
    }

    @GetMapping("/requisitions/{id}")
    public RequisitionDto requisition(@PathVariable("id") Long id) {
        return dto(requisitions.get(id));
    }

    @PostMapping("/requisitions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('SVC_REQUISITION_CREATE', 'PROCUREMENT_MANAGE')")
    public RequisitionDto create(@Valid @RequestBody RequisitionRequest request) {
        return dto(requisitions.createSubmitted(request));
    }

    private RequisitionDto dto(PurchaseRequisition r) {
        List<RequisitionLine> lines = requisitions.lines(r.getId());
        return new RequisitionDto(r.getId(), r.getRequisitionNo(), r.getEntityId(), r.getRequester().getId(), r.getRequester().getDisplayName(),
                r.getRequestedOn(), r.getStatus(), requisitions.estimatedTotal(lines), r.getCreatedBy(), r.getCreatedAt(), r.getVersionNo(),
                lines.stream().map(RequisitionLineDto::of).toList());
    }
}
