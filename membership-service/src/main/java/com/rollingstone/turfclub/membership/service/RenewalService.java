package com.rollingstone.turfclub.membership.service;

import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.membership.domain.ClubMember;
import com.rollingstone.turfclub.membership.domain.MemberStatus;
import com.rollingstone.turfclub.membership.domain.MembershipRenewal;
import com.rollingstone.turfclub.membership.domain.RenewalStatus;
import com.rollingstone.turfclub.membership.repository.ClubMemberRepository;
import com.rollingstone.turfclub.membership.repository.MembershipRenewalRepository;

/**
 * Membership years. "Generate renewals due" raises a DUE renewal (next year, current plan fee) for every ACTIVE member
 * whose membership ends within RENEWAL_LEAD_DAYS. Invoicing posts MEMBERSHIP_FEE (Dr AR members / Cr membership fees)
 * and extends the membership to the end of the period (an EXPIRED member becomes ACTIVE again); waiving extends it
 * without a charge; marking paid posts MEMBERSHIP_RECEIPT (Dr bank / Cr AR members). The daily expiry job moves
 * members whose membership has ended to EXPIRED.
 */
@Service
@Transactional(readOnly = true)
public class RenewalService {

    private static final Logger log = LoggerFactory.getLogger(RenewalService.class);

    public record RenewalFilter(String q, String status, LocalDate from, LocalDate to) {
    }

    private final MembershipRenewalRepository repository;
    private final ClubMemberRepository memberRepository;
    private final MembershipSettings settings;
    private final AccountingEventPublisher publisher;
    private final TransactionTemplate tx;

