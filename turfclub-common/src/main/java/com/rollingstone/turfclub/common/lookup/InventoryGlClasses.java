package com.rollingstone.turfclub.common.lookup;

import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.refdata.RefDataService;

/**
 * Which inventory / expense accounts an item category posts to (Stage 7). Reference data ITEM_CATEGORY_CLASS maps a
 * category code to a class of INVENTORY_GL_CLASS (FEED, FNB, STORES); the accounting event code carries the class:
 * FEED keeps the plain code (GOODS_RECEIVED), the others add a suffix (GOODS_RECEIVED_FNB, GOODS_RECEIVED_STORES),
 * so the GL posting rules pick the right accounts.
 */
@Component("inventoryClasses")
public class InventoryGlClasses {

    public static final String CLASS_DOMAIN = "INVENTORY_GL_CLASS";
    public static final String CATEGORY_DOMAIN = "ITEM_CATEGORY_CLASS";
    public static final String FEED = "FEED";
    public static final String DEFAULT_CLASS = "STORES";
    public static final List<String> CLASSES = List.of("FEED", "FNB", "STORES");

    private final RefDataService refData;

    public InventoryGlClasses(RefDataService refData) {
        this.refData = refData;
    }

    /** GL class of a category; STORES when the category has none (or an unknown one). */
    public String classOf(String categoryCode) {
        String value = refData.label(CATEGORY_DOMAIN, categoryCode);
        return CLASSES.contains(value) ? value : DEFAULT_CLASS;
    }

    /** STOCK_ISSUE + FNB -> STOCK_ISSUE_FNB; FEED keeps the plain code. */
    public static String eventCode(String base, String glClass) {
        return FEED.equals(glClass) ? base : base + "_" + glClass;
    }

    public String eventCodeFor(String base, String categoryCode) {
        return eventCode(base, classOf(categoryCode));
    }
}
