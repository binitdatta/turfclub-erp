package com.rollingstone.turfclub.membership.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.membership.domain.ClubMember;
import com.rollingstone.turfclub.membership.domain.MembershipRenewal;
import com.rollingstone.turfclub.membership.service.MemberService;
import com.rollingstone.turfclub.membership.service.RenewalService;
import com.rollingstone.turfclub.membership.service.RenewalService.RenewalFilter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Membership lifecycle (used by Iris, the AI Membership Officer).
 * <ul>
 *   <li>GET /api/v1/members/expiring?days=30 - ACTIVE members whose membership expires within the window.
 *       SVC_READ or MEMBERSHIP_VIEW.</li>
 *   <li>GET /api/v1/renewals?status=&amp;from=&amp;to= - renewals (period start between from and to) with their member,
 *       latest 500. SVC_READ or MEMBERSHIP_VIEW.</li>
 *   <li>POST /api/v1/members/{id}/suspend - ACTIVE -&gt; SUSPENDED through the same service method as the screen.
 *       Needs SVC_MEMBER_SUSPEND (the AI's service account, only after a membership manager approved it in the
 *       workforce inbox) or MEMBERSHIP_MANAGE. Reinstating stays a person's job on the screen.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class MemberLifecycleApiController {

    private static final Logger log = LoggerFactory.getLogger(MemberLifecycleApiController.class);

    public record MemberRowDto(Long id, String memberNumber, Long partyId, String name, String email, String plan, String planName,
                               BigDecimal annualFee, String currency, LocalDate joinedOn, LocalDate expiresOn, String status,
                               Long versionNo) {
        static MemberRowDto of(ClubMember m) {
            return new MemberRowDto(m.getId(), m.getMemberNumber(), m.getParty().getId(), m.getParty().getDisplayName(),
                    m.getParty().getEmail(), m.getPlan().getCode(), m.getPlan().getName(), m.getPlan().getAnnualFee(),
                    m.getPlan().getCurrency(), m.getJoinedOn(), m.getExpiresOn(), m.getStatus(), m.getVersionNo());
        }
    }

    public record RenewalRowDto(Long id, String reference, LocalDate periodStart, LocalDate periodEnd, BigDecimal fee, String status,
                                MemberRowDto member) {
        static RenewalRowDto of(MembershipRenewal r) {
            return new RenewalRowDto(r.getId(), r.getReference(), r.getPeriodStart(), r.getPeriodEnd(), r.getFeeAmount(), r.getStatus(),
                    MemberRowDto.of(r.getMember()));
        }
    }

    /** Body of POST /api/v1/members/{id}/suspend. */
    public record SuspendRequest(@NotBlank(message = "reason is required") @Size(max = 500) String reason, Long versionNo) {
    }

    private final MemberService members;
    private final RenewalService renewals;

    public MemberLifecycleApiController(MemberService members, RenewalService renewals) {
        this.members = members;
        this.renewals = renewals;
    }

    @GetMapping("/members/expiring")
    @Transactional(readOnly = true)
    public List<MemberRowDto> expiring(@RequestParam(name = "days", defaultValue = "30") int days) {
        return members.expiringWithin(Math.max(0, Math.min(days, 366))).stream().map(MemberRowDto::of).toList();
    }

    @GetMapping("/renewals")
    @Transactional(readOnly = true)
    public List<RenewalRowDto> renewals(@RequestParam(name = "status", required = false) String status,
                                        @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        String s = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        return renewals.search(new RenewalFilter(null, s, from, to), PageRequest.of(0, 500, Sort.by("periodStart").descending()))
                .getContent().stream().map(RenewalRowDto::of).toList();
    }

    @PostMapping("/members/{id}/suspend")
    @PreAuthorize("hasAnyRole('SVC_MEMBER_SUSPEND', 'MEMBERSHIP_MANAGE')")
    @Transactional
    public MemberRowDto suspend(@PathVariable("id") Long id, @Valid @RequestBody SuspendRequest request) {
        log.info("Member {} suspended by {}: {}", id, ActorContext.currentActor(), request.reason());
        members.suspend(id, request.versionNo());
        return MemberRowDto.of(members.get(id));
    }
}
