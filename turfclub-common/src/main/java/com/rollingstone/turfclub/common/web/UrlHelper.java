package com.rollingstone.turfclub.common.web;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import jakarta.servlet.http.HttpServletRequest;

/**
 * URL building for grids, keeping the current filters.
 * <ul>
 *   <li>{@code ${@urls.page(3)}} - same URL, page=3</li>
 *   <li>{@code ${@urls.sort('name')}} - toggles sort=name,asc / name,desc and resets the page</li>
 *   <li>{@code ${@urls.sortIcon('name')}} - bootstrap-icon class for the column header</li>
 *   <li>{@code ${@urls.export('/parties/export')}} - export URL with the current filters</li>
 * </ul>
 */
@Component("urls")
public class UrlHelper {

    public String page(int page) {
        return ServletUriComponentsBuilder.fromCurrentRequest()
                .replaceQueryParam("page", page)
                .build().toUriString();
    }

    public String sort(String property) {
        String direction = "asc";
        String current = request().getParameter("sort");
        if (current != null && current.equalsIgnoreCase(property + ",asc")) {
            direction = "desc";
        }
        return ServletUriComponentsBuilder.fromCurrentRequest()
                .replaceQueryParam("sort", property + "," + direction)
                .replaceQueryParam("page")
                .build().toUriString();
    }

    public String sortIcon(String property) {
        String current = request().getParameter("sort");
        if (current == null || !current.toLowerCase().startsWith(property.toLowerCase() + ",")) {
            return "bi-arrow-down-up text-white-50";
        }
        return current.toLowerCase().endsWith(",desc") ? "bi-sort-down" : "bi-sort-up";
    }

    /** Up to five page numbers (0-based) centred on the current page. */
    public List<Integer> pageWindow(Page<?> page) {
        List<Integer> pages = new ArrayList<>();
        if (page == null || page.getTotalPages() <= 1) {
            return pages;
        }
        int start = Math.max(0, page.getNumber() - 2);
        int end = Math.min(page.getTotalPages() - 1, start + 4);
        start = Math.max(0, end - 4);
        for (int i = start; i <= end; i++) {
            pages.add(i);
        }
        return pages;
    }

    public String export(String path) {
        HttpServletRequest request = request();
        return ServletUriComponentsBuilder.fromCurrentRequest()
                .replacePath(request.getContextPath() + path)
                .replaceQueryParam("page")
                .replaceQueryParam("size")
                .build().toUriString();
    }

    private HttpServletRequest request() {
        return ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
    }
}
