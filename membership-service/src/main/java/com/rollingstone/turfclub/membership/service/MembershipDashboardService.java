package com.rollingstone.turfclub.membership.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.membership.domain.MemberStatus;
import com.rollingstone.turfclub.membership.domain.MembershipRenewal;
import com.rollingstone.turfclub.membership.domain.RenewalStatus;
import com.rollingstone.turfclub.membership.repository.ClubMemberRepository;
import com.rollingstone.turfclub.membership.repository.MembershipRenewalRepository;

@Service
@Transactional(readOnly = true)
public class MembershipDashboardService {

    public record Stat(String label, long value, String icon, String link) {
    }

    private final ClubMemberRepository memberRepository;
    private final MembershipRenewalRepository renewalRepository;
    private final MembershipSettings settings;

    public MembershipDashboardService(ClubMemberRepository memberRepository, MembershipRenewalRepository renewalRepository,
                                      MembershipSettings settings) {
        this.memberRepository = memberRepository;
        this.renewalRepository = renewalRepository;
        this.settings = settings;
    }

    public List<Stat> stats() {
        List<Stat> stats = new ArrayList<>();
        stats.add(new Stat("Active members", memberRepository.countByStatus(MemberStatus.ACTIVE.name()), "bi-people", "/members?status=ACTIVE"));
        stats.add(new Stat("Applications", memberRepository.countByStatus(MemberStatus.APPLIED.name()), "bi-person-plus", "/members?status=APPLIED"));
        stats.add(new Stat("Expiring in 30 days", memberRepository.findActiveExpiringBy(settings.today().plusDays(30)).size(), "bi-hourglass-split", "/members?status=ACTIVE"));
        stats.add(new Stat("Renewals due", renewalRepository.countByStatus(RenewalStatus.DUE.name()), "bi-arrow-repeat", "/renewals?status=DUE"));
        stats.add(new Stat("Invoiced, unpaid", renewalRepository.countByStatus(RenewalStatus.INVOICED.name()), "bi-receipt", "/renewals?status=INVOICED"));
        stats.add(new Stat("Expired / suspended", memberRepository.countByStatus(MemberStatus.EXPIRED.name())
                + memberRepository.countByStatus(MemberStatus.SUSPENDED.name()), "bi-person-x", "/members?status=EXPIRED"));
        return stats;
    }

    public List<MembershipRenewal> due() {
        return renewalRepository.findDue();
    }
}
