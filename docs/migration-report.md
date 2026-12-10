# REGLISS Export: two repositories, Oracle only, no seed data — report

The single Spring Boot module (which served its own web page) is now:

* **backend**, staying in the `export` repository: Spring Boot 4.2 / Java 21 (upgraded from 3.2, see section 5), REST API under `/api/**` only, Oracle only, no data created at
  start-up;
* **frontend**, in a new `export-frontend` repository: Angular 22 (standalone components, hash routing), the same screens as the old page.

## 1. Backend

| What | Done |
|---|---|
| Web page removed | `static/` and the mock page are gone; Spring Security allows only `POST /api/auth/login` without a session. `GET /` and `/index.html` now answer 401/404. |
| Oracle only | `ojdbc11` replaces `h2` and `postgresql`. `application-postgres.yml`, `DatabaseSettings`, the restart logic, `SystemService.switchDatabase/info`, the dump import, the `ver_export_dump_import` table and `db/postgres` are removed. The connection comes from `REGLISS_DB_URL` / `REGLISS_DB_USERNAME` / `REGLISS_DB_PASSWORD`. |
| No seed data | `UserSeeder`, `MockSubscriberSeeder`, `export.demo-data`, the demo accounts, `AuthConfigResponse` and `GET /api/auth/config` are removed. `InterruptedExportRecovery` is kept. Users are added with `db/oracle/create-user.sql` and a BCrypt hash (`java -jar export.jar hash-password`, or htpasswd, or Python bcrypt: `docs/oracle-setup.md`). |
| Removed endpoints | `GET /api/auth/config`, `GET /api/system`, `POST /api/system/database`. Every other endpoint, request and response is unchanged. |
| Oracle schema | `db/oracle/ver-export-schema.sql`: 11 tables, NUMBER / VARCHAR2(n CHAR) / CLOB / TIMESTAMP(6) / SYSTIMESTAMP / identity columns. All names are 30 characters or fewer; 6 index names were shortened for that. There is no `IF NOT EXISTS` (that needs 23ai); `reset-export-tables.sql` drops the tables to start again. |
| Source tables | Table groups are read from `ALL_CONSTRAINTS` / `ALL_CONS_COLUMNS` (primary and foreign keys). Upper-case Oracle names are shown, stored and written to XML in lower case, as before (`GS_PERSON` → `gs_person`). |
| SQL | Text comparisons go through `CAST(... AS VARCHAR2(4000))`, CLOBs through `DBMS_LOB.SUBSTR`. `'' ` tests are replaced by `IS NOT NULL` (Oracle stores `''` as NULL). NULLs in `UNION ALL` are typed. CLOBs in `UNION ALL` use `TO_CLOB`. Paging uses `OFFSET … FETCH`. Texts are cut to 3,900 bytes in UTF-8, not 3,900 characters. |
| Values | NUMBER `1` and `1.0` give the same key and the same XML (`1`). CHAR keys lose their padding. An Oracle DATE at midnight is a date, otherwise a date-time. Session NLS is fixed (`BINARY` sort, `.` decimal separator) so results do not depend on the server's settings. |
| CORS | `export.cors.allowed-origins` (`REGLISS_CORS_ORIGINS`, default `http://localhost:4200`), with credentials. CSRF stays off. One origin is the recommended deployment. |

### Backend proof

* **Tests on Oracle**: `mvn test` starts Oracle 23ai Free (Testcontainers, `gvenzl/oracle-free:23-slim-faststart`), and
  each test class creates its own schema and its own data. Result: **23 tests, 0 failures, 0 errors** (36 s).
  `SchemaScriptTest` checks the script with Hibernate's Oracle dialect (version 19), the 30-character limit, and the
  absence of `IF NOT EXISTS`.
* **Fresh database stays empty**: `FreshDatabaseTest`, plus a live run of the jar on Oracle. After start-up, all 11
  `VER_EXPORT_*` tables have **0 rows**, sign-in is refused (no account exists), and the three removed endpoints and the
  page answer 404/401.
