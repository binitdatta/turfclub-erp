package com.rollingstone.turfclub.inventory.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.inventory.domain.MovementType;
import com.rollingstone.turfclub.inventory.domain.StockMovement;
import com.rollingstone.turfclub.inventory.form.MovementForm;
import com.rollingstone.turfclub.inventory.service.CatalogService;
import com.rollingstone.turfclub.inventory.service.StockService;
import com.rollingstone.turfclub.inventory.service.StockService.MovementFilter;
import com.rollingstone.turfclub.inventory.service.StockService.OnHand;
import com.rollingstone.turfclub.inventory.service.StockService.Reorder;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Stock on hand, below-reorder report, the movement ledger and the movement form - all with export. */
@Controller
public class StockController {

    private final StockService service;
    private final CatalogService catalog;
    private final ExcelExporter excel;

    public StockController(StockService service, CatalogService catalog, ExcelExporter excel) {
        this.service = service;
        this.catalog = catalog;
        this.excel = excel;
    }

    @GetMapping("/stock")
    public String onHand(@RequestParam(name = "q", required = false) String q,
                         @RequestParam(name = "locationId", required = false) Long locationId,
                         @RequestParam(name = "categoryId", required = false) Long categoryId, Model model) {
        List<OnHand> rows = service.onHand(q, locationId, categoryId, null);
        model.addAttribute("rows", rows);
        model.addAttribute("total", rows.stream().map(OnHand::value).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
        model.addAttribute("q", q);
        model.addAttribute("locationId", locationId);
        model.addAttribute("categoryId", categoryId);
        model.addAttribute("locations", catalog.locations());
        model.addAttribute("categories", catalog.categories());
        return "inventory/stock/on-hand";
    }

    @GetMapping("/stock/export")
    public void onHandExport(@RequestParam(name = "q", required = false) String q,
                             @RequestParam(name = "locationId", required = false) Long locationId,
                             @RequestParam(name = "categoryId", required = false) Long categoryId,
                             HttpServletResponse response) throws IOException {
        List<ExcelColumn<OnHand>> columns = List.of(
                ExcelColumn.of("SKU", OnHand::sku, 16),
                ExcelColumn.of("Description", OnHand::description, 34),
                ExcelColumn.of("Category", OnHand::category, 12),
                ExcelColumn.of("Location", OnHand::locationCode, 12),
                ExcelColumn.of("Quantity", OnHand::quantity, 12),
                ExcelColumn.of("Unit", OnHand::uom, 8),
                ExcelColumn.of("Value (std cost)", OnHand::value, 14));
        excel.export(response, "stock-on-hand", "Stock on Hand", columns, service.onHand(q, locationId, categoryId, null));
    }

    @GetMapping("/stock/reorder")
    public String reorder(Model model) {
        model.addAttribute("rows", service.belowReorder());
        return "inventory/stock/reorder";
    }

    @GetMapping("/stock/reorder/export")
    public void reorderExport(HttpServletResponse response) throws IOException {
        List<ExcelColumn<Reorder>> columns = List.of(
                ExcelColumn.of("SKU", Reorder::sku, 16),
                ExcelColumn.of("Description", Reorder::description, 34),
                ExcelColumn.of("Category", Reorder::category, 12),
                ExcelColumn.of("On Hand", Reorder::onHand, 11),
                ExcelColumn.of("Reorder Point", Reorder::reorderPoint, 13),
                ExcelColumn.of("Suggested Order", Reorder::suggested, 15),
                ExcelColumn.of("Unit", Reorder::uom, 8),
                ExcelColumn.of("Standard Cost", Reorder::standardCost, 13));
        excel.export(response, "below-reorder", "Items at or below Reorder Point", columns, service.belowReorder());
    }

    @GetMapping("/movements")
    public String movements(@RequestParam(name = "q", required = false) String q,
                            @RequestParam(name = "movementType", required = false) String movementType,
                            @RequestParam(name = "locationId", required = false) Long locationId,
                            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                            @PageableDefault(size = 50, sort = "movedAt", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        MovementFilter filter = new MovementFilter(q, movementType, locationId, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("types", MovementType.values());
        model.addAttribute("locations", catalog.locations());
        return "inventory/movements/list";
    }

    @GetMapping("/movements/export")
    public void movementsExport(@RequestParam(name = "q", required = false) String q,
                                @RequestParam(name = "movementType", required = false) String movementType,
                                @RequestParam(name = "locationId", required = false) Long locationId,
                                @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                @PageableDefault(sort = "movedAt", direction = Sort.Direction.DESC) Pageable pageable,
                                HttpServletResponse response) throws IOException {
        List<ExcelColumn<StockMovement>> columns = List.of(
                ExcelColumn.of("Ref", StockMovement::getReference, 10),
                ExcelColumn.of("Moved (venue)", StockMovement::getMovedAt, 18),
                ExcelColumn.of("Type", StockMovement::getMovementType, 11),
                ExcelColumn.of("SKU", (StockMovement m) -> m.getItem().getSku(), 16),
                ExcelColumn.of("Lot", (StockMovement m) -> m.getLot() == null ? "" : m.getLot().getLotNumber(), 12),
                ExcelColumn.of("From", (StockMovement m) -> m.getFromLocation() == null ? "" : m.getFromLocation().getCode(), 12),
                ExcelColumn.of("To", (StockMovement m) -> m.getToLocation() == null ? "" : m.getToLocation().getCode(), 12),
                ExcelColumn.of("Quantity", StockMovement::getQuantity, 11),
                ExcelColumn.of("Unit Cost", StockMovement::getUnitCost, 11),
                ExcelColumn.of("Value", StockMovement::getValue, 12),
                ExcelColumn.of("Source", (StockMovement m) -> m.getReferenceType() == null ? "" : m.getReferenceType()
                        + (m.getReferenceId() == null ? "" : " " + m.getReferenceId()), 22),
                ExcelColumn.of("By", StockMovement::getCreatedBy, 16));
        excel.export(response, "stock-movements", "Stock Movements", columns,
                service.export(new MovementFilter(q, movementType, locationId, from, to), pageable.getSort()));
    }

    @GetMapping("/movements/new")
    public String newMovement(@RequestParam(name = "itemId", required = false) Long itemId,
                              @RequestParam(name = "type", required = false) String type, Model model) {
        MovementForm form = new MovementForm();
        form.setItemId(itemId);
        if (type != null) {
            form.setMovementType(type);
        }
        return movementForm(form, model);
    }

    @PostMapping("/movements")
    public String post(@Valid @ModelAttribute("form") MovementForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return movementForm(form, model);
        }
        try {
            StockMovement m = service.post(form);
            redirect.addFlashAttribute("success", m.getMovementType() + " " + m.getQuantity().stripTrailingZeros().toPlainString()
                    + " posted (" + m.getReference() + ", value " + m.getValue() + ").");
            return "redirect:/items/" + form.getItemId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return movementForm(form, model);
        }
    }

    private String movementForm(MovementForm form, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("items", catalog.activeItems());
        model.addAttribute("locations", catalog.locations());
        model.addAttribute("lots", form.getItemId() == null ? List.of() : catalog.lots(form.getItemId()));
        return "inventory/movements/form";
    }
}
