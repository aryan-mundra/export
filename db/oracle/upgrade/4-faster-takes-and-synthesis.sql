-- Upgrade 4: a take stages only the keys and hashes of its records (the documents of new and changed records are
-- written straight from the take's file), and the Synthesis summary of two
-- versions is saved once worked out. Nothing is deleted: the staging table only holds rows during a take.
-- For a database brought up to date with 3-job-file-format.sql; a database created with the current
-- ver-export-schema.sql already has this: do not run it there.
--
-- Run once, as the owner of the ver_export_ tables, while no data version is being taken.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

DROP TABLE ver_export_data_stage;
CREATE GLOBAL TEMPORARY TABLE ver_export_data_stage (
    group_name  VARCHAR2(100 CHAR) NOT NULL,
    record_key  VARCHAR2(500 CHAR) NOT NULL,
    record_hash VARCHAR2(64 CHAR) NOT NULL,
    line_no     NUMBER(19) NOT NULL
) ON COMMIT DELETE ROWS;


CREATE TABLE ver_export_synthesis (
    after_version_id  NUMBER(19) NOT NULL REFERENCES ver_export_data_version (id),
    before_version_id NUMBER(19) NOT NULL REFERENCES ver_export_data_version (id),
    summary           CLOB NOT NULL,
    created_at        TIMESTAMP(6) DEFAULT SYSTIMESTAMP,
    CONSTRAINT pk_ver_export_synthesis PRIMARY KEY (after_version_id, before_version_id)
);
CREATE INDEX ix_ver_exp_synthesis_before ON ver_export_synthesis (before_version_id);
