# Export module tables

## Rules

1. **Every table the module writes is named `ver_export_<thing>`**, which keeps them together and clear of REGLISS's
   own tables.
2. **The module never writes to source tables.** The tables of the groups (discovered from the foreign keys of the source schema) are read only.
3. **History is only added to.** Data versions, deliveries and audit entries are never changed or deleted; a retry
   adds a new delivery beside the old one. Send and file rows hold the current state of a send.
4. **Every change names who made it.** Each write adds a row to `ver_export_audit` with the signed-in user, or
   `system` for work no user started. Background sends carry the user who started them.
5. **Every delivered file can be proven.** Each delivery records the file's SHA-256 hash and an archived copy; History's
   *Check proof* compares them.
6. **Lists are versioned, not edited.** Saving a list adds a version; approving one puts it in use.
7. **Four eyes on every list.** A List Owner approves, rejects or sends back each version, and cannot decide on a
   version they submitted. Rejecting or sending back needs a written reason.

## Who creates the tables

`db/oracle/ver-export-schema.sql`, kept by hand and reviewed like code; Hibernate never creates or alters a table, and
the module creates no table and no row at start-up. Run it once per database, as the tables' owner (SQL Developer's Run
Script, or `sqlplus @ver-export-schema.sql`). `reset-export-tables.sql` drops the module's tables (test databases only),
so the script can be run again. Users are added with `create-user.sql`. See `docs/oracle-setup.md`.

Oracle types: ids are `NUMBER(19)` identity columns, flags `NUMBER(1)` (0 or 1), texts `VARCHAR2(n CHAR)` (error
messages and audit details `VARCHAR2(4000)`, cut to fit in bytes), JSON documents `CLOB` (the records of data versions: `BLOB`, UTF-8), times `TIMESTAMP(6)`. Every
name has at most 30 characters, so the script also runs on Oracle 19c (the oldest version the application supports).

## The tables

| Table | One row per | Holds |
|---|---|---|
| `ver_export_user` | user | sign-in name, display name, password hash, role (MAKER / APPROVER) |
| `ver_export_list` | list | its name (unique whatever its case); its id is the `family_id` of its versions, subscribers, data versions and sends |
| `ver_export_subscriber` | subscriber | name, format, scope, mode, business line, region, delivery endpoint and its approval, the list it receives, active |
| `ver_export_template` | list version | name, version number, status (PENDING, APPROVED…), who submitted and reviewed it |
| `ver_export_template_field` | column of a list version | group table and column, its name in the file, how the table joins its group |
| `ver_export_template_filter` | value kept for a column | list version, table, column and one chosen value (several rows per column) |
| `ver_export_data_version` | data version | list, number, fingerprint, records per group, layout (groups, tables, XML names) |
| `ver_export_data_record` | content of a record, for the run of versions that hold it | list, group, key, first version, end version (empty while current), content hash, the nested record as JSON |
| `ver_export_data_stage` | key of a record of the version being taken (temporary, per transaction) | group, key, content hash, line in the take's working file |
| `ver_export_synthesis` | the Synthesis summary of two versions, saved the first time it is worked out | newer version, older version, the summary as JSON |
| `ver_export_job` | send | the data version sent, to whom, by whom, status and counters |
| `ver_export_job_subscriber` | subscriber file of a send | status, format (XML or CSV), records, file and archive paths, error, retries |
| `ver_export_delivery` | delivery attempt | file hash, record count, CFT tracking id, archive path, status |
| `ver_export_audit` | change | who did what to which send, subscriber or list, and when |

## What the database guarantees

* One list per name, whatever its case (unique index on `LOWER(name)`).
* Version numbers are given once per list (`UNIQUE (family_id, version_number)`, for list versions and data versions).
* At most one version of a list is in use (unique index on `CASE WHEN active = 1 THEN family_id END`).
* Subscribers, data versions, sends, files and deliveries point at rows that exist (foreign keys). A subscriber with
  history is deactivated, never deleted.
* Saving, approving and taking a version of a list lock the list's row (`SELECT ... FOR UPDATE`), so two of them never
  run at once for one list. A take that waited finds the version the other one stored and stores nothing.

## Data versions

A data version stores each record once, as JSON with sorted keys, empty values left out and related rows in a fixed
order, so equal data gives equal hashes. The version's fingerprint is the hash of its layout and every record hash:
taking a version when nothing changed returns the newest one and stores nothing. Synthesis joins two versions on
(group, key): equal hashes are unchanged records, which are never read.

A record's content is stored once for the whole run of versions that hold it: `first_version` is the first of them,
`end_version` the first version without it (empty while the newest version holds it). Version N is every record with
`first_version <= N` and `end_version` empty or above N. Taking a new version writes its records to a working
file and stages only their keys and hashes in `ver_export_data_stage`; then, in one transaction with the list locked:
the current records that are gone or changed get `end_version` = N, and the new or changed ones are inserted with
`first_version` = N, their documents read from the working file. Unchanged records are not
written, so a version costs space for what changed only.

Measured on 500,000 records (Oracle 23ai Free, one machine): the first version takes 277 MB (it took 458 MB as a full
copy with CLOB documents); a second version with 1% of the records changed adds 5,000 rows (a full copy added 458 MB),
and is taken in 19 s.
Staging only keys and hashes (and writing documents for new and changed records only) brought that second take to
about 12 s on the same data (14–16 s before), with the first take unchanged (about 20–24 s). A Synthesis summary of
two versions takes about 3 s the first time, then about 0.04 s, since it is saved.
