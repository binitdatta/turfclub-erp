package com.rollingstone.turfclub.common.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Null-safe building blocks for grid filters. Every helper returns a no-op specification when its
 * filter value is empty, so controllers can simply chain them:
 * <pre>
 * Specs.&lt;Party&gt;all()
 *      .and(Specs.containsAny(q, "displayName", "externalRef", "email"))
 *      .and(Specs.equal("status", status));
 * </pre>
 * Dotted paths ("entity.id") navigate associations.
 */
public final class Specs {

    private Specs() {
    }

    public static <T> Specification<T> all() {
        return (root, query, cb) -> cb.conjunction();
    }

    public static <T> Specification<T> containsAny(String text, String... paths) {
        if (text == null || text.isBlank() || paths.length == 0) {
            return all();
        }
        String pattern = "%" + escape(text.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> {
            List<Predicate> ors = new ArrayList<>();
            for (String path : paths) {
                ors.add(cb.like(cb.lower(Specs.<String>path(root, path)), pattern, '!'));
            }
            return cb.or(ors.toArray(new Predicate[0]));
        };
    }

    public static <T> Specification<T> equal(String path, Object value) {
        if (value == null || (value instanceof String s && s.isBlank())) {
            return all();
        }
        return (root, query, cb) -> cb.equal(path(root, path), value);
    }

    public static <T> Specification<T> isNull(String path, Boolean wantNull) {
        if (wantNull == null) {
            return all();
        }
        return (root, query, cb) -> wantNull ? cb.isNull(path(root, path)) : cb.isNotNull(path(root, path));
    }

    public static <T> Specification<T> dateFrom(String path, LocalDate from) {
        if (from == null) {
            return all();
        }
        return (root, query, cb) -> cb.greaterThanOrEqualTo(Specs.<LocalDate>path(root, path), from);
    }

    public static <T> Specification<T> dateTo(String path, LocalDate to) {
        if (to == null) {
            return all();
        }
        return (root, query, cb) -> cb.lessThanOrEqualTo(Specs.<LocalDate>path(root, path), to);
    }

    /** Inclusive day range on a DATETIME column. */
    public static <T> Specification<T> timestampBetweenDays(String path, LocalDate from, LocalDate to) {
        return (root, query, cb) -> {
            CriteriaBuilder b = cb;
            List<Predicate> ands = new ArrayList<>();
            Path<LocalDateTime> p = path(root, path);
            if (from != null) {
                ands.add(b.greaterThanOrEqualTo(p, from.atStartOfDay()));
            }
            if (to != null) {
                ands.add(b.lessThan(p, to.plusDays(1).atStartOfDay()));
            }
            return ands.isEmpty() ? b.conjunction() : b.and(ands.toArray(new Predicate[0]));
        };
    }

    @SuppressWarnings("unchecked")
    private static <Y> Path<Y> path(Root<?> root, String dotted) {
        Path<?> path = root;
        for (String part : dotted.split("\\.")) {
            path = path.get(part);
        }
        return (Path<Y>) path;
    }

    private static String escape(String text) {
        // '!' as LIKE escape character: a backslash literal in ESCAPE '\' breaks MySQL's parser
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
