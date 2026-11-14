package com.rollingstone.turfclub.inventory.web;

import java.io.IOException;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.inventory.domain.InventoryItem;
import com.rollingstone.turfclub.inventory.form.ItemForm;
import com.rollingstone.turfclub.inventory.form.LotForm;
import com.rollingstone.turfclub.inventory.service.CatalogService;
import com.rollingstone.turfclub.inventory.service.CatalogService.ItemFilter;
import com.rollingstone.turfclub.inventory.service.StockService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Items: register with export, new / edit, item page (stock by location, lots, recent movements). */
@Controller
@RequestMapping("/items")
public class ItemController {

    private final CatalogService service;
    private final StockService stockService;
    private final RefDataService refData;
    private final ExcelExporter excel;

    public ItemController(CatalogService service, StockService stockService, RefDataService refData, ExcelExporter excel) {
        this.service = service;
        this.stockService = stockService;
        this.refData = refData;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "categoryId", required = false) Long categoryId,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(size = 25, sort = "sku") Pageable pageable, Model model) {
        ItemFilter filter = new ItemFilter(q, categoryId, active);
        model.addAttribute("page", service.searchItems(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("categories", service.categories());
        return "inventory/items/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "categoryId", required = false) Long categoryId,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(sort = "sku") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<InventoryItem>> columns = List.of(
                ExcelColumn.of("SKU", InventoryItem::getSku, 16),
                ExcelColumn.of("Description", InventoryItem::getDescription, 34),
                ExcelColumn.of("Category", (InventoryItem i) -> i.getCategory().getCode(), 12),
                ExcelColumn.of("Unit", InventoryItem::getUom, 8),
                ExcelColumn.of("Standard Cost", InventoryItem::getStandardCost, 14),
                ExcelColumn.of("Reorder Point", InventoryItem::getReorderPoint, 13),
                ExcelColumn.of("Active", InventoryItem::getActive, 8),
                ExcelColumn.of("Updated By", InventoryItem::getUpdatedBy, 16));
        excel.export(response, "inventory-items", "Inventory Items", columns,
                service.exportItems(new ItemFilter(q, categoryId, active), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        return form(new ItemForm(), null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        InventoryItem item = service.item(id);
        return form(ItemForm.from(item), item, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") ItemForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.item(form.getId()), model);
        }
        try {
            InventoryItem item = service.saveItem(form);
            redirect.addFlashAttribute("success", "Item " + item.getSku() + " saved.");
            return "redirect:/items/" + item.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.item(form.getId()), model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        InventoryItem item = service.item(id);
        model.addAttribute("item", item);
        model.addAttribute("glClass", service.glClassOf(item.getCategory()));
        model.addAttribute("stock", stockService.onHand(null, null, null, id));
        model.addAttribute("lots", service.lots(id));
        model.addAttribute("movements", stockService.recentOfItem(id));
        model.addAttribute("lotForm", new LotForm());
        return "inventory/items/view";
    }

    @PostMapping("/{id}/lots")
    public String addLot(@PathVariable("id") Long id, @Valid @ModelAttribute("lotForm") LotForm form, BindingResult binding,
                         RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter the lot number and its unit cost.");
            return "redirect:/items/" + id;
        }
        try {
            var lot = service.addLot(id, form);
            redirect.addFlashAttribute("success", "Lot " + lot.getLotNumber() + " added.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/items/" + id;
    }

    private String form(ItemForm form, InventoryItem item, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("item", item);
        model.addAttribute("categories", service.categories());
        model.addAttribute("units", refData.options(CatalogService.UOM_DOMAIN));
        return "inventory/items/form";
    }
}
