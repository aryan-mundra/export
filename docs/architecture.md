# Code structure

The module is a Spring Boot application organised in layers. Each layer has one job and only calls the layer below
it.

```
com.bnpp.export
├── controller      REST endpoints only: mappings, request binding, response status
├── service         service interfaces: the contract each controller and service depends on
│   └── impl        their implementations (…ServiceImpl): business logic and validation
├── repository      data access: Spring Data JPA repositories for the module's tables, and JDBC repositories for
│                   the source tables (SourceTableRepository, GroupRecordRepository) and data versions
│                   (DataVersionRepository)
├── entity          JPA entities: the module's ver_export_* tables
├── model           internal domain types (TableGroup, GroupSelection, GroupRow, DataVersion, VersionLayout...)
├── dto             request and response objects of the API (records)
├── config          Spring configuration: security (session cookie, CORS) and the start-up recovery of interrupted sends
├── security        the signed-in user (CurrentUser, ExportPrincipal)
├── delivery        CFT adapters (CftDeliveryAdapter: mock or real)
├── exception       the module's exceptions and the one handler that turns them into responses
└── util            stateless helpers (SqlUtils, XmlNames, Hashing, OffsetPage, Texts)
```

## How it works

1. **Table groups** (discovered, no configuration file): `SourceConstraintRepository` reads the primary and foreign keys
   of the source schema from Oracle's catalog (`ALL_CONSTRAINTS`, `ALL_CONS_COLUMNS`; only the tables whose name starts with `export.source.table-prefix`,
   `gs_` by default, in any case; the other tables of the schema are ignored); `TableGroupBuilder` turns them into groups. A table with a one-column
   primary key and no foreign key is the **root** of a group (its primary key is the group's common key); every table whose
   foreign key points at a table of the group is related to it, level by level. `TableGroupService` checks every table and
   column against the database and keeps the result for 60 seconds. XML names come from the table names.
2. **Lists** (`FormatTemplateService`): columns picked from the group tables. Each group's key is always on the list.
   Every version is approved by a List Owner before subscribers receive it. A List Owner only reviews (approve, reject,
   request changes, and approve a pending endpoint): `SecurityConfig` refuses them every other call with 403, and the
   frontend shows them only the Approvals screen. Building lists, exports, sends, History and Subscribers are for the List Manager.
   **Filters:** any picked column can keep only some of its values. The choices are the distinct values in the data
   (`GET /api/format-templates/column-values`); the chosen ones are saved with the list version in
   `ver_export_template_filter`. `GroupRecordRepository` turns them into `WHERE` conditions, and for a related table
   into `EXISTS` subqueries, so a record with no related row holding a chosen value is left out (a person with no
   matching address) and only the matching related rows are kept. Previews, the list XML and data versions all use them.
3. **Preview and XML** (`GroupExportService`, `GroupRecordRepository`): a group's records are read root table first,
   in key order, 500 at a time; each related table is read once per batch with `WHERE foreign_key IN (...)` and
   attached to its parent rows. The XML (`GroupXml`, described in `docs/xml-format.md`) has one section per group, one element per
   record with its key as an attribute, and the related rows repeated inside it.
4. **Data versions** (`DataVersionService`): a list's data at a moment. Each record is stored once as canonical JSON
   with a SHA-256 hash; a new version is stored only when the data changed.
5. **Synthesis** (`SynthesisService`): two versions compared — records added, removed or changed counted in SQL by
   hash, and what changed inside a record found by comparing its two documents.
6. **Sends** (`SendService`, `ExportRunService`): a data version sent to chosen subscribers. The user reviews the send
   first; each subscriber's file is the version's XML, delivered (two attempts), archived and hashed as proof. Sends
   run in the background and are listed in History (`JobService`).

## Rules

- Controllers call services only, and services call repositories; no SQL outside `repository`.
- Entities never leave the service layer: the API returns DTOs.
- Errors are exceptions (`BadRequestException`, `ConflictException`…), turned into responses by
  `GlobalExceptionHandler`; services never build HTTP responses.
- Names read from the database are always quoted (`SqlUtils.quote`); values are always bound parameters. A name Oracle
  stores in upper case (created without quotes, e.g. `GS_PERSON`) is shown, stored and written to XML in lower case
  (`gs_person`), as before the move to Oracle; `SqlUtils.quote` turns it back into the catalog's spelling.
- Values are read the same whatever the Oracle type (`SourceValues`): a whole NUMBER is `1`, not `1.0`; a decimal has
  no trailing zeros; a DATE without a time is a date; a CLOB is text. CHAR padding is ignored when related rows are
  matched to their parent.
- Every list endpoint is paged (`offset`, `limit` ≤ 100, with a `total`); the screens use a "Find" box beside any menu of lists.
- Large data is streamed or paged, never loaded whole: records 500 at a time, files written as they are read.

## Configuration

The only database is Oracle. Every per-machine setting is in `config/application.yml` or in environment variables (see
`config/README.md`); the defaults are in `src/main/resources/application.yml`. The module's tables are created by hand
with `db/oracle/ver-export-schema.sql`, and its users with `db/oracle/create-user.sql`: nothing creates tables or rows at
start-up (see `docs/oracle-setup.md`).

## Adding something

- **A new group:** create its tables with their primary and foreign keys in the source schema. No code change and no
  file to edit; the List page shows it within a minute (`export.source.cache-seconds`).
- **A new endpoint:** add a method to the service interface, implement it in the Impl class, add a DTO for its
  response, and a one-line controller method.
- **A new error case:** throw the matching exception from the service.

## Building and running as a jar

The backend serves only the REST API under `/api/**`. The screens are the separate **export-frontend** Angular
application: in production one web server serves the frontend and passes `/api` to this backend, so both share one
origin and the session cookie needs nothing more. When the frontend is served from another origin, list it in
`export.cors.allowed-origins`.

```powershell
mvn package -DskipTests
```

```powershell
java -jar target/export-module-1.0.0-SNAPSHOT.jar
```

Add `"-Djava.version=17"` to the `mvn` command to build for Java 17; run the jar with the same Java version or newer.
The jar starts from any folder. These are read or written **next to it** (the folder it is started from):

| Path | What |
|---|---|
| `config/` | optional `application.yml` (this machine's settings) |
| `data/` | Built and archived files (`data/exports`) |

Use `--server.port=9090` to change the port.
