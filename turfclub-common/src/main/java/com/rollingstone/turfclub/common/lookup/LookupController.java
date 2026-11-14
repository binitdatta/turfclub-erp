package com.rollingstone.turfclub.common.lookup;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.common.web.NotFoundException;

/**
 * Session-authenticated JSON used by the typeahead pickers in turfclub.js
 * ({@code <input data-lookup="/lookup/parties?type=PERSON" data-target="partyId">}).
 * <ul>
 *   <li>/lookup/parties?q=&amp;type=PERSON|ORGANIZATION</li>
 *   <li>/lookup/horses?q=&amp;gender=M|F&amp;active=true</li>
 * </ul>
 */
@RestController
@RequestMapping("/lookup")
public class LookupController {

    public record Option(Long id, String label, String type) {
    }

    private final LookupService lookupService;

    public LookupController(LookupService lookupService) {
        this.lookupService = lookupService;
    }

    @GetMapping("/parties")
    public List<Option> parties(@RequestParam(name = "q", defaultValue = "") String q,
                                @RequestParam(name = "type", required = false) String type) {
        return lookupService.searchParties(q, type, 20).stream()
                .map(p -> new Option(p.getId(), p.getLabel(), p.getPartyType()))
                .toList();
    }

    @GetMapping("/parties/{id}")
    public Option party(@PathVariable("id") Long id) {
        PartyRef party = lookupService.party(id);
        if (party == null) {
            throw new NotFoundException("Party " + id);
        }
        return new Option(party.getId(), party.getLabel(), party.getPartyType());
    }

    @GetMapping("/horses")
    public List<Option> horses(@RequestParam(name = "q", defaultValue = "") String q,
                               @RequestParam(name = "gender", required = false) String gender,
                               @RequestParam(name = "active", defaultValue = "false") boolean active) {
        return lookupService.searchHorses(q, gender, active, 20).stream()
                .map(h -> new Option(h.getId(), h.getLabel() + " - " + h.getSex()
                        + (h.getBirthDate() == null ? "" : ", foaled " + h.getBirthDate().getYear()), h.getSex()))
                .toList();
    }

    @GetMapping("/horses/{id}")
    public Option horse(@PathVariable("id") Long id) {
        HorseRef horse = lookupService.horse(id);
        if (horse == null) {
            throw new NotFoundException("Horse " + id);
        }
        return new Option(horse.getId(), horse.getLabel(), horse.getSex());
    }
}
