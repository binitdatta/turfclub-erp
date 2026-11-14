package com.rollingstone.turfclub.common.web;

import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.beans.propertyeditors.StringTrimmerEditor;

import com.rollingstone.turfclub.common.config.TurfClubProperties;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Adds layout data to every view and trims form strings ("" becomes null). */
@ControllerAdvice(annotations = org.springframework.stereotype.Controller.class)
public class GlobalModelAdvice {

    private final TurfClubProperties properties;

    public GlobalModelAdvice(TurfClubProperties properties) {
        this.properties = properties;
    }

    @ModelAttribute("tc")
    public TurfClubProperties turfClub() {
        return properties;
    }

    @ModelAttribute("requestUri")
    public String requestUri(HttpServletRequest request) {
        return request.getRequestURI();
    }

    /** Same id as the X-Request-Id header and the @request_id stored on audit rows. */
    @ModelAttribute("requestId")
    public String requestId(HttpServletResponse response) {
        String id = response.getHeader(RequestIdFilter.HEADER);
        return id == null ? "-" : id;
    }

    @InitBinder
    public void trimStrings(WebDataBinder binder) {
        binder.registerCustomEditor(String.class, new StringTrimmerEditor(true));
    }
}
