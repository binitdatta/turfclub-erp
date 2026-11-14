package com.rollingstone.turfclub.participant.web;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.rollingstone.turfclub.common.lookup.LookupController.Option;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.participant.domain.LicenceType;
import com.rollingstone.turfclub.participant.service.JockeyContractService;
import com.rollingstone.turfclub.participant.service.LicenceService;
import com.rollingstone.turfclub.participant.service.ParticipantDashboardService;
import com.rollingstone.turfclub.participant.service.TrainerAssignmentService;

/** Dashboard, participant profile (licences, contracts, horses trained) and the licensee picker. */
@Controller
public class ParticipantController {

    private final ParticipantDashboardService dashboardService;
    private final LicenceService licenceService;
    private final TrainerAssignmentService assignmentService;
    private final JockeyContractService contractService;
    private final LookupService lookups;
    private final ModuleAccess access;

    public ParticipantController(ParticipantDashboardService dashboardService, LicenceService licenceService,
                                 TrainerAssignmentService assignmentService, JockeyContractService contractService,
                                 LookupService lookups, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.licenceService = licenceService;
        this.assignmentService = assignmentService;
        this.contractService = contractService;
        this.lookups = lookups;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("expiring", dashboardService.expiringSoon());
            model.addAttribute("today", LicenceService.todayUtc());
        }
        model.addAttribute("types", LicenceType.values());
        return "participant/home";
    }

    @GetMapping("/participants/{partyId}")
    public String profile(@PathVariable("partyId") Long partyId, Model model) {
        PartyRef party = lookups.party(partyId);
        if (party == null) {
            throw new NotFoundException("Party " + partyId);
        }
        model.addAttribute("party", party);
        model.addAttribute("licences", licenceService.ofParty(partyId));
        model.addAttribute("contracts", contractService.ofJockey(partyId));
        model.addAttribute("horses", assignmentService.horsesOf(partyId));
        model.addAttribute("types", LicenceType.values());
        model.addAttribute("today", LicenceService.todayUtc());
        return "participant/participants/profile";
    }

    /**
     * Typeahead of parties holding a valid licence today:
     * {@code data-lookup="/lookup/licensees?type=TRAINER"}.
     */
    @GetMapping("/lookup/licensees")
    @ResponseBody
    public List<Option> licensees(@RequestParam(name = "q", defaultValue = "") String q,
                                  @RequestParam(name = "type", required = false) String type) {
        LicenceType licenceType = LicenceType.parse(type);
        List<LicenceType> types = licenceType == null ? List.of(LicenceType.values()) : List.of(licenceType);
        return licenceService.licensees(types, q, 20).stream()
                .map(p -> new Option(p.getId(), p.getLabel(), p.getPartyType()))
                .toList();
    }
}
