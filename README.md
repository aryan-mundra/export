# REGLISS Export — backend

The Spring Boot backend of the REGLISS Export module: the REST API under `/api/**` that builds lists from the REGLISS
source tables (table groups discovered from their keys), stores data versions, compares them, and sends XML or CSV files to
subscribers. It serves no web page: the screens are the **export-frontend** Angular application.

- Java 21, Spring Boot 4.2 (Spring Framework 7, Spring Security 7, Hibernate 7, Jackson 3), session cookie, JPA and JDBC.
- **Oracle 19c or later** (Hibernate 7 supports no older version).
- **Oracle only.** The module's tables are created by hand with `db/oracle/ver-export-schema.sql`; nothing creates
  tables or rows at start-up (no demo data, no default users).

## Run it

1. Set up the database once: [docs/oracle-setup.md](docs/oracle-setup.md) (tables, users and their password hashes,
   grants on the `GS_` tables).
2. Build and start:

```bash
mvn package -DskipTests
export REGLISS_DB_URL='jdbc:oracle:thin:@//dbhost:1521/SERVICE' REGLISS_DB_USERNAME=export_app REGLISS_DB_PASSWORD='<password>'
export REGLISS_SOURCE_SCHEMA=TEST_DJ
java -jar target/export-module-1.0.0-SNAPSHOT.jar
```

The API listens on port 8082. Start the frontend (`npm start` in export-frontend): its development server passes
`/api` to `http://localhost:8082`. Settings: [config/README.md](config/README.md).

## Test it

```bash
mvn test
```

Every test runs on Oracle Database Free in a container (Docker needed), each test class in a new schema of its own; see
[docs/oracle-setup.md](docs/oracle-setup.md#5-tests) to use an existing Oracle database instead.

## API

Signed in with `POST /api/auth/login` (the only call open without a session), which sets the `JSESSIONID` cookie; every
other call needs it. CSRF protection is off (the cookie is `SameSite=Lax` and `HttpOnly`). In production the frontend and
`/api` are served from one origin; a frontend on another origin must be listed in `export.cors.allowed-origins`.

| Area | Endpoints |
|---|---|
| Sign-in | `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me` |
| Dashboard | `GET /api/dashboard` |
| Lists | `/api/lists` (paged, one row per list), `/api/format-templates/**` (versions of one list, page, waiting, counts, tables, column values, preview, save, approve, reject, request changes, XML, CSV) |
| Data versions | `/api/data-versions/**` (take, list, XML, CSV, compare, send review, send) |
| Sends | `/api/jobs/**` (history, detail with paged files and audit lines, files, proof, retry) |
| Subscribers | `/api/subscribers/**` (page, ids, formats, add, change, approve endpoint, delete, last file) |

Every endpoint that can return many rows is paged (`offset`, `limit`; default 25, at most 100) and answers a `total`: lists, list versions, waiting versions, data versions, subscribers, sends, and the files and audit lines of one send. There is no call that returns every row.

## Guides

* `src/main/resources/static/backend-guide.html`: the backend guide (API flows and edge case points), served at `/` when the backend runs.
* `docs/angular-guide.html`: the frontend (`frontend` branch) explained for a Java developer; open the file in a browser.
* `docs/kt-demo.html`: the backend guide with the app and sample data packed in, for KT sessions. Double-click it: it needs no server,
  no database and no internet, and nothing is saved (sign in as `maker` or `approver`, any password).

## API explorer

Open `http://localhost:8082/` (no sign-in needed to see the page; the application inside it asks for one). It shows the
real frontend, and after every click, choice or typed search a popup says which API was called, its logical flow in
words, which database tables it reads or writes, and, behind **What's next**, what happens after it. **Activity** lists
what you did. It is the real application: what you do there really happens.

* `src/main/resources/static/backend-guide.html`: the explorer (frame, popup, activity).
* `src/main/resources/static/app/`: a build of the frontend (`export-frontend` branch `frontend`, `npm run build`),
  with `<base href="/app/">` and `tracker.js` added to its `index.html`. `tracker.js` only reports clicks and API calls to
  the explorer; the page behaves the same without it.
* The text of each API's flow is the `FLOWS` script inside `backend-guide.html` (no separate file). When an endpoint is added or changed, update it here.

More: [docs/architecture.md](docs/architecture.md), [docs/ver-export-tables.md](docs/ver-export-tables.md),
[docs/xml-format.md](docs/xml-format.md), [docs/csv-format.md](docs/csv-format.md).
