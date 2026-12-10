package com.bnpp.export.repository;

import com.bnpp.export.dto.ListSummaryResponse;
import com.bnpp.export.dto.ListSummaryResponse.DataRef;
import com.bnpp.export.dto.ListSummaryResponse.VersionRef;
import com.bnpp.export.util.SqlUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Locale;

/**
 * Every list in one query, one row each: its newest version, the version in use and its newest data version, each found
 * through the indexes on (family_id, version_number), without reading the versions' columns.
 */
@Repository
public class ListSummaryRepository {

    private static final String SQL = """
            SELECT l.id, l.name,
                   u.id AS use_id, u.version_number AS use_number, u.status AS use_status, u.created_by AS use_by,
                   t.id AS last_id, t.version_number AS last_number, t.status AS last_status, t.created_by AS last_by,
                   (SELECT COUNT(*) FROM ver_export_data_version c WHERE c.family_id = l.id) AS data_versions,
                   d.id AS data_id, d.version_number AS data_number, d.record_count AS data_records, d.created_at AS data_at
              FROM ver_export_list l
              JOIN ver_export_template t
                ON t.family_id = l.id
               AND t.version_number = (SELECT MAX(m.version_number) FROM ver_export_template m WHERE m.family_id = l.id)
              LEFT JOIN ver_export_template u ON u.family_id = l.id AND u.active = 1
              OUTER APPLY (SELECT x.id, x.version_number, x.record_count, x.created_at
                             FROM ver_export_data_version x
                            WHERE x.family_id = l.id
                            ORDER BY x.version_number DESC
                            FETCH FIRST 1 ROW ONLY) d
             WHERE LOWER(l.name) LIKE ? ESCAPE '\\'
             ORDER BY l.name, l.id
            """;

    private final JdbcTemplate jdbc;

    public ListSummaryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The lists whose name contains {@code query} (any case; every list when it is blank), by name. */
    public List<ListSummaryResponse> find(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return jdbc.query(SQL, (rs, i) -> row(rs), "%" + SqlUtils.likeEscape(needle) + "%");
    }

    private static ListSummaryResponse row(ResultSet rs) throws SQLException {
        long useId = rs.getLong("use_id");
        VersionRef inUse = rs.wasNull() ? null
                : new VersionRef(useId, rs.getInt("use_number"), rs.getString("use_status"), rs.getString("use_by"));
        VersionRef latest = new VersionRef(rs.getLong("last_id"), rs.getInt("last_number"), rs.getString("last_status"), rs.getString("last_by"));
        long dataId = rs.getLong("data_id");
        DataRef newest = null;
        if (!rs.wasNull()) {
            Timestamp at = rs.getTimestamp("data_at");
            newest = new DataRef(dataId, rs.getInt("data_number"), rs.getLong("data_records"), at == null ? null : at.toLocalDateTime());
        }
        return new ListSummaryResponse(rs.getLong("id"), rs.getString("name"), inUse, latest, rs.getLong("data_versions"), newest);
    }
}
