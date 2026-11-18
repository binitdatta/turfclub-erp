package com.rollingstone.turfclub.core.api;

import java.time.YearMonth;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.core.api.CoreApiDtos.AddressDto;
import com.rollingstone.turfclub.core.api.CoreApiDtos.CalendarDayDto;
import com.rollingstone.turfclub.core.api.CoreApiDtos.LegalEntityDto;
import com.rollingstone.turfclub.core.api.CoreApiDtos.PageDto;
import com.rollingstone.turfclub.core.api.CoreApiDtos.PartyDto;
import com.rollingstone.turfclub.core.api.CoreApiDtos.RefValueDto;
import com.rollingstone.turfclub.core.api.CoreApiDtos.VenueDto;
import com.rollingstone.turfclub.core.domain.Party;
import com.rollingstone.turfclub.core.domain.PartyStatus;
import com.rollingstone.turfclub.core.domain.PartyType;
import com.rollingstone.turfclub.core.service.CalendarService;
import com.rollingstone.turfclub.core.service.LegalEntityService;
import com.rollingstone.turfclub.core.service.PartyService;
import com.rollingstone.turfclub.core.service.VenueService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Read API used by other services and (later) the LangGraph chatbot.
 * Bearer token from Keycloak (client credentials); GET requires SVC_READ or CORE_VIEW
 * (enforced by the shared /api/** security chain).
 *
 * <pre>
 * TOKEN=$(curl -s -d grant_type=client_credentials -d client_id=svc-chatbot -d client_secret=svc-chatbot-secret \
 *   http://localhost:8080/realms/turfclub/protocol/openid-connect/token | jq -r .access_token)
 * curl -H "Authorization: Bearer $TOKEN" http://localhost:8101/api/v1/parties?q=blue
 * </pre>
 */
@RestController
@RequestMapping("/api/v1")
public class CoreApiController {

    private static final Logger log = LoggerFactory.getLogger(CoreApiController.class);

    private final LegalEntityService legalEntityService;
    private final VenueService venueService;
    private final PartyService partyService;
    private final CalendarService calendarService;
    private final RefDataService refDataService;

    public CoreApiController(LegalEntityService legalEntityService, VenueService venueService, PartyService partyService,
                             CalendarService calendarService, RefDataService refDataService) {
        this.legalEntityService = legalEntityService;
        this.venueService = venueService;
        this.partyService = partyService;
        this.calendarService = calendarService;
        this.refDataService = refDataService;
    }

    @GetMapping("/legal-entities")
    public List<LegalEntityDto> legalEntities() {
        return legalEntityService.all().stream().map(LegalEntityDto::of).toList();
    }

    @GetMapping("/venues")
    public List<VenueDto> venues() {
        return venueService.all().stream().map(VenueDto::of).toList();
    }

    @GetMapping("/parties")
    public PageDto<PartyDto> parties(@RequestParam(name = "q", required = false) String q,
                                     @RequestParam(name = "type", required = false) PartyType type,
                                     @RequestParam(name = "status", required = false) PartyStatus status,
                                     @RequestParam(name = "page", defaultValue = "0") int page,
                                     @RequestParam(name = "size", defaultValue = "25") int size) {
        PageRequest request = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 200)), Sort.by("displayName"));
        Page<Party> result = partyService.search(q, type, status, request);
        List<PartyDto> content = result.getContent().stream().map(p -> PartyDto.of(p, List.of())).toList();
        return new PageDto<>(content, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/parties/{id}")
    public PartyDto party(@PathVariable("id") Long id) {
        Party party = partyService.get(id);
        List<AddressDto> addresses = partyService.addresses(id).stream().map(AddressDto::of).toList();
        return PartyDto.of(party, addresses);
    }

    /** Body of POST /api/v1/parties/{id}/status. */
    public record PartyStatusRequest(@NotNull(message = "status is required") PartyStatus status,
                                     @NotBlank(message = "reason is required") @Size(max = 500) String reason,
                                     Long versionNo) {
    }

    /**
     * Places or lifts an account hold: BLOCKED / ACTIVE / INACTIVE. Needs SVC_ACCOUNT_HOLD (the AI Collections
     * Officer's service account, only after an AR manager approved it in the workforce inbox) or CORE_MANAGE.
     */
    @PostMapping("/parties/{id}/status")
    @PreAuthorize("hasAnyRole('SVC_ACCOUNT_HOLD', 'CORE_MANAGE')")
    public PartyDto changeStatus(@PathVariable("id") Long id, @Valid @RequestBody PartyStatusRequest request) {
        log.info("Party {} status -> {} by {}: {}", id, request.status(), ActorContext.currentActor(), request.reason());
        Party party = partyService.changeStatus(id, request.status(), request.versionNo());
        return PartyDto.of(party, partyService.addresses(id).stream().map(AddressDto::of).toList());
    }

    @GetMapping("/reference-data/{domainCode}")
    public List<RefValueDto> referenceData(@PathVariable("domainCode") String domainCode) {
        return refDataService.options(domainCode).stream().map(RefValueDto::of).toList();
    }

    @GetMapping("/calendar")
    public List<CalendarDayDto> calendar(@RequestParam(name = "venueId") Long venueId,
                                         @RequestParam(name = "month", required = false) String month) {
        YearMonth ym = month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month);
        return calendarService.month(venueId, ym).stream().map(CalendarDayDto::of).toList();
    }
}
