package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.repository.Tx;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Minimal PreparedStatement helper. Every value is bound as a parameter;
 * callers only pass constant SQL text.
 */
final class Jdbc {
    private Jdbc() {
    }

    @FunctionalInterface
    interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    static <T> List<T> query(Tx tx, String sql, RowMapper<T> mapper, Object... params) {
        Connection c = SqliteTx.connection(tx);
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> out = new ArrayList<>();
                while (rs.next()) {
                    out.add(mapper.map(rs));
                }
                return out;
            }
        } catch (SQLException e) {
            throw SqlErrors.translate("query", e);
        }
    }

    static <T> Optional<T> queryOne(Tx tx, String sql, RowMapper<T> mapper, Object... params) {
        List<T> rows = query(tx, sql, mapper, params);
        if (rows.size() > 1) {
            throw new IllegalStateException("expected at most one row");
        }
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    static long queryLong(Tx tx, String sql, Object... params) {
        return queryOne(tx, sql, rs -> rs.getLong(1), params).orElse(0L);
    }

    static int update(Tx tx, String sql, Object... params) {
        Connection c = SqliteTx.connection(tx);
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw SqlErrors.translate("update", e);
        }
    }

    /** Executes an INSERT ... RETURNING id statement. */
    static long insertReturningId(Tx tx, String sql, Object... params) {
        return queryOne(tx, sql, rs -> rs.getLong(1), params)
                .orElseThrow(() -> new IllegalStateException("insert returned no id"));
    }

    private static void bind(PreparedStatement ps, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            int idx = i + 1;
            if (p == null) {
                ps.setNull(idx, Types.NULL);
            } else if (p instanceof String s) {
                ps.setString(idx, s);
            } else if (p instanceof Integer n) {
                ps.setInt(idx, n);
            } else if (p instanceof Long n) {
                ps.setLong(idx, n);
            } else if (p instanceof Boolean b) {
                ps.setInt(idx, b ? 1 : 0);
            } else {
                throw new IllegalArgumentException("unsupported parameter type " + p.getClass().getName());
            }
        }
    }

    static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int v = rs.getInt(column);
        return rs.wasNull() ? null : v;
    }

    /** Escapes LIKE wildcards; use with {@code ESCAPE '\'}. */
    static String likeContains(String text) {
        String escaped = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
