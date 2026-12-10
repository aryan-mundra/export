-- Upgrade 2: data versions store each record once for all the versions that hold it (first_version, end_version),
-- instead of a full copy per version, and the record JSON as a UTF-8 BLOB instead of a CLOB. For a database brought up
-- to date with 1-list-table.sql. A database created with the current ver-export-schema.sql already has this: do not
-- run it there.
--
-- Run once, as the owner of the ver_export_ tables, with the application stopped (SQL Developer: Run Script, F5; or
-- sqlplus @2-record-ranges.sql). It stops at the first error. The old table is kept, renamed
-- ver_export_data_record_v1; once the application has been checked on the new one, drop it to free its space:
--   DROP TABLE ver_export_data_record_v1 PURGE;
--
-- The conversion keeps every version exactly as it was: a run of consecutive versions holding the same content for a
-- record (same hash) becomes one row. Checks at the end compare the records of every version both ways. If a check
-- fails, the new rows are not kept; put the old table back before running the application:
--   DROP TABLE ver_export_data_stage; DROP TABLE ver_export_data_record PURGE;
--   ALTER TABLE ver_export_data_record_v1 RENAME TO ver_export_data_record;
--   ALTER TABLE ver_export_data_record RENAME CONSTRAINT pk_ver_exp_data_record_v1 TO pk_ver_export_data_record;
--   ALTER INDEX pk_ver_exp_data_record_v1 RENAME TO pk_ver_export_data_record;
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

ALTER TABLE ver_export_data_record RENAME TO ver_export_data_record_v1;
ALTER TABLE ver_export_data_record_v1 RENAME CONSTRAINT pk_ver_export_data_record TO pk_ver_exp_data_record_v1;
ALTER INDEX pk_ver_export_data_record RENAME TO pk_ver_exp_data_record_v1;

CREATE TABLE ver_export_data_record (
    family_id     NUMBER(19) NOT NULL REFERENCES ver_export_list (id),
    group_name    VARCHAR2(100 CHAR) NOT NULL,
    record_key    VARCHAR2(500 CHAR) NOT NULL,
    first_version NUMBER(10) NOT NULL,
    end_version   NUMBER(10),
    record_hash   VARCHAR2(64 CHAR) NOT NULL,
    doc           BLOB NOT NULL,
    CONSTRAINT pk_ver_export_data_record PRIMARY KEY (family_id, group_name, record_key, first_version)
);

CREATE GLOBAL TEMPORARY TABLE ver_export_data_stage (
    group_name  VARCHAR2(100 CHAR) NOT NULL,
    record_key  VARCHAR2(500 CHAR) NOT NULL,
    record_hash VARCHAR2(64 CHAR) NOT NULL,
    doc         BLOB NOT NULL
) ON COMMIT DELETE ROWS;

-- seq: the version's position in its list (1, 2, 3...); next_number: the number of the list's next version, if any.
-- island: equal for consecutive versions in which a record has the same hash. Each island becomes one row, from its
-- first version to the version after its last (empty when its last version is the list's newest).
INSERT /*+ WITH_PLSQL */ INTO ver_export_data_record (family_id, group_name, record_key, first_version, end_version, record_hash, doc)
WITH
    FUNCTION utf8(text CLOB) RETURN BLOB IS
        result   BLOB;
        dest     INTEGER := 1;
        src      INTEGER := 1;
        context  INTEGER := DBMS_LOB.DEFAULT_LANG_CTX;
        warning  INTEGER;
    BEGIN
        DBMS_LOB.CREATETEMPORARY(result, TRUE);
        DBMS_LOB.CONVERTTOBLOB(result, text, DBMS_LOB.LOBMAXSIZE, dest, src, NLS_CHARSET_ID('AL32UTF8'), context, warning);
        RETURN result;
    END;
    versions AS (
        SELECT id, family_id, version_number,
               LEAD(version_number) OVER (PARTITION BY family_id ORDER BY version_number) AS next_number,
               ROW_NUMBER() OVER (PARTITION BY family_id ORDER BY version_number) AS seq
          FROM ver_export_data_version),
    held AS (
        SELECT v.family_id, o.group_name, o.record_key, o.record_hash, o.version_id, v.version_number, v.next_number, v.seq,
               v.seq - ROW_NUMBER() OVER (PARTITION BY v.family_id, o.group_name, o.record_key, o.record_hash ORDER BY v.seq) AS island
          FROM ver_export_data_record_v1 o JOIN versions v ON v.id = o.version_id),
    runs AS (
        SELECT family_id, group_name, record_key, record_hash,
               MIN(version_number) AS first_version,
               MAX(next_number) KEEP (DENSE_RANK LAST ORDER BY seq) AS end_version,
               MIN(version_id) KEEP (DENSE_RANK FIRST ORDER BY seq) AS first_version_id
          FROM held
         GROUP BY family_id, group_name, record_key, record_hash, island)
SELECT r.family_id, r.group_name, r.record_key, r.first_version, r.end_version, r.record_hash, utf8(o.doc)
  FROM runs r
  JOIN ver_export_data_record_v1 o
    ON o.version_id = r.first_version_id AND o.group_name = r.group_name AND o.record_key = r.record_key
/

-- Every version holds the same records (group, key, hash) as before, and the same number of them.
DECLARE
    differences NUMBER;
BEGIN
    SELECT COUNT(*) INTO differences FROM (
        (SELECT o.version_id, o.group_name, o.record_key, o.record_hash FROM ver_export_data_record_v1 o
         MINUS
         SELECT v.id, r.group_name, r.record_key, r.record_hash FROM ver_export_data_record r
           JOIN ver_export_data_version v ON r.family_id = v.family_id AND r.first_version <= v.version_number
                AND (r.end_version IS NULL OR r.end_version > v.version_number))
        UNION ALL
        (SELECT v.id, r.group_name, r.record_key, r.record_hash FROM ver_export_data_record r
           JOIN ver_export_data_version v ON r.family_id = v.family_id AND r.first_version <= v.version_number
                AND (r.end_version IS NULL OR r.end_version > v.version_number)
         MINUS
         SELECT o.version_id, o.group_name, o.record_key, o.record_hash FROM ver_export_data_record_v1 o));
    IF differences > 0 THEN
        RAISE_APPLICATION_ERROR(-20001, differences || ' records differ between the old and the new table: nothing is kept');
    END IF;
    SELECT COUNT(*) INTO differences FROM ver_export_data_version v
     WHERE v.record_count <> (SELECT COUNT(*) FROM ver_export_data_record r WHERE r.family_id = v.family_id
                                AND r.first_version <= v.version_number AND (r.end_version IS NULL OR r.end_version > v.version_number));
    IF differences > 0 THEN
        RAISE_APPLICATION_ERROR(-20002, differences || ' versions have another number of records: nothing is kept');
    END IF;
    SELECT COUNT(*) INTO differences FROM ver_export_data_record r WHERE NVL(DBMS_LOB.GETLENGTH(r.doc), 0) = 0;
    IF differences > 0 THEN
        RAISE_APPLICATION_ERROR(-20003, differences || ' records have no content: nothing is kept');
    END IF;
END;
/
COMMIT;

-- Statistics for the new table, so Oracle plans its queries on its real size from the start.
BEGIN
    DBMS_STATS.GATHER_TABLE_STATS(USER, 'VER_EXPORT_DATA_RECORD');
END;
/
