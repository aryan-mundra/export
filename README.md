# REGLISS Export — frontend

The web screens of the REGLISS Export module, as an Angular app. It talks to the backend
(the `export` repository) through its REST API under `/api` only.

The screens look and behave as the page the backend used to serve: same markup, classes, ids, texts and stylesheet
(`src/app.css` is the old `css/app.css`, unchanged). Two things are gone on purpose:

* the sidebar's **Database** block (H2 / PostgreSQL): the backend runs on Oracle only;
* the sign-in page's **Demo accounts** block: the backend creates no accounts and no data at start-up.

## Run it

Needs Node.js 22.22.3 or later in 22.x, 24.15.0 or later in 24.x, or 26+ (what Angular 22 accepts; also in
`package.json` `engines` and `.nvmrc`), and the backend running on `http://localhost:8082`.

```bash
npm ci
npm start            # http://localhost:4200, /api is passed to http://localhost:8082 (proxy.conf.json)
```

Sign in with an account created in the backend's database (backend: `docs/oracle-setup.md`,
`db/oracle/create-user.sql`).

## Build and deploy

```bash
npm ci               # exactly the versions of package-lock.json
npm run build        # dist/export-frontend/browser
```

The build needs no internet access beyond the npm registry (an internal mirror works: `npm config set registry …`).
The fonts (Outfit, Source Sans 3) are loaded by the browser from Google Fonts at run time, as the old page did; if
users cannot reach Google, the page falls back to the system font and still works.

The output is static files. Hash routing (`#/export`) means the web server needs no rewrite rule. To serve the app
under a sub-path, build with `npx ng build --base-href /export/`.

Serve `dist/export-frontend/browser` and the backend **on one origin**, for example behind a reverse proxy that sends
`/api/` to the backend and everything else to these files. The session is the backend's `JSESSIONID` cookie
(`SameSite=Lax`), sent with every call (`withCredentials`), so nothing else is needed for sign-in.

If the app and the API must be on different origins, set `apiBase` in `src/environments/environment.ts` to the
backend's address and list this app's origin in the backend's `REGLISS_CORS_ORIGINS`. Different *sites* would also need
the cookie to be `SameSite=None; Secure` on HTTPS, which the backend does not do today: one origin is the supported
set-up.

## How it is built

* Angular 22 (22.3.3), standalone components, hash routing: `#/dashboard`, `#/templates`, `#/approvals`, `#/export`,
  `#/history`, `#/subscribers`, `#/subscribers/new`, the same addresses as before (an unknown address shows the
  dashboard).
* Every visit to a screen loads it again (`core/reuse.ts`): "Loading…", then the screen with its entrance animation,
  as before.
* Components use `ViewEncapsulation.None` (one global stylesheet, as before), keep the whitespace of their templates
  (`preserveWhitespaces`), and `ChangeDetectionStrategy.Eager` with zone.js: Angular 22 defaults to OnPush, and these
  screens keep plain state, as the page did.
* Dialogs are drawn into `#modal-root`, and the column filter list at the end of the page (`core/layers.ts`), where the
  page drew them.
* Text from the server is only ever shown through Angular bindings: no `innerHTML`.
* `core/` holds the API client (session cookie; a 401 shows the sign-in screen), the toast, the session, the sidebar
  counts and the refresh timer (Dashboard and History: every 2 s while a send runs, else 15 s; List and Approvals:
  15 s).

## Tests

End-to-end tests (Playwright, `e2e/`) run against the running backend and this app:

```bash
npm start &
E2E_MAKER=maker E2E_MAKER_PASSWORD=... E2E_APPROVER=approver E2E_APPROVER_PASSWORD=... npm run e2e
```

They need one MAKER and one APPROVER account and a source schema with at least one table group. They create every
other piece of data they use (lists, subscribers, versions, sends) with unique names, through the API.
`E2E_BASE_URL` and `E2E_API_URL` change the addresses (defaults `http://localhost:4200` and `http://localhost:8082`).
