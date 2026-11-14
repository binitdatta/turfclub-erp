package com.rollingstone.turfclub.racing.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceCardRow;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.domain.RaceMeeting;
import com.rollingstone.turfclub.racing.domain.RaceOfficial;
import com.rollingstone.turfclub.racing.domain.RaceResult;
import com.rollingstone.turfclub.racing.repository.RaceCardRowRepository;
import com.rollingstone.turfclub.racing.repository.RaceEntryRepository;
import com.rollingstone.turfclub.racing.repository.RaceOfficialRepository;
import com.rollingstone.turfclub.racing.repository.RaceRepository;
import com.rollingstone.turfclub.racing.repository.RaceResultRepository;

/** Race card of a meeting (races with runners, officials and results) and the v_race_card report. */
@Service
@Transactional(readOnly = true)
public class RaceCardService {

    /** One race on the card. */
    public record CardRace(Race race, List<RaceEntry> runners, List<RaceOfficial> officials, List<RaceResult> results) {
        public long liveRunners() {
            return runners.stream().filter(RaceEntry::isLive).count();
        }
    }

    public record CardFilter(String q, LocalDate from, LocalDate to, String meetingCode) {
    }

    private final RaceRepository raceRepository;
    private final RaceEntryRepository entryRepository;
    private final RaceOfficialRepository officialRepository;
    private final RaceResultRepository resultRepository;
    private final RaceCardRowRepository rowRepository;

    public RaceCardService(RaceRepository raceRepository, RaceEntryRepository entryRepository,
                           RaceOfficialRepository officialRepository, RaceResultRepository resultRepository,
                           RaceCardRowRepository rowRepository) {
        this.raceRepository = raceRepository;
        this.entryRepository = entryRepository;
        this.officialRepository = officialRepository;
        this.resultRepository = resultRepository;
        this.rowRepository = rowRepository;
    }

    public List<CardRace> card(RaceMeeting meeting) {
        List<Race> races = raceRepository.findByMeeting(meeting.getId());
        if (races.isEmpty()) {
            return List.of();
        }
        List<Long> ids = races.stream().map(Race::getId).toList();
        Map<Long, List<RaceEntry>> runners = new LinkedHashMap<>();
        Map<Long, List<RaceOfficial>> officials = new LinkedHashMap<>();
        for (Long id : ids) {
            runners.put(id, new ArrayList<>());
            officials.put(id, new ArrayList<>());
        }
        for (RaceEntry e : entryRepository.findByRaces(ids)) {
            runners.get(e.getRace().getId()).add(e);
        }
        for (RaceOfficial o : officialRepository.findByRaces(ids)) {
            officials.get(o.getRace().getId()).add(o);
        }
        List<CardRace> card = new ArrayList<>();
        for (Race race : races) {
            card.add(new CardRace(race, runners.get(race.getId()), officials.get(race.getId()),
                    resultRepository.findByRace(race.getId())));
        }
        return card;
    }

    public Page<RaceCardRow> search(CardFilter filter, Pageable pageable) {
        return rowRepository.findAll(spec(filter), pageable);
    }

    public List<RaceCardRow> export(CardFilter filter, Sort sort) {
        return rowRepository.findAll(spec(filter), sort);
    }

    private Specification<RaceCardRow> spec(CardFilter f) {
        return Specs.<RaceCardRow>all()
                .and(Specs.containsAny(f.q(), "registeredName", "registrationNo", "jockeyName", "trainerName", "raceName"))
                .and(Specs.equal("meetingCode", f.meetingCode()))
                .and(Specs.dateFrom("meetingDate", f.from()))
                .and(Specs.dateTo("meetingDate", f.to()));
    }
}
