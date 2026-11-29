package com.example.dispatch.persistence;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.PriorityFactor;
import com.example.dispatch.domain.PriorityLabel;
import com.example.dispatch.domain.Vulnerable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public final class JdbcIncidentDao implements IncidentDao {

    private static final String COLS = "id, source_key, type, severity, people, hazards, vulnerable, summary, "
            + "location_phrase, place_id, location_name, lat, lon, loc_confidence, uncertainty_m, priority_score, "
            + "priority_label, status, language, extractor, extraction_json, original_text, report_count, "
            + "surge_cluster, requeued, created_at, assigned_at, first_arrival_at, resolved_at";

    static final Object[] OPEN_STATUSES = {"NEW", "ASSIGNED", "UNITS_EN_ROUTE", "ON_SCENE"};
    public static final String OPEN_QUEUE_SQL = "SELECT " + COLS + " FROM incidents WHERE status IN (?, ?, ?, ?) "
            + "ORDER BY priority_score DESC";

    @Override
    public long insert(Connection c, Incident i) throws SQLException {
        String sql = "INSERT INTO incidents (source_key, type, severity, people, hazards, vulnerable, summary, "
                + "location_phrase, place_id, location_name, lat, lon, loc_confidence, uncertainty_m, priority_score, "
                + "priority_label, status, language, extractor, extraction_json, original_text, report_count, "
                + "surge_cluster, requeued, created_at, assigned_at, first_arrival_at, resolved_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            Rows.setString(ps, 1, i.sourceKey);
            bindBody(ps, 2, i);
            ps.executeUpdate();
            i.id = Rows.generatedId(ps);
            return i.id;
        }
    }

    @Override
    public void insertBatch(Connection c, List<Incident> incidents) throws SQLException {
        String sql = "INSERT INTO incidents (source_key, type, severity, people, hazards, vulnerable, summary, "
                + "location_phrase, place_id, location_name, lat, lon, loc_confidence, uncertainty_m, priority_score, "
                + "priority_label, status, language, extractor, extraction_json, original_text, report_count, "
                + "surge_cluster, requeued, created_at, assigned_at, first_arrival_at, resolved_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int n = 0;
            for (Incident i : incidents) {
                Rows.setString(ps, 1, i.sourceKey);
                bindBody(ps, 2, i);
                ps.addBatch();
                if (++n % 500 == 0) ps.executeBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public long count(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM incidents"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Override
    public void update(Connection c, Incident i) throws SQLException {
        String sql = "UPDATE incidents SET type=?, severity=?, people=?, hazards=?, vulnerable=?, summary=?, "
                + "location_phrase=?, place_id=?, location_name=?, lat=?, lon=?, loc_confidence=?, uncertainty_m=?, "
                + "priority_score=?, priority_label=?, status=?, language=?, extractor=?, extraction_json=?, "
                + "original_text=?, report_count=?, surge_cluster=?, requeued=?, created_at=?, assigned_at=?, "
                + "first_arrival_at=?, resolved_at=? WHERE id=?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int next = bindBody(ps, 1, i);
            ps.setLong(next, i.id);
            if (ps.executeUpdate() != 1) throw new SQLException("incident " + i.id + " not found");
        }
    }

    /** Binds every column after source_key, starting at parameter {@code p}. Returns the next index. */
    private static int bindBody(PreparedStatement ps, int p, Incident i) throws SQLException {
        ps.setString(p++, i.type.name());
        ps.setInt(p++, i.severity);
        ps.setInt(p++, i.people);
        ps.setString(p++, i.hazards.stream().map(Enum::name).collect(Collectors.joining(",")));
        ps.setString(p++, i.vulnerable.stream().map(Enum::name).collect(Collectors.joining(",")));
        ps.setString(p++, truncate(i.summary, 300));
        Rows.setString(ps, p++, truncate(i.locationPhrase, 200));
        Rows.setString(ps, p++, i.placeId);
        ps.setString(p++, truncate(i.locationName, 200));
        ps.setDouble(p++, i.point.lat());
        ps.setDouble(p++, i.point.lon());
        ps.setDouble(p++, i.locConfidence);
        ps.setInt(p++, i.uncertaintyM);
        ps.setDouble(p++, i.priorityScore);
        ps.setString(p++, i.priorityLabel.name());
        ps.setString(p++, i.status.name());
        ps.setString(p++, i.language);
        ps.setString(p++, i.extractor);
        ps.setString(p++, truncate(i.extractionJson, 8000));
        ps.setString(p++, truncate(i.originalText, 2000));
        ps.setInt(p++, i.reportCount);
        Rows.setString(ps, p++, i.surgeCluster);
        ps.setBoolean(p++, i.requeued);
        ps.setLong(p++, i.createdAt);
        Rows.setLong(ps, p++, i.assignedAt);
        Rows.setLong(ps, p++, i.firstArrivalAt);
        Rows.setLong(ps, p++, i.resolvedAt);
        return p;
    }

    private static String truncate(String s, int n) {
        return s == null || s.length() <= n ? s : s.substring(0, n);
    }

    static Incident map(ResultSet rs) throws SQLException {
        Incident i = new Incident();
        i.id = rs.getLong("id");
        i.sourceKey = rs.getString("source_key");
        i.type = IncidentType.valueOf(rs.getString("type"));
        i.severity = rs.getInt("severity");
        i.people = rs.getInt("people");
        i.hazards = parse(rs.getString("hazards"), Hazard.class);
        i.vulnerable = parse(rs.getString("vulnerable"), Vulnerable.class);
        i.summary = rs.getString("summary");
        i.locationPhrase = rs.getString("location_phrase");
        i.placeId = rs.getString("place_id");
        i.locationName = rs.getString("location_name");
        i.point = new GeoPoint(rs.getDouble("lat"), rs.getDouble("lon"));
        i.locConfidence = rs.getDouble("loc_confidence");
        i.uncertaintyM = rs.getInt("uncertainty_m");
        i.priorityScore = rs.getDouble("priority_score");
        i.priorityLabel = PriorityLabel.valueOf(rs.getString("priority_label"));
        i.status = IncidentStatus.valueOf(rs.getString("status"));
        i.language = rs.getString("language");
        i.extractor = rs.getString("extractor");
        i.extractionJson = rs.getString("extraction_json");
        i.originalText = rs.getString("original_text");
        i.reportCount = rs.getInt("report_count");
        i.surgeCluster = rs.getString("surge_cluster");
        i.requeued = rs.getBoolean("requeued");
        i.createdAt = rs.getLong("created_at");
        i.assignedAt = Rows.getLong(rs, "assigned_at");
        i.firstArrivalAt = Rows.getLong(rs, "first_arrival_at");
        i.resolvedAt = Rows.getLong(rs, "resolved_at");
        return i;
    }

    private static <E extends Enum<E>> EnumSet<E> parse(String csv, Class<E> type) {
        EnumSet<E> set = EnumSet.noneOf(type);
        if (csv != null && !csv.isBlank()) for (String s : csv.split(",")) set.add(Enum.valueOf(type, s.trim()));
        return set;
    }

    private List<Incident> list(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int k = 0; k < params.length; k++) ps.setObject(k + 1, params[k]);
            try (ResultSet rs = ps.executeQuery()) {
                List<Incident> out = new ArrayList<>();
                while (rs.next()) out.add(map(rs));
                return out;
            }
        }
    }

    @Override
    public Optional<Incident> findById(Connection c, long id) throws SQLException {
        Optional<Incident> i = list(c, "SELECT " + COLS + " FROM incidents WHERE id = ?", id).stream().findFirst();
        if (i.isPresent()) i.get().factors = findFactors(c, id);
        return i;
    }

    @Override
    public Optional<Incident> findBySourceKey(Connection c, String key) throws SQLException {
        return list(c, "SELECT " + COLS + " FROM incidents WHERE source_key = ?", key).stream().findFirst();
    }

    @Override
    public List<Incident> findOpenByPriority(Connection c) throws SQLException {
        // IN (open statuses) rather than <> 'RESOLVED' so the planner can use idx_incidents_status_priority.
        List<Incident> out = list(c, OPEN_QUEUE_SQL, (Object[]) OPEN_STATUSES);
        for (Incident i : out) i.factors = findFactors(c, i.id);
        return out;
    }

    @Override
    public List<Incident> findCreatedBetween(Connection c, long from, long to) throws SQLException {
        return list(c, "SELECT " + COLS + " FROM incidents WHERE created_at >= ? AND created_at < ? ORDER BY created_at",
                from, to);
    }

    @Override
    public List<Incident> findOverlapping(Connection c, long from, long to) throws SQLException {
        return list(c, "SELECT " + COLS + " FROM incidents WHERE extractor <> ? AND created_at <= ? "
                + "AND (resolved_at IS NULL OR resolved_at >= ?) ORDER BY created_at", "history", to, from);
    }

    @Override
    public Page<Incident> history(Connection c, HistoryFilter f) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (f.type() != null) { where.append(" AND type = ?"); params.add(f.type().name()); }
        if (f.status() != null) { where.append(" AND status = ?"); params.add(f.status().name()); }
        if (f.from() != null) { where.append(" AND created_at >= ?"); params.add(f.from()); }
        if (f.to() != null) { where.append(" AND created_at < ?"); params.add(f.to()); }
        if (f.liveOnly()) { where.append(" AND extractor <> ?"); params.add("history"); }

        long total;
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM incidents" + where)) {
            for (int k = 0; k < params.size(); k++) ps.setObject(k + 1, params.get(k));
            try (ResultSet rs = ps.executeQuery()) { rs.next(); total = rs.getLong(1); }
        }
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(f.size());
        pageParams.add(f.page() * f.size());
        List<Incident> items = list(c, "SELECT " + COLS + " FROM incidents" + where
                + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?", pageParams.toArray());
        return new Page<>(items, f.page(), f.size(), total);
    }

    @Override
    public void replaceFactors(Connection c, long incidentId, List<PriorityFactor> factors) throws SQLException {
        try (PreparedStatement del = c.prepareStatement("DELETE FROM priority_factors WHERE incident_id = ?")) {
            del.setLong(1, incidentId);
            del.executeUpdate();
        }
        String sql = "INSERT INTO priority_factors (incident_id, factor, raw_value, weight, contribution, explanation) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (PriorityFactor f : factors) {
                ps.setLong(1, incidentId);
                ps.setString(2, f.factor());
                ps.setDouble(3, f.raw());
                ps.setDouble(4, f.weight());
                ps.setDouble(5, f.contribution());
                ps.setString(6, truncate(f.explanation(), 200));
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public List<PriorityFactor> findFactors(Connection c, long incidentId) throws SQLException {
        String sql = "SELECT factor, raw_value, weight, contribution, explanation FROM priority_factors "
                + "WHERE incident_id = ? ORDER BY contribution DESC";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                List<PriorityFactor> out = new ArrayList<>();
                while (rs.next()) out.add(new PriorityFactor(rs.getString(1), rs.getDouble(2), rs.getDouble(3),
                        rs.getDouble(4), rs.getString(5)));
                return out;
            }
        }
    }

    @Override
    public long insertReport(Connection c, long incidentId, String text, String language, double lat, double lon,
                             boolean primary, long at) throws SQLException {
        String sql = "INSERT INTO incident_reports (incident_id, text, language, lat, lon, is_primary, received_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, incidentId);
            ps.setString(2, truncate(text, 2000));
            ps.setString(3, language);
            ps.setDouble(4, lat);
            ps.setDouble(5, lon);
            ps.setBoolean(6, primary);
            ps.setLong(7, at);
            ps.executeUpdate();
            return Rows.generatedId(ps);
        }
    }

    @Override
    public List<Report> findReports(Connection c, long incidentId) throws SQLException {
        String sql = "SELECT id, incident_id, text, language, lat, lon, is_primary, received_at FROM incident_reports "
                + "WHERE incident_id = ? ORDER BY received_at";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Report> out = new ArrayList<>();
                while (rs.next()) out.add(new Report(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                        rs.getDouble(5), rs.getDouble(6), rs.getBoolean(7), rs.getLong(8)));
                return out;
            }
        }
    }

    @Override
    public Map<String, Object> summary(Connection c) throws SQLException {
        Map<String, Object> out = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*), SUM(CASE WHEN status <> 'RESOLVED' THEN 1 ELSE 0 END), "
                        + "AVG(CASE WHEN first_arrival_at IS NOT NULL THEN first_arrival_at - created_at END), "
                        + "AVG(CASE WHEN resolved_at IS NOT NULL THEN resolved_at - created_at END) FROM incidents");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            out.put("total", rs.getLong(1));
            out.put("open", rs.getLong(2));
            out.put("avgResponseMs", Rows.getDouble(rs, rs.getMetaData().getColumnLabel(3)));
            out.put("avgResolutionMs", Rows.getDouble(rs, rs.getMetaData().getColumnLabel(4)));
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT AVG(first_arrival_at - created_at), COUNT(*) FROM incidents "
                + "WHERE first_arrival_at IS NOT NULL AND extractor <> ?")) {
            ps.setString(1, "history");
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                double v = rs.getDouble(1);
                out.put("liveAvgResponseMs", rs.wasNull() ? null : v);
                out.put("liveServed", rs.getLong(2));
            }
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM incident_reports");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            out.put("messages", rs.getLong(1));
        }
        out.put("byType", groupCount(c, "SELECT type, COUNT(*) FROM incidents GROUP BY type ORDER BY type"));
        out.put("byStatus", groupCount(c, "SELECT status, COUNT(*) FROM incidents GROUP BY status ORDER BY status"));
        Map<String, Object> byLabel = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT priority_label, COUNT(*), AVG(CASE WHEN first_arrival_at IS NOT NULL "
                        + "THEN first_arrival_at - created_at END) FROM incidents GROUP BY priority_label");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                double avg = rs.getDouble(3);
                byLabel.put(rs.getString(1), Map.of("count", rs.getLong(2), "avgResponseMs", rs.wasNull() ? -1 : avg));
            }
        }
        out.put("byPriority", byLabel);
        return out;
    }

    private static Map<String, Long> groupCount(Connection c, String sql) throws SQLException {
        Map<String, Long> m = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) m.put(rs.getString(1), rs.getLong(2));
        }
        return m;
    }
}
