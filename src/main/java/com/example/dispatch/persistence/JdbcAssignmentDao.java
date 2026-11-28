package com.example.dispatch.persistence;

import com.example.dispatch.domain.Assignment;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class JdbcAssignmentDao implements AssignmentDao {
    private static final String COLS = "id, incident_id, unit_id, status, strategy, eta_s, distance_m, route_source, "
            + "assigned_at, arrived_at, ended_at";

    @Override
    public long insert(Connection c, long incidentId, String unitId, String strategy, int etaS, int distanceM,
                       String routeSource, long at) throws SQLException {
        String sql = "INSERT INTO assignments (incident_id, unit_id, status, strategy, eta_s, distance_m, route_source, "
                + "assigned_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, incidentId);
            ps.setString(2, unitId);
            ps.setString(3, ACTIVE);
            ps.setString(4, strategy);
            ps.setInt(5, etaS);
            ps.setInt(6, distanceM);
            ps.setString(7, routeSource);
            ps.setLong(8, at);
            ps.executeUpdate();
            return Rows.generatedId(ps);
        }
    }

    @Override
    public void markArrived(Connection c, long incidentId, String unitId, long at) throws SQLException {
        String sql = "UPDATE assignments SET status = ?, arrived_at = ? WHERE incident_id = ? AND unit_id = ? AND status = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, ARRIVED);
            ps.setLong(2, at);
            ps.setLong(3, incidentId);
            ps.setString(4, unitId);
            ps.setString(5, ACTIVE);
            ps.executeUpdate();
        }
    }

    @Override
    public void end(Connection c, long incidentId, String unitId, String status, long at) throws SQLException {
        String sql = "UPDATE assignments SET status = ?, ended_at = ? WHERE incident_id = ? AND unit_id = ? "
                + "AND status IN (?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setLong(2, at);
            ps.setLong(3, incidentId);
            ps.setString(4, unitId);
            ps.setString(5, ACTIVE);
            ps.setString(6, ARRIVED);
            ps.executeUpdate();
        }
    }

    private static Assignment map(ResultSet rs) throws SQLException {
        return new Assignment(rs.getLong("id"), rs.getLong("incident_id"), rs.getString("unit_id"),
                rs.getString("status"), rs.getString("strategy"), rs.getInt("eta_s"), rs.getInt("distance_m"),
                rs.getString("route_source"), rs.getLong("assigned_at"), Rows.getLong(rs, "arrived_at"),
                Rows.getLong(rs, "ended_at"));
    }

    @Override
    public List<Assignment> findByIncident(Connection c, long incidentId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT " + COLS + " FROM assignments WHERE incident_id = ? ORDER BY assigned_at, id")) {
            ps.setLong(1, incidentId);
            return list(ps);
        }
    }

    @Override
    public List<Assignment> findOpen(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT " + COLS + " FROM assignments WHERE status IN (?, ?) ORDER BY id")) {
            ps.setString(1, ACTIVE);
            ps.setString(2, ARRIVED);
            return list(ps);
        }
    }

    @Override
    public int countOpenForUnit(Connection c, String unitId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM assignments WHERE unit_id = ? AND status IN (?, ?)")) {
            ps.setString(1, unitId);
            ps.setString(2, ACTIVE);
            ps.setString(3, ARRIVED);
            try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
        }
    }

    private static List<Assignment> list(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            List<Assignment> out = new ArrayList<>();
            while (rs.next()) out.add(map(rs));
            return out;
        }
    }
}
