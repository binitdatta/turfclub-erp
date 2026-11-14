package com.rollingstone.turfclub.core.api;

import java.time.LocalDate;
import java.util.List;

import com.rollingstone.turfclub.common.refdata.RefValue;
import com.rollingstone.turfclub.core.domain.BusinessCalendarDay;
import com.rollingstone.turfclub.core.domain.LegalEntity;
import com.rollingstone.turfclub.core.domain.Party;
import com.rollingstone.turfclub.core.domain.PartyAddress;
import com.rollingstone.turfclub.core.domain.Venue;

/** Response records for the core REST API (hand-written mappers, no entities leak out). */
public final class CoreApiDtos {

    private CoreApiDtos() {
    }

    public record LegalEntityDto(Long id, String code, String name, String taxIdentifier, String baseCurrency, boolean active) {
        public static LegalEntityDto of(LegalEntity e) {
            return new LegalEntityDto(e.getId(), e.getCode(), e.getName(), e.getTaxIdentifier(), e.getBaseCurrency(),
                    Boolean.TRUE.equals(e.getActive()));
        }
    }

    public record VenueDto(Long id, Long entityId, String entityCode, String code, String name, String timezone, String address) {
        public static VenueDto of(Venue v) {
            return new VenueDto(v.getId(), v.getEntity().getId(), v.getEntity().getCode(), v.getCode(), v.getName(),
                    v.getTimezoneName(), v.getAddress());
        }
    }

    public record AddressDto(Long id, String type, String line1, String city, String region, String postalCode,
                             String countryCode, boolean primary) {
        public static AddressDto of(PartyAddress a) {
            return new AddressDto(a.getId(), a.getAddressType(), a.getLine1(), a.getCity(), a.getRegion(),
                    a.getPostalCode(), a.getCountryCode(), Boolean.TRUE.equals(a.getPrimaryAddress()));
        }
    }

    public record PartyDto(Long id, String type, String displayName, String externalRef, String email, String phone,
                           String status, List<AddressDto> addresses) {
        public static PartyDto of(Party p, List<AddressDto> addresses) {
            return new PartyDto(p.getId(), p.getPartyType(), p.getDisplayName(), p.getExternalRef(), p.getEmail(),
                    p.getPhone(), p.getStatus(), addresses);
        }
    }

    public record RefValueDto(String key, String label, int sortOrder) {
        public static RefValueDto of(RefValue v) {
            return new RefValueDto(v.getValueKey(), v.getValueLabel(), v.getSortOrder() == null ? 0 : v.getSortOrder());
        }
    }

    public record CalendarDayDto(LocalDate date, boolean open, String notes) {
        public static CalendarDayDto of(BusinessCalendarDay d) {
            return new CalendarDayDto(d.getBusinessDate(), Boolean.TRUE.equals(d.getOpenForBusiness()), d.getNotes());
        }
    }

    public record PageDto<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}
