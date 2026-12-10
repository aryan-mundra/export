-- Upgrade 3: a subscriber can receive CSV as well as XML, so each file of a send records its format (a subscriber with
-- both gets two files). Existing files are XML. For a database brought up to date with 2-record-ranges.sql; a database
-- created with the current ver-export-schema.sql already has this: do not run it there.
--
-- Run once, as the owner of the ver_export_ tables (the application may stay up).
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

ALTER TABLE ver_export_job_subscriber ADD (format_type VARCHAR2(20 CHAR) DEFAULT 'XML' NOT NULL);
