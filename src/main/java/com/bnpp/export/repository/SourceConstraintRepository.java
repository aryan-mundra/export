package com.bnpp.export.repository;

import com.bnpp.export.util.SqlUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.util.List;

/**
 * Reads the primary keys and foreign keys of the source schema from Oracle's catalog ({@code ALL_CONSTRAINTS} and
 * {@code ALL_CONS_COLUMNS}), so the module learns how the tables relate without a configuration file.
 *
 * <p>One row per constrained column. For a PRIMARY KEY the referenced columns are null; for a FOREIGN KEY they
 * name the table and column it points to (matched on the column's position, right for keys of several columns).
 * The connected user sees the tables it may read: with the source tables in another schema, it needs SELECT on them.
 * Names come back as {@link SqlUtils#displayName display names} (lower case for names created without quotes).
 */
@Repository
public class SourceConstraintRepository {

    /** The constraint types the module needs. */
    public static final String PRIMARY_KEY = "PRIMARY KEY";
    public static final String FOREIGN_KEY = "FOREIGN KEY";

    /** One constrained column of a table, and for a foreign key the column it references. */
    public record Constraint(String schema, String table, String column, String name, String type, int position,
                             String refSchema, String refTable, String refColumn) {
    }

    private static final String SQL = """
            SELECT c.owner AS table_schema, c.table_name, cc.column_name, c.constraint_name,
                   CASE c.constraint_type WHEN 'P' THEN 'PRIMARY KEY' ELSE 'FOREIGN KEY' END AS constraint_type,
                   cc.position AS ordinal_position,
                   rc.owner AS ref_schema, rc.table_name AS ref_table, rc.column_name AS ref_column
              FROM all_constraints c
              JOIN all_cons_columns cc
                ON cc.owner = c.owner
               AND cc.constraint_name = c.constraint_name
               AND cc.table_name = c.table_name
              LEFT JOIN all_cons_columns rc
                ON c.constraint_type = 'R'
               AND rc.owner = c.r_owner
               AND rc.constraint_name = c.r_constraint_name
               AND rc.position = cc.position
             WHERE c.constraint_type IN ('P', 'R')
               AND (c.owner = ? OR c.owner = UPPER(?))
               AND c.table_name NOT LIKE 'BIN$%'
             ORDER BY c.table_name, constraint_type, c.constraint_name, cc.position
            """;

    private final JdbcTemplate jdbc;

    public SourceConstraintRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The schema the connection currently uses (the connected user's own schema unless CURRENT_SCHEMA was changed). */
    public String currentSchema() {
        return SqlUtils.displayName(jdbc.execute((Connection connection) -> connection.getSchema()));
    }

    /** Every primary key and foreign key column of the schema, found by its name as written or in upper case. */
    public List<Constraint> find(String schema) {
        return jdbc.query(SQL, (rs, i) -> new Constraint(name(rs.getString("table_schema")), name(rs.getString("table_name")),
                name(rs.getString("column_name")), rs.getString("constraint_name"), rs.getString("constraint_type"), rs.getInt("ordinal_position"),
                name(rs.getString("ref_schema")), name(rs.getString("ref_table")), name(rs.getString("ref_column"))), schema.trim(), schema.trim());
    }

    private static String name(String catalogName) {
        return SqlUtils.displayName(catalogName);
    }
}
