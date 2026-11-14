package com.rollingstone.turfclub.common.web;

import java.net.URI;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.security.ActorContext;

/** RFC 7807 problem responses for every @RestController (API and /lookup endpoints). */
@RestControllerAdvice(annotations = RestController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    public ProblemDetail notFound(NotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalid(MethodArgumentNotValidException ex) {
        StringBuilder detail = new StringBuilder("Validation failed:");
        ex.getBindingResult().getFieldErrors()
          .forEach(error -> detail.append(' ').append(error.getField()).append(" - ").append(error.getDefaultMessage()).append(';'));
        return problem(HttpStatus.BAD_REQUEST, detail.toString());
    }

    @ExceptionHandler({DataAccessException.class, IllegalStateException.class, IllegalArgumentException.class})
    public ProblemDetail business(Exception ex) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, DbErrors.friendlyMessage(ex));
    }

    private ProblemDetail problem(HttpStatus status, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:turfclub:error:" + status.value()));
        problem.setProperty("requestId", ActorContext.currentRequestId());
        return problem;
    }
}
