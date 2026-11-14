package com.rollingstone.turfclub.common.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.support.RequestContextUtils;

import com.rollingstone.turfclub.common.persistence.DbErrors;

import jakarta.servlet.http.HttpServletRequest;

/**
 * UI-side error handling. REST controllers are handled first by {@link ApiExceptionHandler}
 * (higher precedence). Database / business-rule errors that escape a UI controller are shown as a
 * flash message on the page the user came from, so trigger messages such as
 * "Posted journals are immutable" reach the user.
 */
@ControllerAdvice(annotations = Controller.class)
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String notFound(NotFoundException ex, Model model) {
        model.addAttribute("message", ex.getMessage());
        return "common/not-found";
    }

    @ExceptionHandler({DataAccessException.class, IllegalStateException.class, IllegalArgumentException.class,
            PropertyReferenceException.class})
    public String businessError(Exception ex, HttpServletRequest request) {
        String message = DbErrors.friendlyMessage(ex);
        log.warn("Request {} failed: {}", request.getRequestURI(), message);
        RequestContextUtils.getOutputFlashMap(request).put("error", message);
        String referer = request.getHeader("Referer");
        return "redirect:" + (referer != null && !referer.isBlank() ? referer : "/");
    }
}