* **500,000 records on Oracle** (4 vCPU, `-Xmx512m`; 500,000 persons, 1,000,000 aliases, 500,000 addresses):
  * taking the data version: **26 s**;
  * the XML file: **12 s**, 237 MB, well-formed, 500,000 persons and 1,000,000 aliases;
  * taking it again with unchanged data: **12 s**, and no new version is stored (`created=false`);
  * peak memory of the process: **445 MB**.

## 2. Frontend

* The stylesheet is the old `css/app.css`, byte for byte. The markup, classes, ids, `data-*` attributes and texts are
  the old ones.
* Hash routes are the old addresses. Every visit to a screen reloads it ("Loading…", then the entrance animation). The
  refresh timers are the old ones: Dashboard and History refresh every 2 s while a send runs, otherwise every 15 s;
  List and Approvals refresh every 15 s.
* The other behaviours are kept:
  * the list builder: the group key is locked, a newly picked table's columns start at the top, the table filter works,
    and saving checks for a duplicate name;
  * the Excel-like column filters, which close with Escape or a click outside;
  * Approvals: a reason needs at least 10 characters;
  * Export: the send page shows subscribers 10 at a time, Synthesis shows records 50 at a time, and the tab and the
    Synthesis are kept between visits;
  * History: 25 sends per page;
  * the toasts and the number and date formats.
* The session is the backend's cookie, sent with `withCredentials`. In development, `/api` is passed to
  `http://localhost:8082`. Server text is shown only through Angular bindings, never `innerHTML`.

### Frontend proof

Both front ends were run against **the same backend and the same data**: the old page's files were served unchanged,
with `/api` sent to the new backend. Any difference therefore comes from the front end. The tools are in
`tools/compare-with-old-page/` of export-frontend.

**Pixels**: 28 screens, each at 1440×900 and at 390×844, captured as full pages with animations off and compared with
pixelmatch (threshold 0.1). The old sidebar's Database block was hidden for this check because its removal is planned.

| | 1440×900 | 390×844 |
|---|---|---|
| Screens with 0 differing pixels | 22 of 28 | 25 of 28 |
| Largest difference | 110 px (0.001%) | 79 px (0.024%) |
| Page sizes equal | 28 of 28 | 28 of 28 |
| Scroll position equal | 28 of 28 | 26 of 28 (difference 3 below: 54 px against 43 px; and 2 px against 0 px after a smooth scroll) |

Every non-zero difference was looked at: they are a few pixels on the edges of letters (anti-aliasing of the same text,
the BNP Paribas logo scaled on a phone), nothing that moved or changed.

The check found two real differences, both fixed before these results:

* Angular drops the whitespace right after a closing `}` of a control-flow block, so a space was missing in
  "person (own values) · gs_person" on the Synthesis page.
* Angular 22 makes OnPush change detection the default, so the List page stayed on "Loading…". It now uses `Eager`.

**DOM and text**: the same 28 screens at 1440×900, compared on:

* the rendered text, spaces included;
* every element's tag, attributes, classes and ids;
* the live state of every field (value, ticked, selected, disabled, hidden).

All **28 of 28 are identical**.

**End-to-end** (Playwright, `e2e/`, 8 tests):

* What they cover: sign-in and its error; the session surviving a reload, and sign-out; approvals and the 10-character
  reason; the list builder (columns, preview, filters, save, duplicate name); subscribers (add, search, edit, delete);
  export and send (paging by 10, banner, History, Dashboard, an unchanged re-export); Synthesis (two versions, change
  filters, paging by 50, record detail, kept between visits); History (paging by 25, search, opening a send).
* Each test creates its own data through the API.
* New app: **8 passed**, twice in a row.
* The same tests on the old page: 7 passed. The one failure is "no demo accounts, no database switch", which is the
  planned removal.

