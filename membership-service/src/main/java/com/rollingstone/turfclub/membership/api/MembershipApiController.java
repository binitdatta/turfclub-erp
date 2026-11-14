package com.rollingstone.turfclub.membership.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.membership.domain.ClubMember;
import com.rollingstone.turfclub.membership.domain.MemberDependent;
import com.rollingstone.turfclub.membership.domain.MembershipPlan;
import com.rollingstone.turfclub.membership.domain.MembershipRenewal;
import com.rollingstone.turfclub.membership.service.MemberService;
import com.rollingstone.turfclub.membership.service.MemberService.MemberFilter;
import com.rollingstone.turfclub.membership.service.MemberService.Standing;
import com.rollingstone.turfclub.membership.service.PlanService;
import com.rollingstone.turfclub.membership.service.RenewalService;

/**
 * Membership REST API (bearer tokens; GET needs SVC_READ or MEMBERSHIP_VIEW).
 * <ul>
 *   <li>GET /api/v1/plans</li>
 *   <li>GET /api/v1/members?q=&amp;status= (first 50)</li>
 *   <li>GET /api/v1/members/{id} - with dependents and renewals</li>
 *   <li>GET /api/v1/members/standing?memberId= | ?partyId= - may this member (or dependent) book and charge today?
 *       Used by hospitality-service.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class MembershipApiController {

    public record PlanDto(Long id, String entity, String code, String name, BigDecimal annualFee, String currency, int maxGuests) {
        static PlanDto of(MembershipPlan p) {
            return new PlanDto(p.getId(), p.getEntity().getCode(), p.getCode(), p.getName(), p.getAnnualFee(), p.getCurrency(),
                    p.getMaxGuests() == null ? 0 : p.getMaxGuests().intValue());
        }
    }

    public record MemberDto(Long id, String memberNumber, Long partyId, String name, String email, String plan, int maxGuests,
                            LocalDate joinedOn, LocalDate expiresOn, String status) {
        static MemberDto of(ClubMember m) {
            return new MemberDto(m.getId(), m.getMemberNumber(), m.getParty().getId(), m.getParty().getDisplayName(),
                    m.getParty().getEmail(), m.getPlan().getCode(),
                    m.getPlan().getMaxGuests() == null ? 0 : m.getPlan().getMaxGuests().intValue(),
                    m.getJoinedOn(), m.getExpiresOn(), m.getStatus());
        }
    }

    public record DependentDto(Long partyId, String name, String relationship, LocalDate accessUntil) {
        static DependentDto of(MemberDependent d) {
            return new DependentDto(d.getDependent().getId(), d.getDependent().getDisplayName(), d.getRelationship(), d.getAccessUntil());
        }
    }

    public record RenewalDto(Long id, LocalDate periodStart, LocalDate periodEnd, BigDecimal fee, String status) {
        static RenewalDto of(MembershipRenewal r) {
            return new RenewalDto(r.getId(), r.getPeriodStart(), r.getPeriodEnd(), r.getFeeAmount(), r.getStatus());
        }
    }

    public record MemberDetailDto(MemberDto member, List<DependentDto> dependents, List<RenewalDto> renewals) {
    }

    public record StandingDto(Long memberId, String memberNumber, Long memberPartyId, String name, String plan, int maxGuests,
                              LocalDate expiresOn, String status, boolean inGoodStanding, Long dependentPartyId,
                              String dependentName, List<String> reasons) {
    }

    private final MemberService memberService;
    private final PlanService planService;
    private final RenewalService renewalService;

    public MembershipApiController(MemberService memberService, PlanService planService, RenewalService renewalService) {
        this.memberService = memberService;
        this.planService = planService;
        this.renewalService = renewalService;
    }

    @GetMapping("/plans")
    public List<PlanDto> plans() {
        return planService.all().stream().map(PlanDto::of).toList();
    }

    @GetMapping("/members")
    public List<MemberDto> members(@RequestParam(name = "q", required = false) String q,
                                   @RequestParam(name = "status", required = false) String status) {
        return memberService.search(new MemberFilter(q, status, null), PageRequest.of(0, 50, Sort.by("memberNumber")))
                .getContent().stream().map(MemberDto::of).toList();
    }

    @GetMapping("/members/{id}")
    public MemberDetailDto member(@PathVariable("id") Long id) {
        return new MemberDetailDto(MemberDto.of(memberService.get(id)),
                memberService.dependents(id).stream().map(DependentDto::of).toList(),
                renewalService.ofMember(id).stream().map(RenewalDto::of).toList());
    }

    @GetMapping("/members/standing")
    public StandingDto standing(@RequestParam(name = "memberId", required = false) Long memberId,
                                @RequestParam(name = "partyId", required = false) Long partyId) {
        Standing s = memberService.standing(memberId, partyId);
        ClubMember m = s.member();
        return new StandingDto(m.getId(), m.getMemberNumber(), m.getParty().getId(), m.getParty().getDisplayName(),
                m.getPlan().getCode(), m.getPlan().getMaxGuests() == null ? 0 : m.getPlan().getMaxGuests().intValue(),
                m.getExpiresOn(), m.getStatus(), s.inGoodStanding(),
                s.dependent() == null ? null : s.dependent().getDependent().getId(),
                s.dependent() == null ? null : s.dependent().getDependent().getDisplayName(), s.reasons());
    }
}