    public RenewalService(MembershipRenewalRepository repository, ClubMemberRepository memberRepository,
                          MembershipSettings settings, AccountingEventPublisher publisher,
                          PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.memberRepository = memberRepository;
        this.settings = settings;
        this.publisher = publisher;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Page<MembershipRenewal> search(RenewalFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<MembershipRenewal> export(RenewalFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public List<MembershipRenewal> ofMember(Long memberId) {
        return repository.findByMember(memberId);
    }

    /** Raises DUE renewals for members expiring within the lead time; returns how many. */
    @Transactional
    public int generateDue() {
        LocalDate today = settings.today();
        int raised = 0;
        for (ClubMember candidate : memberRepository.findActiveExpiringBy(today.plusDays(366))) {
            ClubMember member = memberRepository.lockById(candidate.getId()).orElseThrow();
            int lead = settings.renewalLeadDays(member.getPlan().getEntity().getId());
            if (member.getExpiresOn().isAfter(today.plusDays(lead))) {
                continue;
            }
            if (nextRenewal(member) == null) {
                raised++;
            }
        }
        return raised;
    }

    /** Raises the next DUE renewal of one member (ACTIVE, SUSPENDED or EXPIRED); null when one already exists. */
    @Transactional(propagation = Propagation.MANDATORY)
    public MembershipRenewal nextRenewal(ClubMember member) {
        if (member.is(MemberStatus.APPLIED) || member.is(MemberStatus.CANCELLED)) {
            throw new IllegalStateException("A " + member.getStatus() + " membership is not renewed.");
        }
        LocalDate start = member.getExpiresOn() == null ? settings.today() : member.getExpiresOn().plusDays(1);
        if (member.is(MemberStatus.EXPIRED) && start.isBefore(settings.today())) {
            start = settings.today(); // a lapsed member restarts from today
        }
        LocalDate startDay = start;
        boolean exists = repository.findByMember(member.getId()).stream()
                .anyMatch(r -> !r.getPeriodEnd().isBefore(startDay));
        if (exists) {
            return null;
        }
        MembershipRenewal renewal = new MembershipRenewal();
        renewal.setMember(member);
        renewal.setPeriodStart(start);
        renewal.setPeriodEnd(start.plusYears(1).minusDays(1));
        renewal.setFeeAmount(member.getPlan().getAnnualFee());
        renewal.setStatus(RenewalStatus.DUE.name());
        return repository.save(renewal);
    }

    @Transactional
    public MembershipRenewal renewNow(Long memberId) {
        ClubMember member = memberRepository.lockById(memberId).orElseThrow(() -> new NotFoundException("Member " + memberId));
        MembershipRenewal renewal = nextRenewal(member);
        if (renewal == null) {
            throw new IllegalStateException("The next membership year is already raised - see the renewals below.");
        }
        return renewal;
    }

    @Transactional
    public MembershipRenewal invoice(Long id, Long expectedVersion) {
        MembershipRenewal renewal = lock(id, expectedVersion);
        return invoiceLocked(renewal);
    }

    /** Invoices every DUE renewal; returns how many. */
    @Transactional
    public int invoiceAllDue() {
        int invoiced = 0;
        for (Long id : repository.findDueIds()) {
            invoiceLocked(repository.lockById(id).orElseThrow());
            invoiced++;
        }
        return invoiced;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public MembershipRenewal invoiceLocked(MembershipRenewal renewal) {
        if (!renewal.is(RenewalStatus.DUE)) {
            throw new IllegalStateException("Only a DUE renewal can be invoiced.");
        }
        ClubMember member = memberRepository.lockById(renewal.getMember().getId()).orElseThrow();
        if (member.is(MemberStatus.CANCELLED) || member.is(MemberStatus.APPLIED)) {
            throw new IllegalStateException("The membership is " + member.getStatus() + " - activate it first.");
        }
        renewal.setStatus(RenewalStatus.INVOICED.name());
        repository.save(renewal);
        extend(member, renewal);
        publishFee(member, renewal);
        return renewal;
    }

    /** First year at activation: raised straight as INVOICED. */
    @Transactional(propagation = Propagation.MANDATORY)
    public MembershipRenewal firstYear(ClubMember member) {
        MembershipRenewal renewal = new MembershipRenewal();
        renewal.setMember(member);
        renewal.setPeriodStart(member.getJoinedOn());
        renewal.setPeriodEnd(member.getJoinedOn().plusYears(1).minusDays(1));
        renewal.setFeeAmount(member.getPlan().getAnnualFee());
        renewal.setStatus(RenewalStatus.INVOICED.name());
        renewal = repository.save(renewal);
        member.setExpiresOn(renewal.getPeriodEnd());
        publishFee(member, renewal);
        return renewal;
    }

    private void publishFee(ClubMember member, MembershipRenewal renewal) {
        if (renewal.getFeeAmount().signum() > 0) {
            publisher.publish(member.getPlan().getEntity().getId(), "MEMBERSHIP_FEE", renewal.getReference(), settings.today(),
                    member.getPlan().getCurrency(), renewal.getFeeAmount(), member.getParty().getId(),
                    "Membership " + member.getPlan().getCode() + " " + renewal.getPeriodStart() + " - " + renewal.getPeriodEnd()
                            + " " + member.getLabel());
        }
    }

    @Transactional
    public MembershipRenewal waive(Long id, Long expectedVersion) {
        MembershipRenewal renewal = lock(id, expectedVersion);
        if (!renewal.is(RenewalStatus.DUE)) {
            throw new IllegalStateException("Only a DUE renewal can be waived.");
        }
        ClubMember member = memberRepository.lockById(renewal.getMember().getId()).orElseThrow();
        if (member.is(MemberStatus.CANCELLED) || member.is(MemberStatus.APPLIED)) {
            throw new IllegalStateException("The membership is " + member.getStatus() + ".");
        }
        renewal.setStatus(RenewalStatus.WAIVED.name());
        repository.save(renewal);
        extend(member, renewal);
        return renewal;
    }

    @Transactional
    public MembershipRenewal markPaid(Long id, Long expectedVersion) {
        MembershipRenewal renewal = lock(id, expectedVersion);
        if (!renewal.is(RenewalStatus.INVOICED)) {
            throw new IllegalStateException("Only an INVOICED renewal can be marked paid.");
        }
        renewal.setStatus(RenewalStatus.PAID.name());
        repository.save(renewal);
        ClubMember member = renewal.getMember();
        if (renewal.getFeeAmount().signum() > 0) {
            publisher.publish(member.getPlan().getEntity().getId(), "MEMBERSHIP_RECEIPT", renewal.getReference() + "-P",
                    settings.today(), member.getPlan().getCurrency(), renewal.getFeeAmount(), member.getParty().getId(),
                    "Membership fee received " + member.getLabel() + " (" + renewal.getReference() + ")");
        }
        return renewal;
    }

    @Transactional
    public void delete(Long id, Long expectedVersion) {
        MembershipRenewal renewal = lock(id, expectedVersion);
        if (!renewal.is(RenewalStatus.DUE)) {
            throw new IllegalStateException("Only a DUE renewal can be deleted.");
        }
        repository.delete(renewal);
    }

    private void extend(ClubMember member, MembershipRenewal renewal) {
        if (member.getExpiresOn() == null || member.getExpiresOn().isBefore(renewal.getPeriodEnd())) {
            member.setExpiresOn(renewal.getPeriodEnd());
        }
        if (member.is(MemberStatus.EXPIRED)) {
            member.setStatus(MemberStatus.ACTIVE.name());
        }
        memberRepository.save(member);
    }

    /** Every night: ACTIVE members past their expiry date become EXPIRED (one transaction each). */
    @Scheduled(cron = "${turfclub.membership.expiry-cron:0 15 1 * * *}", zone = "UTC")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void expireLapsed() {
        ActorContext.runAs("system:membership-expiry", () -> {
            LocalDate today = settings.today();
            List<Long> lapsed;
            try {
                lapsed = memberRepository.findLapsed(today);
            } catch (RuntimeException ex) {
                log.warn("Membership expiry skipped: {}", ex.getMessage());
                return;
            }
            int expired = 0;
            for (Long id : lapsed) {
                try {
                    Boolean done = tx.execute(status -> {
                        ClubMember member = memberRepository.lockById(id).orElseThrow();
                        if (!member.is(MemberStatus.ACTIVE) || member.getExpiresOn() == null || !member.getExpiresOn().isBefore(today)) {
                            return Boolean.FALSE;
                        }
                        member.setStatus(MemberStatus.EXPIRED.name());
                        memberRepository.save(member);
                        return Boolean.TRUE;
                    });
                    if (Boolean.TRUE.equals(done)) {
                        expired++;
                    }
                } catch (RuntimeException ex) {
                    log.warn("Member {} could not be expired: {}", id, ex.getMessage());
                }
            }
            if (expired > 0) {
                log.info("{} membership(s) expired", expired);
            }
        });
    }

    /** Runs the expiry now (Members screen button); returns how many expired. */
    @Transactional
    public int expireNow() {
        LocalDate today = settings.today();
        int expired = 0;
        for (Long id : memberRepository.findLapsed(today)) {
            ClubMember member = memberRepository.lockById(id).orElseThrow();
            if (member.is(MemberStatus.ACTIVE) && member.getExpiresOn() != null && member.getExpiresOn().isBefore(today)) {
                member.setStatus(MemberStatus.EXPIRED.name());
                memberRepository.save(member);
                expired++;
            }
        }
        return expired;
    }

    private MembershipRenewal lock(Long id, Long expectedVersion) {
        MembershipRenewal renewal = repository.lockById(id).orElseThrow(() -> new NotFoundException("Renewal " + id));
        renewal.assertVersion(expectedVersion);
        return renewal;
    }

    private Specification<MembershipRenewal> spec(RenewalFilter f) {
        return Specs.<MembershipRenewal>all()
                .and(Specs.containsAny(f.q(), "member.memberNumber", "member.party.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("periodStart", f.from()))
                .and(Specs.dateTo("periodStart", f.to()));
    }
}
