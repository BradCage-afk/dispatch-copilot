package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class JdbcCorrectionDao implements CorrectionDao {
    private static final String COLS = "id, incident_id, field, old_value, new_value, location_phrase, place_id, at";

    @Override
    public long insert(Connection c, Correction k) throws SQLException {
        String sql = "INSERT INTO operator_corrections (incident_id, field, old_value, new_value, location_phrase, "
                + "place_id, at) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, k.incidentId());
            ps.setString(2, k.field());
            Rows.setString(ps, 3, k.oldValue());
            ps.setString(4, k.newValue());
            Rows.setString(ps, 5, k.locationPhrase());
            Rows.setString(ps, 6, k.placeId());
            ps.setLong(7, k.at());
            ps.executeUpdate();
            return Rows.generatedId(ps);
        }
    }

    @Override
    public List<Correction> findAll(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM operator_corrections ORDER BY id")) {
            return list(ps);
        }
    }

    @Override
    public List<Correction> findLocationCorrections(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS
                + " FROM operator_corrections WHERE field = ? AND place_id IS NOT NULL AND location_phrase IS NOT NULL ORDER BY id")) {
            ps.setString(1, "location");
            return list(ps);
        }
    }

    private static List<Correction> list(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            List<Correction> out = new ArrayList<>();
            while (rs.next()) out.add(new Correction(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                    rs.getString(5), rs.getString(6), rs.getString(7), rs.getLong(8)));
            return out;
        }
    }
}
