package com.rollingstone.turfclub.horse.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseOwnership;

/** Stable JSON shapes of the horse registry API (entities are never serialised directly). */
public final class HorseApiDtos {

    private HorseApiDtos() {
    }

    public record HorseSummaryDto(Long id, String registrationNo, String registeredName, LocalDate birthDate,
                                  String sex, String breed, String color, String countryOfBirth, String status,
                                  Long sireId, Long damId) {
        public static HorseSummaryDto of(Horse h) {
            return new HorseSummaryDto(h.getId(), h.getRegistrationNo(), h.getRegisteredName(), h.getBirthDate(),
                    h.getSex(), h.getBreed(), h.getColor(), h.getCountryOfBirth(), h.getStatus(),
                    h.getSire() == null ? null : h.getSire().getId(), h.getDam() == null ? null : h.getDam().getId());
        }
    }

    public record OwnerShareDto(Long partyId, String owner, BigDecimal ownershipPct, LocalDate effectiveFrom,
                                LocalDate effectiveTo) {
        public static OwnerShareDto of(HorseOwnership o) {
            return new OwnerShareDto(o.getOwner().getId(), o.getOwner().getLabel(), o.getOwnershipPct(),
                    o.getEffectiveFrom(), o.getEffectiveTo());
        }
    }

    public record HorseDetailDto(HorseSummaryDto horse, String sire, String dam, List<OwnerShareDto> owners,
                                 BigDecimal ownershipTotal, LocalDateTime withdrawnUntil) {
    }

    public record PageDto<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}
