package com.example.dispatch.persistence;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.io.Closeable;

/** Owns the pooled DataSource (HikariCP is used for pooling only). */
public final class Database implements Closeable {
    private final HikariDataSource ds;
    private final Dialect dialect;
    private final TransactionRunner tx;

    public Database(DbConfig cfg) {
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(cfg.url());
        hc.setUsername(cfg.user());
        hc.setPassword(cfg.password());
        hc.setMaximumPoolSize(cfg.poolSize());
        hc.setMinimumIdle(Math.min(2, cfg.poolSize()));
        hc.setConnectionTimeout(10_000);
        hc.setPoolName("dispatch-pool");
        this.ds = new HikariDataSource(hc);
        this.dialect = Dialect.fromUrl(cfg.url());
        this.tx = new TransactionRunner(ds);
    }

    public DataSource dataSource() { return ds; }
    public Dialect dialect() { return dialect; }
    public TransactionRunner tx() { return tx; }
    public int poolSize() { return ds.getMaximumPoolSize(); }
    public String url() { return ds.getJdbcUrl(); }

    @Override
    public void close() { ds.close(); }
}