## 3. What is not identical

Planned:

1. The sidebar **Database** block (H2 / PostgreSQL) is gone.
2. The sign-in page's **Demo accounts** block is gone.

Front end, small behaviour differences (the old page redrew a whole screen on every change; Angular updates it in
place):

3. Typing in the send page's "Find a subscriber" box no longer re-draws and re-focuses the box. On a phone, the old
   page could shift by a few pixels (54 px against 43 px in the test).
4. List page: the "Filter tables" box starts empty on each visit. On the old page it also looked empty when coming
   back, but the previous filter text could come back at the next redraw.
5. List page: the "History of …" panel, once opened, stays open while columns are ticked. The old page closed it at
   every redraw. It still closes when another list is picked or the page is left.
6. The 15-second refresh of the List and Approvals pages updates the data in place. The old page redrew the whole
   screen, which closed an open History panel; it did not redraw while the cursor was in the form.

Backend data, because of Oracle:

7. The column types shown on the List page are Oracle's: NUMBER, VARCHAR2, DATE, CLOB.
8. Oracle stores an empty string as NULL. A blank value is therefore treated like a missing one: shown as "—", not
   offered as a filter choice, and left out of the XML, as empty values already were.
9. A number below 1 can appear as `.5` (no leading zero) in a column's filter choices. That text comes from Oracle's
   conversion. The XML is not affected: it writes `0.5`.
10. Table and column names created in Oracle with quotes and lower-case letters (`"gs_person"`) are not supported.
    Ordinary unquoted names are.
11. Six index names of the `VER_EXPORT` tables were shortened to fit 30 characters. The table and column names are
    unchanged.

## 4. Open questions (they do not block anything)

* **Oracle version in production.** The application needs 19c or later (Hibernate 7, see section 5). On 23ai,
  `IF NOT EXISTS` could be used instead of the reset script.
* **Schema owners.** Which user owns the `VER_EXPORT` tables, and which owns the `GS_` tables? Today the setting is
  `export.source.schema` / `REGLISS_SOURCE_SCHEMA`, and the application user needs SELECT on the `GS_` tables.
* **Foreign keys on the `GS_` tables.** Are they declared in Oracle? Table groups are found only from declared primary
  and foreign keys.

## 5. Upgrade to Spring Boot 4.2

The backend moved from Spring Boot 3.2.0 to **Spring Boot 4.2.0** (Java 21 unchanged). The API, the tables, the settings
and the stored data are unchanged.

| Library | Before | After |
|---|---|---|
| Spring Boot | 3.2.0 | 4.2.0 |
| Spring Framework | 6.1.1 | 7.1.0 |
| Spring Security | 6.2.0 | 7.2.0 |
| Hibernate ORM | 6.3.1.Final | 7.4.15.Final |
| Hibernate Validator | 8.0.1.Final | 9.1.6.Final |
| Jackson | 2.15.3 (`com.fasterxml.jackson`) | 3.1.8 (`tools.jackson`) |
| Tomcat | 10.1.16 | 11.0.27 |
| Oracle JDBC (ojdbc11) | 23.3.0.23.09 | 23.26.4.0.0 |
| JUnit Jupiter | 5.10.1 | 6.1.3 |
| Testcontainers | 1.21.4 | 2.0.5 |

What changed in the code:

* `pom.xml`: `spring-boot-starter-web` is now `spring-boot-starter-webmvc`; the test starters
  `spring-boot-starter-webmvc-test` and `spring-boot-starter-security-test` replace `spring-security-test`; the
  Testcontainers modules are `testcontainers-oracle-free` and `testcontainers-junit-jupiter`, with the version Spring
  Boot manages.
