import { expect, test } from "@playwright/test";
import { APPROVER, MAKER, RUN, apiAs, approvedList, field, firstGroup, json, signIn } from "./support";

/** The checks of the migration: the screens behave as the page did, against the real backend. */

test("sign-in: a wrong password shows the error; no demo accounts, no database switch", async ({ page }) => {
    await page.goto("/");
    await expect(page.locator("#login-screen")).toBeVisible();
    await expect(page.locator(".demo-accounts")).toHaveCount(0);
    await page.fill('#login-form [name="username"]', MAKER.username);
    await page.fill('#login-form [name="password"]', "not-the-password");
    await page.click('#login-form button[type="submit"]');
    await expect(page.locator("#login-error")).toBeVisible();
    await expect(page.locator("#login-error")).not.toBeEmpty();
    await page.fill('#login-form [name="password"]', MAKER.password);
    await page.click('#login-form button[type="submit"]');
    await expect(page).toHaveURL(/#\/dashboard$/);
    await expect(page.locator("h1")).toHaveText("Dashboard");
    await expect(page.locator(".sidebar .database")).toHaveCount(0);
    await expect(page.locator('.nav [data-page="approvals"]')).toBeHidden();
    await expect(page.locator("#signed-role")).toHaveText("List Manager");
});

test("session: the page reloads signed in, and signing out shows the sign-in screen", async ({ page }) => {
    await signIn(page, MAKER);
    await page.goto("/#/subscribers");
    await expect(page.locator("h1")).toHaveText("Subscribers");
    await page.reload();
    await expect(page.locator("h1")).toHaveText("Subscribers");
    await page.click("#logout");
    await expect(page.locator("#login-screen")).toBeVisible();
    await expect(page.locator("body")).toHaveClass(/signed-out/);
});

test("approvals: the approver lands on Approvals; a reason needs at least 10 characters", async ({ page }) => {
    const maker = await apiAs(MAKER);
    const { root } = await firstGroup(maker);
    const name = "E2E review " + RUN;
    await json(maker.post("/api/format-templates", { data: { name, fields: [field(root.table, root.groupKey)] } }));
    await signIn(page, APPROVER);
    await expect(page).toHaveURL(/#\/approvals$/);
    const card = page.locator(".approval-card", { hasText: name });
    // Waiting versions come 25 a page, oldest first: the new one may be on a later page.
    await expect(page.locator(".approval-card").first()).toBeVisible();
    while (!(await card.isVisible()) && await page.locator('[data-approvals-page="1"]').isEnabled()) {
        await page.click('[data-approvals-page="1"]');
        await page.waitForTimeout(300);
    }
    await expect(card).toBeVisible();
    await expect(page.locator('.nav [data-page="approvals"] .nav-badge')).toBeVisible();
    await card.locator('[data-decide="request-changes"]').click();
    const submit = page.locator('#decision-form button[type="submit"]');
    await expect(submit).toBeDisabled();
    await page.fill("#decision-form textarea", "too short");
    await expect(submit).toBeDisabled();
    await page.fill("#decision-form textarea", "Please add the name column.");
    await expect(submit).toBeEnabled();
    await submit.click();
    await expect(page.locator("#toast")).toContainText(name + " version 1 sent back to the List Manager");
    await expect(card).toHaveCount(0);
    // The maker sees the request on the List page.
    const other = await page.context().browser()!.newContext({ baseURL: test.info().project.use.baseURL });
    const makerPage = await other.newPage();
    await signIn(makerPage, MAKER);
    await makerPage.goto("/#/templates");
    await makerPage.fill("[data-find-list]", name); // menus show the first 50 lists: find this one
    await expect(makerPage.locator("#template-pick option", { hasText: name })).toHaveCount(1);
    await makerPage.selectOption("#template-pick", { label: name });
    await expect(makerPage.locator(".review-callout.warn")).toContainText("Please add the name column.");
    await other.close();
});

test("list builder: pick columns, preview each group, filter a column, save for approval", async ({ page }) => {
    const maker = await apiAs(MAKER);
    const { root, related } = await firstGroup(maker);
    await signIn(page, MAKER);
    await page.goto("/#/templates");
    await expect(page.locator(".template-card h2")).toHaveText("New list");
    await page.click(`[data-pick-table="${root.table.toLowerCase()}"]`);
    const other = root.columns.find((column: any) => column.name.toLowerCase() !== String(root.groupKey).toLowerCase());
    await page.check(`input[data-pick-column="${other.name}"]`);
    // The group's key comes with the first column and cannot be removed while the group is used.
    await expect(page.locator(".export-col")).toHaveCount(2);
    await expect(page.locator(`input[data-pick-column="${root.groupKey}"]`)).toBeDisabled();
    if (related) {
        await page.click(`[data-pick-table="${related.table.toLowerCase()}"]`);
        await expect(page.locator(".column-list")).toHaveJSProperty("scrollTop", 0);
        await page.locator("input[data-pick-column]").first().check();
        await expect(page.locator(".export-col")).toHaveCount(3);
    }
    await page.fill("[data-table-filter]", "zz-no-such-table");
    await expect(page.locator("[data-pick-table]:visible")).toHaveCount(0);
    await page.fill("[data-table-filter]", "");
    await page.fill('[data-draft-header="1"]', "renamed");
    await expect(page.locator('[data-reset-header="1"]')).toBeEnabled();
    await page.click('[data-reset-header="1"]');
    await expect(page.locator('[data-draft-header="1"]')).toHaveValue(other.name);
    await page.click('.stepper [data-step="data"]');
    await expect(page.locator(".group-preview").first()).toBeVisible();
    await page.locator("[data-th-filter]").nth(1).click();
    await expect(page.locator("#filter-menu")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.locator("#filter-menu")).toHaveCount(0);
    await page.locator("[data-th-filter]").nth(1).click();
    const firstValue = page.locator("#filter-menu input[data-filter-value]").first();
    await expect(firstValue).toBeVisible();
    await firstValue.check();
    await page.click("[data-filter-apply]");
    await expect(page.locator(".filter-chip")).toHaveCount(1);
    await page.click('[data-filter-remove="all"]');
    await expect(page.locator(".filter-chip")).toHaveCount(0);
    const name = "E2E list " + RUN;
    await page.fill('#template-form [name="name"]', name);
    await page.click('#template-form button[type="submit"]');
    await expect(page.locator("#toast")).toContainText(name + " version 1 is pending for approval");
    await expect(page.locator(".template-card h2")).toHaveText("Edit " + name);
    // A second list with the same name is refused before it reaches the server.
    await page.selectOption("#template-pick", { value: "" });
    await page.click('.stepper [data-step="columns"]');
    await page.click(`[data-pick-table="${root.table.toLowerCase()}"]`);
    await page.check(`input[data-pick-column="${other.name}"]`);
    await page.fill('#template-form [name="name"]', name.toUpperCase());
    await page.click('#template-form button[type="submit"]');
    await expect(page.locator("#toast")).toContainText("already exists");
});

test("subscribers: add, search, edit and delete", async ({ page }) => {
    const maker = await apiAs(MAKER);
    const owner = await apiAs(APPROVER);
    const list = await approvedList(maker, owner, "E2E subscribers list " + RUN);
    const name = "E2E subscriber " + RUN;
    await signIn(page, MAKER);
    await page.goto("/#/subscribers/new");
    await page.fill('#add-form [name="name"]', name);
    await page.fill("#add-form [data-find-list]", list.name); // menus show the first 50 lists: find this one
    await expect(page.locator(`#add-form [name="templateId"] option[value="${list.familyId}"]`)).toHaveCount(1);
    await page.selectOption('#add-form [name="templateId"]', String(list.familyId));
    await page.selectOption('#add-form [name="scope"]', "PFA");
    await page.fill('#add-form [name="cftEndpoint"]', "http://cft.local/inbox/new-" + RUN);
    await page.click('#add-form button[type="submit"]');
    await expect(page.locator("#toast")).toContainText("Subscriber added");
    await expect(page).toHaveURL(/#\/subscribers$/);
    await page.fill('[data-search="subscribers"]', name);
    const row = page.locator("tbody tr", { hasText: name });
    await expect(row).toHaveCount(1);
    await expect(row).toContainText("Endpoint pending");
    await row.locator("[data-edit]").click();
    await page.fill('#edit-form [name="region"]', "Nordics");
    await page.click('#edit-form button[type="submit"]');
    await expect(page.locator("#toast")).toContainText("Subscriber updated");
    await expect(row).toContainText("Nordics");
    page.once("dialog", dialog => dialog.accept());
    await row.locator("[data-delete]").click();
    await expect(page.locator("#toast")).toContainText(name + " deleted");
    await expect(page.locator(".empty")).toHaveText("No subscribers found.");
});

test("export: take a version, send it from a page of 10 subscribers, see it on History and the dashboard", async ({ page }) => {
    const maker = await apiAs(MAKER);
    const owner = await apiAs(APPROVER);
    const listName = "E2E export list " + RUN;
    const list = await approvedList(maker, owner, listName);
    for (let i = 1; i <= 12; i++) {
        const saved = await json(maker.post("/api/subscribers", { data: { name: `E2E ${RUN} receiver ${String(i).padStart(2, "0")}`, formatType: "XML", scope: "ALL", exportMode: "FULL", templateId: list.familyId, active: true, cftEndpoint: `http://cft.local/inbox/e2e-${RUN}-${i}` } }));
        if (saved.endpointStatus === "PENDING") await json(owner.post(`/api/subscribers/${saved.id}/approve-endpoint`));
    }
    await signIn(page, MAKER);
    await page.goto("/#/export");
    const row = page.locator("tr", { hasText: listName });
    await row.locator("[data-xp-export]").click();
    await expect(page.locator(".review-callout.good")).toContainText("First export of this list.");
    await expect(page.locator(".xp-sub")).toHaveCount(10);
    await expect(page.locator(".pager")).toContainText("Page 1 of");
    await page.fill("#xp-sub-search", `E2E ${RUN} receiver`);
    await expect(page.locator(".pager")).toContainText("Page 1 of 2 · 12 subscribers");
    await page.click('[data-xp-sub-page="1"]');
    await expect(page.locator(".xp-sub")).toHaveCount(2);
    await expect(page.locator(".xp-send-head .muted")).toContainText("12 of");
    await page.click('[data-xp-sub-all="none"]');
    await expect(page.locator("[data-xp-confirm]")).toBeDisabled();
    await page.click('[data-xp-sub-all="list"]');
    await page.click("[data-xp-confirm]");
    await expect(page.locator("#toast")).toContainText("started");
    await expect(page.locator(".banner")).toContainText(listName + " data version 1 to 12 subscribers");
    await page.click(".banner a");
    await expect(page).toHaveURL(/#\/history$/);
    await page.fill('[data-search="history"]', listName);
    const job = page.locator("[data-job]").first();
    await expect(job).toContainText(listName);
    await job.click();
    await expect(page.locator(".detail-table tbody tr")).toHaveCount(12);
    await page.goto("/#/dashboard");
    await expect(page.locator("[data-history]").first()).toBeVisible();
    // Unchanged data: the next export reuses the version.
    await page.goto("/#/export");
    await page.locator("tr", { hasText: listName }).locator("[data-xp-export]").click();
    await expect(page.locator(".review-callout")).toContainText("No change in the data.");
});

test("synthesis: compare two versions, filter the changes, page by 50", async ({ page }) => {
    const maker = await apiAs(MAKER);
    const owner = await apiAs(APPROVER);
    const listName = "E2E synthesis list " + RUN;
    const { root } = await firstGroup(maker);
    const columns = root.columns.filter((column: any) => column.name.toLowerCase() !== String(root.groupKey).toLowerCase());
    test.skip(columns.length < 2, "needs a root table with two columns besides its key");
    const first = await json(maker.post("/api/format-templates", { data: { name: listName, fields: [field(root.table, root.groupKey), field(root.table, columns[0].name)] } }));
    await json(owner.post(`/api/format-templates/${first.id}/approve`, { data: { comment: null } }));
    await json(maker.post("/api/data-versions?familyId=" + first.familyId));
    // A second version of the list with one more column: every record changes.
    const second = await json(maker.post("/api/format-templates", { data: { name: listName, fields: [field(root.table, root.groupKey), field(root.table, columns[0].name), field(root.table, columns[1].name)] } }));
    await json(owner.post(`/api/format-templates/${second.id}/approve`, { data: { comment: null } }));
    await signIn(page, MAKER);
    await page.goto("/#/export");
    await page.click('[data-xp-tab="synthesis"]');
    await page.fill("[data-xp-find-lists]", listName); // lists come 25 a page: find this one
    await page.locator("[data-syn-list]", { hasText: listName }).click();
    await expect(page.locator(".syn-head p.muted")).toContainText("One data version so far.");
    await page.click("[data-syn-take]");
    await expect(page.locator("#toast")).toContainText("Data version 2 stored");
    await expect(page.locator(".syn-pick")).toBeVisible();
    await expect(page.locator(".syn-card").first()).toContainText("changed");
    const pager = page.locator(".xp-pager .muted");
    await expect(pager).toContainText("records");
    const total = Number((await pager.innerText()).replace(/[^0-9–]/g, " ").trim().split(/\s+/).pop());
    if (total > 50) {
        await expect(page.locator("[data-syn-record]")).toHaveCount(50);
        await page.click('[data-syn-page="1"]');
        await expect(pager).toContainText("51–");
        await page.click('[data-syn-page="-1"]');
    }
    await page.click('[data-syn-change="ADDED"]');
    await expect(page.locator('[data-syn-change="ADDED"]')).toHaveClass(/active/);
    await page.click('[data-syn-change="CHANGES"]');
    await page.locator("[data-syn-record]").first().click();
    await expect(page.locator("#syn-detail")).toBeVisible();
    await page.click("[data-syn-close]");
    await expect(page.locator("#syn-detail")).toHaveCount(0);
    // The Synthesis is kept while moving between screens.
    await page.goto("/#/dashboard");
    await page.goto("/#/export");
    await expect(page.locator(".syn-head h2")).toHaveText(listName);
    await page.click("[data-syn-back]");
    await expect(page.locator("[data-syn-list]").first()).toBeVisible();
});

test("history: 25 sends per page, search, open a send", async ({ page }) => {
    test.setTimeout(180_000);
    const maker = await apiAs(MAKER);
    const owner = await apiAs(APPROVER);
    const listName = "E2E history list " + RUN;
    const list = await approvedList(maker, owner, listName);
    const subscriber = await json(maker.post("/api/subscribers", { data: { name: "E2E history receiver " + RUN, formatType: "XML", scope: "ALL", exportMode: "FULL", templateId: list.familyId, active: true, cftEndpoint: "http://cft.local/inbox/history-" + RUN } }));
    if (subscriber.endpointStatus === "PENDING") await json(owner.post(`/api/subscribers/${subscriber.id}/approve-endpoint`));
    const version = (await json(maker.post("/api/data-versions?familyId=" + list.familyId))).version;
    for (let i = 0; i < 26; i++) {
        const review = await json(maker.post(`/api/data-versions/${version.id}/send/review`, { data: { subscriberIds: [subscriber.id] } }));
        await json(maker.post(`/api/data-versions/${version.id}/send`, { data: { subscriberIds: [subscriber.id], reviewToken: review.reviewToken } }));
    }
    await signIn(page, MAKER);
    await page.goto("/#/history");
    await page.fill('[data-search="history"]', listName);
    await expect(page.locator("[data-job]")).toHaveCount(25);
    await page.click('[data-list-page="history:1"]');
    await expect(page.locator("[data-job]")).toHaveCount(1);
    await page.click('[data-list-page="history:-1"]');
    await expect(page.locator("[data-job]")).toHaveCount(25);
    await page.locator("[data-job]").first().click();
    await expect(page.locator(".detail-table tbody tr")).toHaveCount(1);
    await expect(page.locator(".detail-table")).toContainText("E2E history receiver " + RUN);
});

test("list and subscribers tables: 25 a page, searched in the database", async ({ page }) => {
    const maker = await apiAs(MAKER);
    const owner = await apiAs(APPROVER);
    const { root } = await firstGroup(maker);
    const prefix = "E2E pages " + RUN;
    const first = await approvedList(maker, owner, prefix + " 00");
    for (let i = 1; i < 26; i++) {
        await json(maker.post("/api/format-templates", { data: { name: `${prefix} ${String(i).padStart(2, "0")}`, fields: [field(root.table, root.groupKey)] } }));
        await json(maker.post("/api/subscribers", { data: { name: `${prefix} receiver ${String(i).padStart(2, "0")}`, templateId: first.familyId } }));
    }
    await json(maker.post("/api/subscribers", { data: { name: `${prefix} receiver 26`, templateId: first.familyId } }));
    await signIn(page, MAKER);

    // The List page: every version, 25 a page.
    await page.goto("/#/templates");
    await page.fill('[data-search="templates"]', prefix);
    await expect(page.locator(".pager")).toContainText("1–25 of 26 versions");
    await expect(page.locator("tbody tr").first()).toContainText(prefix + " 00");
    await page.click('[data-list-page="templates:1"]');
    await expect(page.locator(".pager")).toContainText("26–26 of 26 versions");
    await expect(page.locator("tbody tr")).toHaveCount(1);
    await expect(page.locator("tbody tr")).toContainText(prefix + " 25");
    await page.fill('[data-search="templates"]', prefix + " 07");
    await expect(page.locator("tbody tr")).toHaveCount(1);
    await expect(page.locator(".pager")).toHaveCount(0);
    await page.fill('[data-search="templates"]', "no such list " + RUN);
    await expect(page.locator(".table-card .empty")).toHaveText("No list matches.");
    // The menu still holds every list, and picking one loads its newest version into the editor.
    await page.fill("[data-find-list]", prefix + " 07"); // menus show the first 50 lists: find this one
    await expect(page.locator("#template-pick option", { hasText: prefix + " 07" })).toHaveCount(1);
    await page.selectOption("#template-pick", { label: prefix + " 07" });
    await expect(page.locator(".template-card h2")).toHaveText("Edit " + prefix + " 07");

    // The Subscribers page: 25 a page; the list name finds its subscribers.
    await page.goto("/#/subscribers");
    await page.fill('[data-search="subscribers"]', prefix);
    await expect(page.locator(".pager")).toContainText("1–25 of 26 subscribers");
    await page.click('[data-list-page="subscribers:1"]');
    await expect(page.locator(".pager")).toContainText("26–26 of 26 subscribers");
    await expect(page.locator("tbody tr")).toContainText(prefix + " receiver 26");
    await page.click('[data-list-page="subscribers:-1"]');
    await expect(page.locator(".pager")).toContainText("1–25 of 26 subscribers");
    await page.fill('[data-search="subscribers"]', prefix + " receiver 13");
    await expect(page.locator("tbody tr")).toHaveCount(1);
    await expect(page.locator(".pager")).toHaveCount(0);
});
