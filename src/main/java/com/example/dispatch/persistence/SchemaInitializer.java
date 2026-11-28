package com.example.dispatch.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Applies resources/db/schema.sql through plain JDBC at startup (no Flyway / Liquibase). */
public final class SchemaInitializer {
    private SchemaInitializer() {}

    public static void apply(Database db) {
        List<String> statements = statements(load("/db/schema.sql"));
        db.tx().run(c -> {
            try (Statement st = c.createStatement()) {
                for (String s : statements) {
                    try {
                        st.execute(db.dialect().adaptDdl(s));
                    } catch (SQLException e) {
                        // MySQL has no CREATE INDEX IF NOT EXISTS; an existing index is fine.
                        if (!(db.dialect() == Dialect.MYSQL && e.getErrorCode() == 1061)) throw e;
                    }
                }
            }
        });
    }

    static String load(String path) {
        try (InputStream in = SchemaInitializer.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("missing " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<String> statements(String script) {
        StringBuilder sb = new StringBuilder();
        for (String line : script.split("\n")) {
            String t = line.strip();
            if (t.startsWith("--") || t.isEmpty()) continue;
            sb.append(line).append('\n');
        }
        List<String> out = new ArrayList<>();
        for (String s : sb.toString().split(";")) if (!s.isBlank()) out.add(s.strip());
        return out;
    }
}
