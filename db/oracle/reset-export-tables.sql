-- Drops every table of the Export module (ver_export_*), so they can be created again, empty, with
-- ver-export-schema.sql. The source tables (the table groups) are not touched. Tables that do not exist are skipped.
-- Test databases only: this deletes users, lists, subscribers, data versions and send history.
-- Run as the owner of the tables (SQL Developer: Run Script, F5; or sqlplus @reset-export-tables.sql).
BEGIN
    FOR t IN (SELECT table_name FROM user_tables
               WHERE table_name IN ('VER_EXPORT_SYNTHESIS', 'VER_EXPORT_DATA_RECORD', 'VER_EXPORT_DATA_RECORD_V1', 'VER_EXPORT_DATA_STAGE',
                                    'VER_EXPORT_DATA_VERSION', 'VER_EXPORT_DELIVERY',
                                    'VER_EXPORT_AUDIT', 'VER_EXPORT_JOB_SUBSCRIBER', 'VER_EXPORT_JOB',
                                    'VER_EXPORT_TEMPLATE_FILTER', 'VER_EXPORT_TEMPLATE_FIELD', 'VER_EXPORT_SUBSCRIBER',
                                    'VER_EXPORT_TEMPLATE', 'VER_EXPORT_LIST', 'VER_EXPORT_USER')) LOOP
        EXECUTE IMMEDIATE 'DROP TABLE "' || t.table_name || '" CASCADE CONSTRAINTS PURGE';
    END LOOP;
END;
/
