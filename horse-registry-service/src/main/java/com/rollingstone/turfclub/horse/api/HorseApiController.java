package com.rollingstone.turfclub.horse.api;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.horse.api.HorseApiDtos.HorseDetailDto;
import com.rollingstone.turfclub.horse.api.HorseApiDtos.HorseSummaryDto;
import com.rollingstone.turfclub.horse.api.HorseApiDtos.OwnerShareDto;
import com.rollingstone.turfclub.horse.api.HorseApiDtos.PageDto;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseOwnership;
import com.rollingstone.turfclub.horse.service.EligibilityService;
import com.rollingstone.turfclub.horse.service.EligibilityService.Eligibility;
import com.rollingstone.turfclub.horse.service.HorseFilter;
import com.rollingstone.turfclub.horse.service.HorseService;
import com.rollingstone.turfclub.horse.service.OwnershipService;

/**
 * Horse registry REST API (bearer tokens; GET needs SVC_READ or HORSE_VIEW).
 * <ul>
 *   <li>GET /api/v1/horses?q=&amp;status=&amp;page=&amp;size=</li>
 *   <li>GET /api/v1/horses/{id} - details, owners in force today, running medical withdrawal</li>
 *   <li>GET /api/v1/horses/{id}/ownership?date= - shares in force on a day</li>
 *   <li>GET /api/v1/horses/{id}/eligibility?date= - may the horse race on that day (race entry, Stage 4)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/horses")
public class HorseApiController {

    private final HorseService horseService;
    private final OwnershipService ownershipService;
    private final EligibilityService eligibilityService;

    public HorseApiController(HorseService horseService, OwnershipService ownershipService,
                              EligibilityService eligibilityService) {
        this.horseService = horseService;
        this.ownershipService = ownershipService;
        this.eligibilityService = eligibilityService;
    }

    @GetMapping
    public PageDto<HorseSummaryDto> list(@RequestParam(name = "q", required = false) String q,
                                         @RequestParam(name = "status", required = false) String status,
                                         @RequestParam(name = "page", defaultValue = "0") int page,
                                         @RequestParam(name = "size", defaultValue = "50") int size) {
        Page<Horse> result = horseService.search(new HorseFilter(q, status, null, null, null),
                PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 200)), Sort.by("registeredName")));
        return new PageDto<>(result.getContent().stream().map(HorseSummaryDto::of).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/{id}")
    public HorseDetailDto horse(@PathVariable("id") Long id) {
        Horse horse = horseService.get(id);
        List<HorseOwnership> owners = horseService.currentOwners(id);
        return new HorseDetailDto(HorseSummaryDto.of(horse),
                horse.getSire() == null ? null : horse.getSire().getLabel(),
                horse.getDam() == null ? null : horse.getDam().getLabel(),
                owners.stream().map(OwnerShareDto::of).toList(),
                horseService.ownershipTotal(owners),
                horseService.withdrawnUntil(id));
    }

    @GetMapping("/{id}/ownership")
    public List<OwnerShareDto> ownership(@PathVariable("id") Long id,
                                         @RequestParam(name = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        horseService.get(id);
        return ownershipService.inForce(id, date == null ? HorseService.todayUtc() : date).stream()
                .map(OwnerShareDto::of).toList();
    }

    @GetMapping("/{id}/eligibility")
    public Eligibility eligibility(@PathVariable("id") Long id,
                                   @RequestParam(name = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return eligibilityService.check(id, date);
    }
}
