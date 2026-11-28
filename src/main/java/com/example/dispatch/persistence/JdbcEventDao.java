package com.example.dispatch.persistence;

import com.example.dispatch.domain.IncidentEvent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class JdbcEventDao implements EventDao {
    @Override
    public long insert(Connection c, long incidentId, long at, String kind, String unitId, String detail) throws SQLException {
        String sql = "INSERT INTO incident_events (incident_id, at, kind, unit_id, detail) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, incidentId);
            ps.setLong(2, at);
            ps.setString(3, kind);
            Rows.setString(ps, 4, unitId);
            ps.setString(5, detail.length() > 500 ? detail.substring(0, 500) : detail);
            ps.executeUpdate();
            return Rows.generatedId(ps);
        }
    }

    @Override
    public List<IncidentEvent> findByIncident(Connection c, long incidentId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, incident_id, at, kind, unit_id, detail FROM incident_events WHERE incident_id = ? ORDER BY at, id")) {
            ps.setLong(1, incidentId);
            return list(ps);
        }
    }

    @Override
    public List<IncidentEvent> findBetween(Connection c, long from, long to) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, incident_id, at, kind, unit_id, detail FROM incident_events WHERE at >= ? AND at <= ? ORDER BY at, id")) {
            ps.setLong(1, from);
            ps.setLong(2, to);
            return list(ps);
        }
    }

    @Override
    public long[] timeRange(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT MIN(at), MAX(at) FROM incident_events");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            long min = rs.getLong(1);
            if (rs.wasNull()) return new long[0];
            return new long[]{min, rs.getLong(2)};
        }
    }

    private static List<IncidentEvent> list(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            List<IncidentEvent> out = new ArrayList<>();
            while (rs.next()) out.add(new IncidentEvent(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4),
                    rs.getString(5), rs.getString(6)));
            return out;
        }
    }
}
