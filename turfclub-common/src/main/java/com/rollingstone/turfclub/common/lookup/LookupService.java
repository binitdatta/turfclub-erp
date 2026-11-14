package com.rollingstone.turfclub.common.lookup;

import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.config.TurfClubProperties;

/**
 * Cross-module master data for dropdowns and pickers.
 * Templates: {@code ${@lookups.legalEntities()}}, {@code ${@lookups.venues()}},
 * {@code ${@lookups.partyLabel(form.partyId)}}, {@code ${@lookups.horseLabel(form.horseId)}}.
 */
@Service("lookups")
@Transactional(readOnly = true)
public class LookupService {

    public static final List<String> MALE_ENTIRE = List.of("HORSE", "COLT");
    public static final List<String> FEMALE = List.of("MARE", "FILLY");
    public static final List<String> ALL_SEXES = List.of("COLT", "FILLY", "HORSE", "MARE", "GELDING");
    public static final List<String> ALL_HORSE_STATUSES = List.of("PENDING", "ACTIVE", "SUSPENDED", "RETIRED", "DECEASED");

    private final PartyRefRepository partyRepository;
    private final LegalEntityRefRepository legalEntityRepository;
    private final VenueRefRepository venueRepository;
    private final HorseRefRepository horseRepository;
    private final TurfClubProperties properties;

    public LookupService(PartyRefRepository partyRepository, LegalEntityRefRepository legalEntityRepository,
                         VenueRefRepository venueRepository, HorseRefRepository horseRepository,
                         TurfClubProperties properties) {
        this.partyRepository = partyRepository;
        this.legalEntityRepository = legalEntityRepository;
        this.venueRepository = venueRepository;
        this.horseRepository = horseRepository;
        this.properties = properties;
    }

    public List<LegalEntityRef> legalEntities() {
        return legalEntityRepository.findByActiveTrueOrderByCode();
    }

    /** The entity named by turfclub.default-entity-code (RSTC), else the first active entity. */
    public LegalEntityRef defaultEntity() {
        LegalEntityRef entity = legalEntityRepository.findByCode(properties.getDefaultEntityCode());
        if (entity != null && Boolean.TRUE.equals(entity.getActive())) {
            return entity;
        }
        List<LegalEntityRef> entities = legalEntities();
        if (entities.isEmpty()) {
            throw new IllegalStateException("No active legal entity is defined (Core > Legal Entities).");
        }
        return entities.get(0);
    }

    public LegalEntityRef legalEntity(Long id) {
        return id == null ? null : legalEntityRepository.findById(id);
    }

    public List<VenueRef> venues() {
        return venueRepository.findAllByOrderByCode();
    }

    public List<PartyRef> searchParties(String q, String type, int limit) {
        String query = q == null ? "" : q.trim();
        String partyType = type == null || type.isBlank() ? null : type.trim().toUpperCase(Locale.ROOT);
        return partyRepository.search(query, partyType, PageRequest.of(0, Math.max(1, Math.min(limit, 50))));
    }

    /**
     * Horse picker. gender: M = entire males (HORSE, COLT - possible sires), F = MARE / FILLY,
     * anything else = all. activeOnly limits to ACTIVE horses.
     */
    public List<HorseRef> searchHorses(String q, String gender, boolean activeOnly, int limit) {
        String query = q == null ? "" : q.trim();
        List<String> sexes = "M".equalsIgnoreCase(gender) ? MALE_ENTIRE
                : "F".equalsIgnoreCase(gender) ? FEMALE : ALL_SEXES;
        List<String> statuses = activeOnly ? List.of("ACTIVE") : ALL_HORSE_STATUSES;
        return horseRepository.search(query, sexes, statuses, PageRequest.of(0, Math.max(1, Math.min(limit, 50))));
    }

    public HorseRef horse(Long id) {
        return id == null ? null : horseRepository.findById(id);
    }

    public String horseLabel(Long id) {
        HorseRef horse = horse(id);
        return horse == null ? "" : horse.getLabel();
    }

    public PartyRef party(Long id) {
        return id == null ? null : partyRepository.findById(id);
    }

    public String partyLabel(Long id) {
        PartyRef party = party(id);
        return party == null ? "" : party.getLabel();
    }

    public String legalEntityLabel(Long id) {
        LegalEntityRef entity = id == null ? null : legalEntityRepository.findById(id);
        return entity == null ? "" : entity.getLabel();
    }

    public String venueLabel(Long id) {
        VenueRef venue = id == null ? null : venueRepository.findById(id);
        return venue == null ? "" : venue.getLabel();
    }
}
