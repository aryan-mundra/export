package com.bnpp.export.repository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * The Synthesis summaries already worked out, in ver_export_synthesis: one row per (newer version, older version), the
 * summary as JSON. Data versions never change once stored, so a summary stays true; rows are only added.
 */
@Repository
public class SynthesisRepository {

    private final JdbcTemplate jdbc;

    public SynthesisRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> find(Long afterId, Long beforeId) {
        return jdbc.query("SELECT summary FROM ver_export_synthesis WHERE after_version_id = ? AND before_version_id = ?",
                (rs, i) -> rs.getString(1), afterId, beforeId).stream().findFirst();
    }

    /** Saves a summary; when another request saved the same pair meanwhile, keeps that one (they are equal). */
    public void save(Long afterId, Long beforeId, String summary) {
        try {
            jdbc.update("INSERT INTO ver_export_synthesis (after_version_id, before_version_id, summary, created_at) VALUES (?, ?, ?, ?)",
                    afterId, beforeId, summary, Timestamp.valueOf(LocalDateTime.now()));
        } catch (DataIntegrityViolationException ignored) {
            // Saved by another request in the meantime.
        }
    }
}
