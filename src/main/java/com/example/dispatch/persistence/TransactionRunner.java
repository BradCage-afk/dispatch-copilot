package com.example.dispatch.persistence;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Explicit JDBC transactions: autocommit off, commit on success, rollback on any exception.
 * Every multi-step action (create incident + report + event, assign units, preempt) runs inside one call.
 */
public final class TransactionRunner {
    private final DataSource ds;

    public TransactionRunner(DataSource ds) { this.ds = ds; }

    public <T> T inTransaction(SqlWork<T> work) {
        try (Connection c = ds.getConnection()) {
            boolean prev = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                T result = work.apply(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(prev);
            }
        } catch (SQLException e) {
            throw new DataAccessException("transaction failed: " + e.getMessage(), e);
        }
    }

    public void run(SqlVoidWork work) {
        inTransaction(c -> { work.apply(c); return null; });
    }

    /** Read-only work on an autocommit connection. */
    public <T> T read(SqlWork<T> work) {
        try (Connection c = ds.getConnection()) {
            return work.apply(c);
        } catch (SQLException e) {
            throw new DataAccessException("query failed: " + e.getMessage(), e);
        }
    }

    @FunctionalInterface
    public interface SqlVoidWork {
        void apply(Connection c) throws SQLException;
    }
}