* Jackson 3: imports moved to `tools.jackson.*`, `JsonProcessingException` is `JacksonException`. Jackson 3 sorts
  properties alphabetically by default; this is turned off (`spring.jackson.mapper.sort-properties-alphabetically: false`
  and in the module's own mappers), so every JSON keeps its field order. Dates were already written as ISO text.
* Classes Spring Boot moved: `UserDetailsServiceAutoConfiguration`, `AutoConfigureMockMvc`,
  `SpringImplicitNamingStrategy` (imports only).
* `@Valid` on the list of columns of a list is now on the element type (`List<@Valid FormatFieldRequest>`), as
  Hibernate Validator 9 asks. Same checks.
* Tests: the Oracle container gets 5 minutes to start (Testcontainers 2 waits 1 minute by default).

**Oracle 19c or later is now needed.** Hibernate 7 supports no version older than 19c (the scripts and the SQL are
unchanged).

### Proof

* `mvn test`: **23 tests, 0 failures, 0 errors**, on Oracle 23ai Free (Testcontainers).
* The Spring Boot 3.2 jar and the Spring Boot 4.2 jar were run side by side on the same Oracle schema (the one the
  frontend comparison filled) and sent the same **188 requests**: sign-in (right, wrong and blank), every GET of every
  screen, data-version XML files, comparisons with their record pages and records, send history with its 24 file
  downloads, and error answers (401, 404, 400). **188 of 188 answers are identical** (status, content type, body byte
  for byte).
* Taking "Global sanctions" again with the 4.2 jar gave `created: false` on the version the 3.2 jar stored: the data
  fingerprint is computed the same way, so no new version appears after the upgrade.
* Already so on 3.2: when one request has several invalid fields, which of them the `400` message names is not fixed
  (it changes from request to request). The comparison therefore sends requests with one invalid field.

## 6. Angular 22, latest patch

The frontend was already on Angular 22 (22.3.0). It is now on the latest Angular 22 release, with the backend on
Spring Boot 4.2:

| Package | Before | After |
|---|---|---|
| `@angular/core`, `common`, `compiler`, `compiler-cli`, `platform-browser`, `router` | 22.3.0 | 22.3.3 |
| `@angular/cli`, `@angular/build` | 22.3.0 | 22.3.1 (latest) |
| zone.js | 0.16.3 | 0.16.4 |
| TypeScript | 6.0.3 | 6.0.3 (Angular 22.3 accepts 6.0 only) |

No code change was needed.

### Proof (Angular 22.3.3 with the Spring Boot 4.2 backend)

* `npm run build`: no error, no warning.
* `npm run e2e`: **8 of 8** tests pass.
* Comparison with the old page (same steps as in section 2): **49 of 56** screenshot pairs identical, the largest
  difference 0.005% of the pixels (font anti-aliasing); the same two phone scroll positions as before differ;
  **28 of 28** screens identical in text, elements, attributes and form state.

## 7. Scale fixes: thousands of lists

A database review for "1,000s of lists and more" found five problems. All five are fixed; each fix is its own commit.

| # | Problem | Fix | Measured |
|---|---|---|---|
| 1 | `GET /api/format-templates` read with a quadratic filter loop; every send built the XML once per subscriber; the JDBC fetch size was 10 | Filters grouped once; one XML per send, copied for each subscriber; fetch size 500 | 500,000 records: re-take 12.5–15 s → 11–14 s; 2 subscribers get byte-identical files |
| 2 | No list table: a list was "the first version's id"; no unique name; foreign keys missing; two simultaneous takes could store the same version twice | New `ver_export_list` table (unique name in any case), foreign keys and indexes on every table, one version in use per list, take locks the list row | 4 database-level tests (names, one in use, two takes at once, dangling rows) |
| 3 | A data version stored a full copy of every record (500,000 records = 432 MB per version) | `ver_export_data_record` stores a record once with the range of versions that hold it; a new version adds only new or changed records | 500k records: 432 MB + 26 MB index → 248 MB + 29 MB for v1; a 1% change adds 5,000 rows, not 500,000; a take takes 18.6 s |
| 4 | The List, Approvals, Subscribers and Export pages and the sidebar badges read every version, every subscriber and every data version, and the List and Approvals pages repeated it every 15 seconds | Paged, searched and per-list endpoints (below); the screens read only what they show | 5,000 lists (15,000 versions) and 20,000 subscribers: full list 0.85 s and 15.8 MB → a page 0.04 s and 27 kB |

### New endpoints (fix 4)

| Endpoint | Gives | Used by |
|---|---|---|
| `GET /api/lists?q=` | One row per list: name, version in use, newest version, number of data versions, newest data version (no columns) | list menus, Export page |
| `GET /api/format-templates?familyId=` | Every version of one list, with columns | List page: the list being edited and its history |
| `GET /api/format-templates/page?q=&offset=&limit=` | A page of versions by name, newest first | List page table |
| `GET /api/format-templates/waiting` | Versions waiting for a List Owner, with the version before each | Approvals |
| `GET /api/format-templates/counts` | `{waiting, returned}` for the sidebar | badges |
| `GET /api/subscribers/page?q=&offset=&limit=` | A page of subscribers; `q` also matches the list's name | Subscribers page |
| `GET /api/subscribers?active=&endpointStatus=` | The existing endpoint, now with two optional filters | send page, Approvals |

`GET /api/format-templates` and `GET /api/subscribers` still work as before, with the same JSON. `limit` is at most 100.
Searches run in SQL; `%` and `_` in the text are matched literally.

### What changed on screen

Two additions, both approved: the List page table (every version) and the Subscribers table now show **25 a page** with
a pager like History's ("1–25 of 26 versions", "‹ Previous" / "Next ›"), and the List page table has a search box
("Search lists...") above it. The Subscribers search still finds a subscriber by its list's name.
New text: "No list matches." (when a search finds nothing on the List page) and, in the API, the conflict message
"A list named X was created at the same time. Save again to add this version to it." (fix 2).
Nothing else changed: the comparison with the old page (same steps as in section 2) shows **every screen identical
except the List page, which is 73 px taller because of the search box**.

### Proof

* Backend: `mvn test` **28 of 28** (new: `ListIntegrityTest`, `ListPagesTest`, record ranges in `GroupExportFlowTest`).
* Frontend: `npm run build` clean; `npm run e2e` **9 of 9** (new: "list and subscribers tables: 25 a page, searched in the
  database").
* Upgrade scripts `db/oracle/upgrade/1-list-table.sql` and `2-record-ranges.sql` run on a copy of a database made with
  the old schema: the result has the same columns, constraints and indexes as a new database; the API answers were
  identical before and after (196 of 198 compared answers the same; the 2 differences are lists added by the test).
* Scale test on an upgraded 500,000-record database and on 5,000 lists / 20,000 subscribers (timings above).

### Before you deploy

1. **Oracle 19c or later.**
2. **Stop the application, then run `1-list-table.sql`, `2-record-ranges.sql` and `3-job-file-format.sql` in order** (see `docs/oracle-setup.md`).
   `ver_export_data_record_v1` is kept as a backup; drop it when you are satisfied.
3. Lists created from now on take their `familyId` from `ver_export_list` (the number may differ from the old
   "first version's id" for new lists; existing lists keep theirs).

### Still open

* **Retention.** Versions are now cheap (only changes are stored) but never deleted. How long should they be kept?
  This needs a decision before a delete job is written.
* **The send page** still loads every active subscriber (0.3 s and 8 MB for 20,000) so that "Select all" works. It
  could page the choice on the server if subscribers grow into the tens of thousands.
* **Menus.** The list menu holds one option per list (1.1 MB and 0.07 s for 5,000 lists). Beyond a few thousand
  lists a search-as-you-type box would serve better than a menu; that would change the screens.
* **Comparing two versions of 500,000 records** takes 2.5 s for the summary and 4–6 s for a page of records.
* **Approvals** lists every waiting version; with thousands waiting at once it should be paged.
