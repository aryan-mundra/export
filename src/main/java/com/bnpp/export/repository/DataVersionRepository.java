package com.bnpp.export.repository;

import com.bnpp.export.model.DataVersion;
import com.bnpp.export.model.RecordChange;
import com.bnpp.export.util.SqlUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Data versions of lists: one header row per version in ver_export_data_version, and the records in
 * ver_export_data_record. A record's content is stored once, with the range of the list's versions that hold it:
 * from {@code first_version} up to, not including, {@code end_version} (empty while the newest version holds it).
 * A new version adds only the records that are new or changed, and ends the ones that changed or went.
 *
 * <p>The records of version N are those with {@code first_version <= N} and {@code end_version} empty or above N.
 * Comparison queries: records in both versions are joined on (group, key), and records in only one of them are
 * found with NOT EXISTS. The record JSON is a BLOB (UTF-8): it is only read, never compared, sorted or made DISTINCT.
 */
@Repository
public class DataVersionRepository {

    private static final String VERSIONS = "ver_export_data_version";
    private static final String RECORDS = "ver_export_data_record";
    private static final String STAGE = "ver_export_data_stage";
    /**
     * The records of one version, {@code r}: binds are the list, then the version number twice ({@link At#binds}).
     * Given as values (not joined to the header), so Oracle reads them in key order along the primary key.
     */
    private static final String IN_VERSION = " r.family_id = ? AND r.first_version <= ? AND (r.end_version IS NULL OR r.end_version > ?)";
    /** The records of one version as a table (binds as for {@link #IN_VERSION}): group_name, record_key, record_hash, doc. */
    private static final String VERSION_RECORDS = "(SELECT r.group_name, r.record_key, r.record_hash, r.doc FROM " + RECORDS + " r WHERE"
            + IN_VERSION + ")";
    private static final String COLUMNS = "id, family_id, template_id, template_version, list_name, version_number, record_count, "
            + "group_counts, created_by, created_at";
    /** The group counts of a version, as JSON (properties in declared order, as with Jackson 2). */
    private static final ObjectMapper JSON = JsonMapper.builder().disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY).build();

    private final JdbcTemplate jdbc;

    public DataVersionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ versions

    public Optional<DataVersion> find(Long id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM " + VERSIONS + " WHERE id = ?", (rs, i) -> version(rs), id).stream().findFirst();
    }

    /** One page of the versions of one list, newest first. */
    public List<DataVersion> findByFamily(Long familyId, int offset, int limit) {
        return jdbc.query("SELECT " + COLUMNS + " FROM " + VERSIONS + " WHERE family_id = ? ORDER BY version_number DESC"
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY", (rs, i) -> version(rs), familyId, offset, limit);
    }

    public long countByFamily(Long familyId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + VERSIONS + " WHERE family_id = ?", Long.class, familyId);
    }

    public Optional<DataVersion> findLatest(Long familyId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM " + VERSIONS + " WHERE family_id = ? ORDER BY version_number DESC FETCH FIRST 1 ROWS ONLY",
                (rs, i) -> version(rs), familyId).stream().findFirst();
    }

    /** Locks the list's row until the transaction ends: versions of one list are stored one at a time. */
    public void lockList(Long familyId) {
        jdbc.queryForList("SELECT id FROM ver_export_list WHERE id = ? FOR UPDATE", Long.class, familyId);
    }

    public String fingerprint(Long id) {
        return jdbc.queryForObject("SELECT fingerprint FROM " + VERSIONS + " WHERE id = ?", String.class, id);
    }

    public String layout(Long id) {
        return jdbc.queryForObject("SELECT layout FROM " + VERSIONS + " WHERE id = ?", String.class, id);
    }

    public int nextNumber(Long familyId) {
        Integer last = jdbc.queryForObject("SELECT MAX(version_number) FROM " + VERSIONS + " WHERE family_id = ?", Integer.class, familyId);
        return last == null ? 1 : last + 1;
    }

    /** Stores a version header and returns its id. */
    public Long insert(Long familyId, Long templateId, int templateVersion, String listName, int number, String fingerprint,
                       long records, Map<String, Long> groups, String layout, String createdBy) {
        jdbc.update("INSERT INTO " + VERSIONS + " (family_id, template_id, template_version, list_name, version_number, fingerprint, "
                        + "record_count, group_counts, layout, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                familyId, templateId, templateVersion, listName, number, fingerprint, records, json(groups), layout, createdBy,
                Timestamp.valueOf(LocalDateTime.now()));
        return jdbc.queryForObject("SELECT id FROM " + VERSIONS + " WHERE family_id = ? AND version_number = ?", Long.class, familyId, number);
    }

    // ------------------------------------------------------------------ storing records

    /**
     * Stages the keys of the version being taken (in this transaction only): each row is {group, key, hash, line}, where
     * line is the record's line in the take's staging file. {@link #endChanged} and {@link #newLines} then work out what changed.
     */
    public void stage(List<Object[]> rows) {
        jdbc.batchUpdate("INSERT INTO " + STAGE + " (group_name, record_key, record_hash, line_no) VALUES (?, ?, ?, ?)", rows);
    }

    /** A (group, key) staged twice, if any: [group, key]. */
    public Optional<String[]> stagedTwice() {
        return jdbc.query("SELECT group_name, record_key FROM " + STAGE + " GROUP BY group_name, record_key HAVING COUNT(*) > 1"
                + " FETCH FIRST 1 ROWS ONLY", (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}).stream().findFirst();
    }

    /**
     * Ends at version {@code number} the current records of the list that are gone or changed in the staged version.
     * Afterwards the list's current records are exactly its unchanged ones. The list must be locked ({@link #lockList}).
     */
    public void endChanged(Long familyId, int number) {
        jdbc.update("UPDATE " + RECORDS + " r SET r.end_version = ? WHERE r.family_id = ? AND r.end_version IS NULL"
                + " AND NOT EXISTS (SELECT 1 FROM " + STAGE + " s WHERE s.group_name = r.group_name"
                + " AND s.record_key = r.record_key AND s.record_hash = r.record_hash)", number, familyId);
    }

    /**
     * The staging-file lines of the new and changed records (staged, with no current record of the same key once
     * {@link #endChanged} ran), in increasing order, given one at a time. The query reads the data as it was when it
     * started, so records written by {@code line} meanwhile do not change what it gives.
     */
    public void newLines(Long familyId, java.util.function.LongConsumer line) {
        jdbc.query("SELECT s.line_no FROM " + STAGE + " s WHERE NOT EXISTS (SELECT 1 FROM " + RECORDS + " r WHERE r.family_id = ?"
                + " AND r.group_name = s.group_name AND r.record_key = s.record_key AND r.end_version IS NULL) ORDER BY s.line_no",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> line.accept(rs.getLong(1)), familyId);
    }

    /** Writes new or changed records, starting at version {@code number}: each row is {group, key, hash, document}. */
    public void insertRecords(Long familyId, int number, List<Object[]> rows) {
        List<Object[]> encoded = rows.stream()
                .map(row -> new Object[] {familyId, row[0], row[1], number, row[2], bytes((String) row[3])}).toList();
        jdbc.batchUpdate("INSERT INTO " + RECORDS + " (family_id, group_name, record_key, first_version, record_hash, doc)"
                + " VALUES (?, ?, ?, ?, ?, ?)", encoded);
    }

    // ------------------------------------------------------------------ reading records

    /** Where a version's records are: its list and its number (a version that does not exist holds no record). */
    private record At(long family, int number) {

        Object[] binds() {
            return new Object[] {family, number, number};
        }
    }

    private At at(Long versionId) {
        return jdbc.query("SELECT family_id, version_number FROM " + VERSIONS + " WHERE id = ?",
                (rs, i) -> new At(rs.getLong(1), rs.getInt(2)), versionId).stream().findFirst().orElse(new At(-1, -1));
    }

    /** The binds of each version given (as {@link At#binds}) followed by the other values, in order. */
    private Object[] binds(Object... parts) {
        List<Object> all = new ArrayList<>();
        for (Object part : parts) {
            if (part instanceof At at) {
                all.addAll(List.of(at.binds()));
            } else {
                all.add(part);
            }
        }
        return all.toArray();
    }

    /** The next page of a group's records in key order, after {@code afterKey}: [key, doc]. */
    public List<String[]> page(Long versionId, String group, String afterKey, int limit) {
        At at = at(versionId);
        return jdbc.query("SELECT r.record_key, r.doc FROM " + RECORDS + " r WHERE" + IN_VERSION + " AND r.group_name = ?"
                        + (afterKey == null ? "" : " AND r.record_key > ?") + " ORDER BY r.record_key FETCH FIRST " + limit + " ROWS ONLY",
                (rs, i) -> new String[] {rs.getString(1), text(rs.getBytes(2))},
                afterKey == null ? binds(at, group) : binds(at, group, afterKey));
    }

    public Optional<String> doc(Long versionId, String group, String key) {
        return jdbc.query("SELECT r.doc FROM " + RECORDS + " r WHERE" + IN_VERSION + " AND r.group_name = ? AND r.record_key = ?",
                (rs, i) -> text(rs.getBytes(1)), binds(at(versionId), group, key)).stream().findFirst();
    }

    // ------------------------------------------------------------------ comparing two versions

    /** Per group: {added, removed, changed, unchanged} from {@code before} to {@code after}. */
    public Map<String, long[]> countChanges(Long afterId, Long beforeId) {
        At after = at(afterId);
        At before = at(beforeId);
        Map<String, long[]> counts = new LinkedHashMap<>();
        jdbc.query("SELECT a.group_name, SUM(CASE WHEN a.record_hash <> b.record_hash THEN 1 ELSE 0 END),"
                        + " SUM(CASE WHEN a.record_hash = b.record_hash THEN 1 ELSE 0 END)"
                        + " FROM " + VERSION_RECORDS + " a JOIN " + VERSION_RECORDS + " b ON b.group_name = a.group_name"
                        + " AND b.record_key = a.record_key GROUP BY a.group_name",
                rs -> {
                    long[] c = counts.computeIfAbsent(rs.getString(1), ignored -> new long[4]);
                    c[2] = rs.getLong(2);
                    c[3] = rs.getLong(3);
                }, binds(after, before));
        for (int side = 0; side < 2; side++) {
            int index = side;
            jdbc.query("SELECT a.group_name, COUNT(*) FROM " + VERSION_RECORDS + " a WHERE NOT EXISTS (SELECT 1 FROM "
                            + VERSION_RECORDS + " b WHERE b.group_name = a.group_name AND b.record_key = a.record_key)"
                            + " GROUP BY a.group_name",
                    rs -> {
                        counts.computeIfAbsent(rs.getString(1), ignored -> new long[4])[index] = rs.getLong(2);
                    }, binds(side == 0 ? after : before, side == 0 ? before : after));
        }
        return counts;
    }

    /** The next page of a group's changed records (in both versions, different hashes): [key, after doc, before doc]. */
    public List<String[]> changedPage(Long afterId, Long beforeId, String group, String afterKey, int limit) {
        At after = at(afterId);
        At before = at(beforeId);
        return jdbc.query("SELECT a.record_key, a.doc, b.doc FROM " + VERSION_RECORDS + " a JOIN " + VERSION_RECORDS + " b"
                        + " ON b.group_name = a.group_name AND b.record_key = a.record_key"
                        + " WHERE a.group_name = ? AND a.record_hash <> b.record_hash"
                        + (afterKey == null ? "" : " AND a.record_key > ?") + " ORDER BY a.record_key FETCH FIRST " + limit + " ROWS ONLY",
                (rs, i) -> new String[] {rs.getString(1), text(rs.getBytes(2)), text(rs.getBytes(3))},
                afterKey == null ? binds(after, before, group) : binds(after, before, group, afterKey));
    }

    /** A record of either version, with both sides' hash and content (null on the side it is missing from). */
    public record Compared(String key, String afterHash, String beforeHash, String afterDoc, String beforeDoc) {

        public RecordChange change() {
            if (afterHash == null) {
                return RecordChange.REMOVED;
            }
            if (beforeHash == null) {
                return RecordChange.ADDED;
            }
            return afterHash.equals(beforeHash) ? RecordChange.UNCHANGED : RecordChange.CHANGED;
        }
    }

    /**
     * One page of a group's records across both versions, filtered by change and key text: the total and the page.
     * {@code knownTotal}, when given, is the total already known (it is then not counted again).
     */
    public Map.Entry<Long, List<Compared>> compared(Long afterId, Long beforeId, String group, RecordChange.Filter filter, String query,
                                                     int offset, int limit, Long knownTotal) {
        At after = at(afterId);
        At before = at(beforeId);
        // Every key of either version once: the newer version's records (with the older one's when present), then
        // the older version's records missing from the newer one.
        String union = "SELECT a.record_key AS record_key, a.record_hash AS after_hash, b.record_hash AS before_hash,"
                + " a.doc AS after_doc, b.doc AS before_doc"
                + " FROM " + VERSION_RECORDS + " a LEFT JOIN " + VERSION_RECORDS + " b ON b.group_name = a.group_name"
                + " AND b.record_key = a.record_key WHERE a.group_name = ?"
                + " UNION ALL SELECT b.record_key, CAST(NULL AS VARCHAR2(64)), b.record_hash, TO_BLOB(NULL), b.doc FROM " + VERSION_RECORDS + " b"
                + " WHERE b.group_name = ? AND NOT EXISTS (SELECT 1 FROM " + VERSION_RECORDS + " x"
                + " WHERE x.group_name = b.group_name AND x.record_key = b.record_key)";
        String from = " FROM (" + union + ") u WHERE " + switch (filter) {
            case ADDED -> "u.before_hash IS NULL";
            case REMOVED -> "u.after_hash IS NULL";
            case CHANGED -> "u.after_hash IS NOT NULL AND u.before_hash IS NOT NULL AND u.after_hash <> u.before_hash";
            case UNCHANGED -> "u.after_hash = u.before_hash";
            case ALL -> "1 = 1";
            case CHANGES -> "(u.after_hash IS NULL OR u.before_hash IS NULL OR u.after_hash <> u.before_hash)";
        };
        List<Object> binds = new ArrayList<>(List.of(binds(after, before, group, before, group, after)));
        if (query != null && !query.isBlank()) {
            from += " AND LOWER(u.record_key) LIKE ? ESCAPE '\\'";
            binds.add("%" + SqlUtils.likeEscape(query.trim().toLowerCase(java.util.Locale.ROOT)) + "%");
        }
        Long total = knownTotal != null ? knownTotal : jdbc.queryForObject("SELECT COUNT(*)" + from, Long.class, binds.toArray());
        List<Object> pageBinds = new ArrayList<>(binds);
        pageBinds.add(offset);
        pageBinds.add(limit);
        List<Compared> page = jdbc.query("SELECT u.record_key, u.after_hash, u.before_hash, u.after_doc, u.before_doc" + from
                        + " ORDER BY u.record_key OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                (rs, i) -> new Compared(rs.getString(1), rs.getString(2), rs.getString(3), text(rs.getBytes(4)), text(rs.getBytes(5))),
                pageBinds.toArray());
        return Map.entry(total == null ? 0L : total, page);
    }

    // ------------------------------------------------------------------ mapping

    private static DataVersion version(ResultSet rs) throws SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        return new DataVersion(rs.getLong("id"), rs.getLong("family_id"), rs.getLong("template_id"), rs.getInt("template_version"),
                rs.getString("list_name"), rs.getInt("version_number"), rs.getLong("record_count"), counts(rs.getString("group_counts")),
                rs.getString("created_by"), created == null ? null : created.toLocalDateTime());
    }

    private static Map<String, Long> counts(String json) {
        try {
            return json == null ? Map.of() : JSON.readValue(json, new TypeReference<LinkedHashMap<String, Long>>() { });
        } catch (JacksonException ex) {
            return Map.of();
        }
    }

    /** A record's JSON as stored (UTF-8). */
    private static byte[] bytes(String doc) {
        return doc.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(byte[] doc) {
        return doc == null ? null : new String(doc, StandardCharsets.UTF_8);
    }

    private static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
