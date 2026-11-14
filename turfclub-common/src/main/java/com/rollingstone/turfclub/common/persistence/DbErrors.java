package com.rollingstone.turfclub.common.persistence;

import java.sql.SQLException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Turns database failures into messages a business user can act on.
 * Handles the schema's SIGNAL SQLSTATE '45000' business rules, duplicate keys,
 * FK RESTRICT violations, CHECK constraints and optimistic-lock conflicts.
 */
public final class DbErrors {

    private DbErrors() {
    }

    public static String friendlyMessage(Throwable ex) {
        if (ex instanceof ObjectOptimisticLockingFailureException) {
            return "This record was changed by another user. Reload the page and apply Our change again.";
        }
        SQLException sql = findSqlException(ex);
        if (sql != null) {
            String state = sql.getSQLState();
            int code = sql.getErrorCode();
            String message = sql.getMessage() == null ? "" : sql.getMessage();
            if ("45000".equals(state)) {
                return message;                       // business rule raised by a trigger / procedure
            }
            if (code == 1062) {
                return "Duplicate value: a record with the same unique key already exists. " + shortDetail(message);
            }
            if (code == 1451) {
                return "This record is referenced by other records and cannot be deleted or re-keyed.";
            }
            if (code == 1452) {
                return "A referenced record does not exist (check the selected lookups).";
            }
            if (code == 3819) {
                return "A validation rule was violated: " + shortDetail(message);
            }
            if (code == 1406) {
                return "A value is too long for its field. " + shortDetail(message);
            }
            if (code == 1048) {
                return "A required value is missing. " + shortDetail(message);
            }
            return "Database error: " + shortDetail(message);
        }
        if (ex instanceof DataIntegrityViolationException) {
            return "The change violates a data integrity rule.";
        }
        return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
    }

    private static SQLException findSqlException(Throwable ex) {
        Throwable current = ex;
        int depth = 0;
        while (current != null && depth++ < 15) {
            if (current instanceof SQLException sqlException) {
                return sqlException;
            }
            current = current.getCause();
        }
        return null;
    }

    private static String shortDetail(String message) {
        if (message == null) {
            return "";
        }
        return message.length() > 220 ? message.substring(0, 220) + "..." : message;
    }
}
