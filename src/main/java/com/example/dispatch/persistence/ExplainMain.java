package com.example.dispatch.persistence;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.PriorityLabel;
import com.example.dispatch.domain.Vulnerable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

/**
 * EXPLAIN and timing of the open-queue query before and after its index, on a table of N incidents
 * (99% resolved, like a long-running centre). ./explain.sh [rows=100000]
 */
public final class ExplainMain {
    public static void main(String[] args) throws Exception {
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 100_000;
        try (Database db = new Database(new DbConfig("jdbc:h2:mem:explain;DB_CLOSE_DELAY=-1;OPTIMIZE_REUSE_RESULTS=FALSE", "sa", "", 2))) {
            SchemaInitializer.apply(db);
            Daos d = Daos.jdbc(db);
            Random r = new Random(1);
            List<Incident> batch = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                Incident i = new Incident();
                i.type = IncidentType.values()[r.nextInt(6)];
                i.severity = 1 + r.nextInt(5);
                i.people = 1;
                i.hazards = EnumSet.noneOf(Hazard.class);
                i.vulnerable = EnumSet.noneOf(Vulnerable.class);
                i.summary = "x";
                i.locationName = "x";
                i.point = new GeoPoint(12.9, 77.6);
                i.priorityScore = r.nextDouble() * 100;
                i.priorityLabel = PriorityLabel.of(i.priorityScore);
                i.status = r.nextDouble() < 0.99 ? IncidentStatus.RESOLVED : IncidentStatus.values()[r.nextInt(4)];
                i.language = "English";
                i.extractor = "history";
                i.originalText = "x";
                i.createdAt = k * 1000L;
                batch.add(i);
                if (batch.size() == 5000) { List<Incident> b = batch; d.tx().run(c -> d.incidents().insertBatch(c, b)); batch = new ArrayList<>(); }
            }
            List<Incident> b = batch;
            d.tx().run(c -> d.incidents().insertBatch(c, b));
            System.out.printf("Table incidents: %d rows, %d open%n", n,
                    d.tx().<Long>read(c -> scalar(c, "SELECT COUNT(*) FROM incidents WHERE status <> 'RESOLVED'")));
            String sql = JdbcIncidentDao.OPEN_QUEUE_SQL;
            d.tx().run(c -> exec(c, "DROP INDEX idx_incidents_status_priority"));
            report(d, "BEFORE (no index)", sql);
            d.tx().run(c -> exec(c, "CREATE INDEX idx_incidents_status_priority ON incidents(status, priority_score)"));
            d.tx().run(c -> exec(c, "ANALYZE"));
            report(d, "AFTER (idx_incidents_status_priority)", sql);
            report(d, "FOR COMPARISON: status <> 'RESOLVED' (cannot use the index)",
                    sql.replace("status IN (?, ?, ?, ?)", "status <> 'RESOLVED' AND ? IS NOT NULL AND ? IS NOT NULL AND ? IS NOT NULL AND ? IS NOT NULL"));
        }
    }

    static void report(Daos d, String title, String sql) {
        d.tx().read(c -> {
            System.out.println("\n== " + title);
            try (PreparedStatement ps = c.prepareStatement("EXPLAIN " + sql)) {
                bind(ps);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); System.out.println(rs.getString(1).replaceAll("\\s+", " ")
                        .replaceAll("SELECT .*? FROM", "SELECT ... FROM")); }
            }
            for (int w = 0; w < 5; w++) run(c, sql);
            int reps = 30;
            long t0 = System.nanoTime();
            for (int k = 0; k < reps; k++) run(c, sql);
            System.out.printf("mean query time: %.2f ms (%d runs)%n", (System.nanoTime() - t0) / 1e6 / reps, reps);
            return null;
        });
    }

    static void bind(PreparedStatement ps) throws java.sql.SQLException {
        Object[] s = JdbcIncidentDao.OPEN_STATUSES;
        for (int k = 0; k < s.length; k++) ps.setObject(k + 1, s[k]);
    }

    static void run(Connection c, String sql) throws java.sql.SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) { rs.getLong(1); } }
        }
    }

    static long scalar(Connection c, String sql) throws java.sql.SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) { rs.next(); return rs.getLong(1); }
    }

    static void exec(Connection c, String sql) throws java.sql.SQLException {
        try (Statement st = c.createStatement()) { st.execute(sql); }
    }
}
