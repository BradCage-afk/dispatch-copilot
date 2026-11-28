package com.example.dispatch.persistence;

/** JDBC connection settings. Switching to MySQL/PostgreSQL only needs a different URL and driver jar. */
public record DbConfig(String url, String user, String password, int poolSize) {
    public static DbConfig h2File(String path) {
        return new DbConfig("jdbc:h2:file:" + path + ";DB_CLOSE_ON_EXIT=FALSE", "sa", "", 10);
    }

    public static DbConfig h2Memory(String name) {
        return new DbConfig("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1", "sa", "", 10);
    }
}
