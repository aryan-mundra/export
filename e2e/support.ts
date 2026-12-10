import { APIRequestContext, Page, expect, request } from "@playwright/test";

export const API = process.env["E2E_API_URL"] || "http://localhost:8082";
export const MAKER = { username: process.env["E2E_MAKER"] || "maker", password: process.env["E2E_MAKER_PASSWORD"] || "Regliss-maker" };
export const APPROVER = { username: process.env["E2E_APPROVER"] || "approver", password: process.env["E2E_APPROVER_PASSWORD"] || "Regliss-approver" };
/** A suffix that keeps the names of this run apart from earlier runs. */
export const RUN = Date.now().toString(36);

/** A signed-in API session, to prepare data. */
export async function apiAs(user: { username: string; password: string }): Promise<APIRequestContext> {
    const context = await request.newContext({ baseURL: API });
    const response = await context.post("/api/auth/login", { data: user });
    expect(response.status(), "sign-in of " + user.username).toBe(200);
    return context;
}

export async function json(response: Promise<any>): Promise<any> {
    const answer = await response;
    expect(answer.ok(), await answer.text()).toBeTruthy();
    const text = await answer.text();
    return text ? JSON.parse(text) : null;
}

export async function signIn(page: Page, user: { username: string; password: string }): Promise<void> {
    await page.goto("/");
    await page.fill('#login-form [name="username"]', user.username);
    await page.fill('#login-form [name="password"]', user.password);
    await page.click('#login-form button[type="submit"]');
    await expect(page.locator("#signed-in")).toBeVisible();
}

export const field = (sourceTable: string, sourceColumn: string, headerName = sourceColumn, filterValues: string[] = []) =>
    ({ sourceTable, sourceColumn, headerName, filterValues });

/** The first table group the backend offers, with its root table and one related table when there is one. */
export async function firstGroup(api: APIRequestContext): Promise<{ root: any; related: any | null }> {
    const sources = await json(api.get("/api/format-templates/tables"));
    expect(sources.length, "the source schema has at least one table group").toBeGreaterThan(0);
    const root = sources.find((source: any) => source.root);
    const related = sources.find((source: any) => !source.root && source.group === root.group) || null;
    return { root, related };
}

/** An approved list of the first group (key + one column), created by the maker and approved by the approver. */
export async function approvedList(maker: APIRequestContext, owner: APIRequestContext, name: string): Promise<any> {
    const { root } = await firstGroup(maker);
    const other = root.columns.find((column: any) => column.name.toLowerCase() !== String(root.groupKey).toLowerCase()) || root.columns[0];
    const saved = await json(maker.post("/api/format-templates", { data: { name, fields: [field(root.table, root.groupKey), field(root.table, other.name)] } }));
    await json(owner.post(`/api/format-templates/${saved.id}/approve`, { data: { comment: null } }));
    return saved;
}
