package com.rollingstone.turfclub.ar.web;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.ar.domain.ImportResult;
import com.rollingstone.turfclub.ar.service.ImportService;
import com.rollingstone.turfclub.ar.service.ImportService.ImportFilter;
import com.rollingstone.turfclub.ar.service.ImportService.RunResult;

/** What AR took over from the other modules' accounting events, and the exceptions to settle by hand. */
@Controller
public class ImportController {

    private final ImportService service;

    public ImportController(ImportService service) {
        this.service = service;
    }

    @GetMapping("/imports")
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "result", required = false) String result,
                       @PageableDefault(size = 50, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        ImportFilter filter = new ImportFilter(q, result);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("results", ImportResult.values());
        model.addAttribute("rules", service.rules());
        return "ar/imports";
    }

    @PostMapping("/imports/run")
    public String run(RedirectAttributes redirect) {
        RunResult r = service.run();
        redirect.addFlashAttribute("success", r.processed() == 0 ? "Nothing new to import." : "Imported " + r.processed() + " event(s): " + r.byResult() + ".");
        return "redirect:/imports";
    }
}
