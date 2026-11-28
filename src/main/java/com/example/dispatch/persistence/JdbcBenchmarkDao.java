package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class JdbcBenchmarkDao implements BenchmarkDao {
    @Override
    public void insertBatch(Connection c, List<BenchmarkRow> rows) throws SQLException {
        String sql = "INSERT INTO benchmark_results (run_label, strategy, prepositioning, seed, n_incidents, metric, "
                + "metric_value, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (BenchmarkRow r : rows) {
                ps.setString(1, r.runLabel());
                ps.setString(2, r.strategy());
                ps.setBoolean(3, r.prepositioning());
                ps.setLong(4, r.seed());
                ps.setInt(5, r.nIncidents());
                ps.setString(6, r.metric());
                ps.setDouble(7, r.value());
                ps.setLong(8, r.createdAt());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public List<BenchmarkRow> findByLabel(Connection c, String label) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT run_label, strategy, prepositioning, seed, n_incidents, "
                + "metric, metric_value, created_at FROM benchmark_results WHERE run_label = ? ORDER BY id")) {
            ps.setString(1, label);
            try (ResultSet rs = ps.executeQuery()) {
                List<BenchmarkRow> out = new ArrayList<>();
                while (rs.next()) out.add(new BenchmarkRow(rs.getString(1), rs.getString(2), rs.getBoolean(3),
                        rs.getLong(4), rs.getInt(5), rs.getString(6), rs.getDouble(7), rs.getLong(8)));
                return out;
            }
        }
    }

    @Override
    public List<String> recentLabels(Connection c, int limit) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT run_label, MAX(id) AS last_id FROM benchmark_results "
                + "GROUP BY run_label ORDER BY last_id DESC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                List<String> out = new ArrayList<>();
                while (rs.next()) out.add(rs.getString(1));
                return out;
            }
        }
    }
}
