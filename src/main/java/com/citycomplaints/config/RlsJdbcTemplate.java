package com.citycomplaints.config;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * RLS-aware JDBC wrapper.
 *
 * Mirrors Python's get_connection() context manager from database.py:
 * opens a transaction, sets PostgreSQL session variables app.city_id and
 * app.department_id (SET LOCAL — cleared on transaction end), then executes
 * the caller's work. The RLS policies on complaints/complaint_groups use
 * these variables to filter rows automatically.
 */
@Component
public class RlsJdbcTemplate {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate txTemplate;

    public RlsJdbcTemplate(JdbcTemplate jdbc, TransactionTemplate txTemplate) {
        this.jdbc = jdbc;
        this.txTemplate = txTemplate;
    }

    /**
     * Execute work within a transaction that has RLS session variables set.
     * The Function receives the JdbcTemplate and can use it freely — all
     * queries share the same connection with RLS applied.
     */
    public <T> T withRls(UUID cityId, UUID deptId, Function<JdbcTemplate, T> fn) {
        return txTemplate.execute(status -> {
            // set_config(name, value, is_local=true) — variable is cleared at COMMIT/ROLLBACK
            jdbc.queryForObject(
                "SELECT set_config('app.city_id', ?, true), set_config('app.department_id', ?, true)",
                String.class,
                cityId.toString(), deptId.toString()
            );
            return fn.apply(jdbc);
        });
    }

    /**
     * Convenience overload for void operations (e.g. UPDATE/DELETE with no return).
     */
    public void withRls(UUID cityId, UUID deptId, Supplier<Void> fn) {
        withRls(cityId, deptId, j -> { fn.get(); return null; });
    }

    /**
     * Expose the underlying JdbcTemplate for use inside withRls() lambdas
     * that need PreparedStatementCreator for complex types (arrays, etc.).
     */
    public JdbcTemplate getJdbc() {
        return jdbc;
    }
}
