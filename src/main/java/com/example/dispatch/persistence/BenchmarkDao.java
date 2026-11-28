package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface BenchmarkDao {
    void insertBatch(Connection c, List<BenchmarkRow> rows) throws SQLException;
    List<BenchmarkRow> findByLabel(Connection c, String label) throws SQLException;
    List<String> recentLabels(Connection c, int limit) throws SQLException;
}
