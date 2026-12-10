import { defineConfig } from "@playwright/test";

/**
 * End-to-end tests of the screens, against a running backend (Oracle) and this app (npm start).
 * E2E_BASE_URL: the app (default http://localhost:4200). E2E_API_URL: the backend (default http://localhost:8082).
 * The backend needs a MAKER and an APPROVER account (db/oracle/create-user.sql): E2E_MAKER / E2E_MAKER_PASSWORD and
 * E2E_APPROVER / E2E_APPROVER_PASSWORD. The tests create the rest of their data themselves, with unique names.
 */
export default defineConfig({
    testDir: "e2e",
    timeout: 60_000,
    fullyParallel: false,
    workers: 1,
    reporter: [["list"]],
    use: {
        baseURL: process.env["E2E_BASE_URL"] || "http://localhost:4200",
        viewport: { width: 1440, height: 900 },
        trace: "off"
    }
});
