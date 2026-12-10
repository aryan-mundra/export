# config/

Every setting you change per machine lives here or in environment variables. The module reads `config/application.yml`
from the folder it is started in (the project folder with `mvn spring-boot:run`, or the folder next to the jar); any
setting of `src/main/resources/application.yml` can be overridden in it.

| Setting | Environment variable | What |
|---|---|---|
| `spring.datasource.url` | `REGLISS_DB_URL` | The Oracle database, e.g. `jdbc:oracle:thin:@//dbhost:1521/SERVICE` |
| `spring.datasource.username` | `REGLISS_DB_USERNAME` | The user the module connects as (owner of the `ver_export_` tables) |
| `spring.datasource.password` | `REGLISS_DB_PASSWORD` | Its password: give it in the environment, never in a committed file |
| `export.source.schema` | `REGLISS_SOURCE_SCHEMA` | The schema that owns the `GS_` source tables; empty = the connected user's |
| `export.source.table-prefix` | `REGLISS_SOURCE_TABLE_PREFIX` | Only tables starting with this (any case) are offered; default `gs_` |
| `export.cors.allowed-origins` | `REGLISS_CORS_ORIGINS` | Frontend origins allowed to call the API from another origin (comma separated) |
| `server.servlet.session.cookie.secure` | `REGLISS_COOKIE_SECURE` | `true` when the site is served over HTTPS |

There is no file for the table groups: they are discovered from the primary and foreign keys declared in the source
schema. See `docs/architecture.md`. The database scripts are in `db/oracle/`; setting up a database is described in
`docs/oracle-setup.md`.
