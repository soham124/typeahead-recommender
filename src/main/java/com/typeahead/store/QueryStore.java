package com.typeahead.store;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.function.Consumer;

public final class QueryStore implements AutoCloseable {

    private static final String UPSERT =
            "INSERT INTO queries (query, count) VALUES (?, ?) "
            + "ON CONFLICT (query) DO UPDATE SET count = queries.count + EXCLUDED.count";

    private final DataSource dataSource;

    public QueryStore(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public static QueryStore fromEnv() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(envOr("JDBC_URL", "jdbc:postgresql://localhost:5433/typeahead"));
        config.setUsername(envOr("DB_USER", "typeahead"));
        config.setPassword(envOr("DB_PASSWORD", "typeahead"));
        config.setMaximumPoolSize(8);
        config.setPoolName("typeahead-pool");
        return new QueryStore(new HikariDataSource(config));
    }

    public void initSchema() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS queries (query TEXT PRIMARY KEY, count BIGINT NOT NULL)");
        } catch (SQLException e) {
            throw new IllegalStateException("initSchema failed", e);
        }
    }

    public void upsertCounts(Map<String, Integer> increments) {
        if (increments.isEmpty()) {
            return;
        }
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(UPSERT)) {
                for (Map.Entry<String, Integer> entry : increments.entrySet()) {
                    ps.setString(1, entry.getKey());
                    ps.setInt(2, entry.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            conn.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("upsertCounts failed", e);
        }
    }

    public long loadAll(Consumer<QueryCount> consumer) {
        long count = 0;
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (Statement stmt = conn.createStatement()) {
                stmt.setFetchSize(10_000);
                try (ResultSet rs = stmt.executeQuery("SELECT query, count FROM queries")) {
                    while (rs.next()) {
                        consumer.accept(new QueryCount(rs.getString(1), rs.getLong(2)));
                        count++;
                    }
                }
            }
            conn.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("loadAll failed", e);
        }
        return count;
    }

    @Override
    public void close() {
        if (dataSource instanceof HikariDataSource hikari) {
            hikari.close();
        }
    }

    private static String envOr(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
