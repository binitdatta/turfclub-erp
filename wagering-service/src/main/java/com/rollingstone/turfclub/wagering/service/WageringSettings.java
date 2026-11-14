package com.rollingstone.turfclub.wagering.service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.wagering.domain.BetType;

/**
 * Wagering configuration: takeout and minimum stake come from the fee schedule (Admin > Fees,
 * WAGERING / TAKEOUT_&lt;BET TYPE&gt;, MIN_STAKE); service settings from turfclub.wagering.*.
 * {@code ${@wagering.canSell(authentication)}} is used by the ticket-sales API.
 */
@Component("wagering")
public class WageringSettings {

    public static final BigDecimal DEFAULT_TAKEOUT = new BigDecimal("16.000");
    public static final BigDecimal DEFAULT_MIN_STAKE = new BigDecimal("2.00");

    private final FeeService fees;
    private final List<String> salesClients;
    private final String paymentClient;

    public WageringSettings(FeeService fees,
                            @Value("${turfclub.wagering.sales-clients:service-account-svc-wagering}") String salesClients,
                            @Value("${turfclub.wagering.payment-client:service-account-svc-prizes}") String paymentClient) {
        this.fees = fees;
        this.salesClients = Arrays.stream(salesClients.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.paymentClient = paymentClient;
    }

    public BigDecimal takeoutPct(Long entityId, BetType type) {
        return fees.activeFee(entityId, "TAKEOUT_" + type.name()).map(FeeSchedule::getAmount)
                .map(a -> a.setScale(3)).orElse(DEFAULT_TAKEOUT);
    }

    public String currency(Long entityId) {
        return fees.activeFee(entityId, "MIN_STAKE").map(FeeSchedule::getCurrency).orElse("USD");
    }

    public BigDecimal minStake(Long entityId) {
        return fees.activeFee(entityId, "MIN_STAKE").map(FeeSchedule::getAmount).orElse(DEFAULT_MIN_STAKE);
    }

    /** Tote users (WAGERING_MANAGE) or an authorised sales channel's service account (turfclub.wagering.sales-clients). */
    public boolean canSell(Authentication authentication) {
        return authentication != null && (hasRole(authentication, "ROLE_WAGERING_MANAGE")
                || salesClients.contains(authentication.getName()));
    }

    /** Tote users or prizes-settlement-service, which pays winning tickets (turfclub.wagering.payment-client). */
    public boolean canMarkPaid(Authentication authentication) {
        return authentication != null && (hasRole(authentication, "ROLE_WAGERING_MANAGE")
                || paymentClient.equals(authentication.getName()));
    }

    private static boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }

    public List<String> getSalesClients() { return salesClients; }
}
