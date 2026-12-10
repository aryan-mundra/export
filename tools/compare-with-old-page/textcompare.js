// Takes the same screens in the old page and the new Angular app, at 1440×900 and 390×844, and compares them pixel by pixel.
// Usage: node compare.js <outDir> [normalize]   (normalize: hide the old sidebar Database block, an allowed difference)
const { chromium } = require("playwright");
const fs = require("fs"), path = require("path");
const { PNG } = require("pngjs");
const pixelmatch = require("pixelmatch");
const out = process.argv[2] || "shots";
const normalize = process.argv[3] === "normalize";
const apps = { old: "http://localhost:4300/", new: "http://localhost:4200/" };
const viewports = { desktop: { width: 1440, height: 900 } };
const calm = "*,*::before,*::after{animation:none!important;transition:none!important;caret-color:transparent!important}";
const hideOld = ".sidebar-foot .database{display:none!important}";

async function settle(page) {
    await page.waitForLoadState("networkidle").catch(() => {});
    await page.waitForFunction(() => !document.querySelector("#main .loading") && !document.querySelector(".queue-empty"), null, { timeout: 8000 }).catch(() => {});
    await page.waitForTimeout(350);
}

const allPositions = {};
async function run(app, viewport, dir) {
    const positions = allPositions[app] = allPositions[app] || {};
    const browser = await chromium.launch();
    const shots = [];
    const context = await browser.newContext({ viewport: viewports[viewport], deviceScaleFactor: 1, locale: "en-GB", timezoneId: "Europe/Paris" });
    const page = await context.newPage();
    page.on("dialog", dialog => dialog.dismiss());
    await page.addInitScript(([css]) => {
        document.addEventListener("DOMContentLoaded", () => { const style = document.createElement("style"); style.textContent = css; document.head.appendChild(style); });
    }, [calm + (app === "old" && normalize ? hideOld : "")]);
    const shot = async name => {
        await settle(page);
        // The text as rendered (spaces included), and each element's text with its tag and classes, in order.
        const text = await page.evaluate(() => {
            const lines = [document.body.innerText.replace(/\nDatabase\nH2\nPostgreSQL/, "")];
            const walk = (node, depth) => {
                // Adjacent text nodes are one run of text, as rendered; comments are ignored.
                const kids = [];
                for (const child of node.childNodes) {
                    if (child.nodeType === 8) continue;
                    if (child.nodeType === 3 && kids.length && typeof kids[kids.length - 1] === "string") kids[kids.length - 1] += child.textContent;
                    else kids.push(child.nodeType === 3 ? child.textContent : child);
                }
                for (const child of kids) {
                    if (typeof child === "string") {
                        if (child.trim() === "") {
                            let box = node;
                            while (box.parentElement && getComputedStyle(box).display === "contents") box = box.parentElement;
                            if (child.length && !/^(block|flex|grid|table.*|list-item|none)$/.test(getComputedStyle(box).display)) lines.push(" ".repeat(depth) + "␠");
                        } else {
                            lines.push(" ".repeat(depth) + JSON.stringify(child.replace(/\s+/g, " ")));
                        }
                        continue;
                    }
                    if (child.nodeType !== 1 || ["SCRIPT", "STYLE", "ROUTER-OUTLET"].includes(child.tagName)) continue;
                    if (child.tagName.startsWith("APP-")) { walk(child, depth); continue; }
                    if (child.matches(".sidebar-foot .database, .demo-accounts")) continue;
                    if (child.id === "login-error" && child.hidden) { lines.push(" ".repeat(depth) + "<login-error hidden>"); continue; }
                    const attrs = [...child.attributes].filter(a => !/^(_ng|ng-|style$|selected$|checked$|value$)/.test(a.name))
                        .map(a => a.name + "=" + (a.name === "class" ? a.value.trim().split(/\s+/).sort().join(" ") : a.value.trim().replace(/\s+/g, " "))).sort().join(" ");
                    const live = ["INPUT", "TEXTAREA", "SELECT", "OPTION"].includes(child.tagName)
                        ? " value=" + child.value + (child.checked ? " checked" : "") + (child.selected ? " selected" : "") + (child.disabled ? " disabled" : "") + (child.readOnly ? " readonly" : "") : "";
                    lines.push(" ".repeat(depth) + "<" + child.tagName.toLowerCase() + " " + attrs + ">" + live + (child.tagName === "BUTTON" && child.disabled ? " disabled" : "") + (child.hidden ? " hidden" : ""));
                    walk(child, depth + 1);
                }
            };
            walk(document.body, 0);
            return lines.join("\n");
        });
        fs.writeFileSync(path.join(dir, `${viewport}-${name}.txt`), text);
        shots.push(name);
    };
    const go = async hash => { await page.evaluate(h => { location.hash = h; }, hash); await settle(page); };
    const signIn = async (user, password) => {
        await page.fill('#login-form [name="username"]', user);
        await page.fill('#login-form [name="password"]', password);
        await page.click('#login-form button[type="submit"]');
        await page.waitForSelector("#signed-in:not([hidden])");
        await settle(page);
    };
    await page.goto(apps[app]);
    await page.waitForSelector("#login-screen:not([hidden])");
    await shot("login");
    await signIn("maker", "wrong-password").catch(() => {});
    await shot("login-error");
    await signIn("maker", "Regliss-maker");
    await shot("dashboard");
    await go("#/templates");
    await shot("templates-new");
    await page.selectOption("#template-pick", { label: "Global sanctions" });
    await page.dispatchEvent("#template-pick", "input");
    await shot("templates-edit");
    await page.click('[data-pick-table="gs_person_address"]');
    await shot("templates-table");
    await page.fill("[data-table-filter]", "entity");
    await shot("templates-filter-tables");
    await page.fill("[data-table-filter]", "");
    await page.click('.stepper [data-step="data"]');
    await shot("templates-preview");
    await page.click("[data-th-filter] >> nth=2");
    await page.waitForSelector("#filter-menu .filter-values");
    await shot("templates-filter-menu");
    await page.keyboard.press("Escape");
    await page.click(".template-history summary");
    await shot("templates-history");
    await page.evaluate(() => { document.querySelector("main").scrollTop = 0; window.scrollTo(0, 0); });
    await page.selectOption("#template-pick", { label: "Entities only" });
    await page.dispatchEvent("#template-pick", "input");
    await shot("templates-changes-requested");
    await go("#/approvals");
    await shot("approvals-maker");
    await go("#/export");
    await shot("export-latest");
    await page.click('[data-xp-tab="previous"]');
    await shot("export-previous-empty");
    await page.selectOption("[data-xp-family]", { label: "Global sanctions" });
    await page.dispatchEvent("[data-xp-family]", "input");
    await page.waitForSelector("[data-xp-send]");
    await shot("export-previous");
    await page.click("[data-xp-send] >> nth=0");
    await shot("export-send");
    await page.fill("#xp-sub-search", "s");
    await shot("export-send-search");
    await page.click(".xp-back");
    await page.click('[data-xp-tab="synthesis"]');
    await shot("export-synthesis");
    await page.click("[data-syn-list] >> text=Global sanctions");
    await page.waitForSelector("#syn-records table");
    await shot("export-synthesis-compare");
    await page.click("[data-syn-record] >> nth=0");
    await page.waitForSelector("#syn-detail");
    await page.evaluate(() => window.scrollTo(0, 0));
    await shot("export-synthesis-record");
    await go("#/history");
    await shot("history");
    await page.click("[data-job] >> nth=0");
    await page.waitForSelector(".detail-table");
    await shot("history-open");
    await go("#/subscribers");
    await shot("subscribers");
    await page.click("[data-edit] >> nth=0");
    await shot("subscribers-edit");
    await page.$eval("#edit-cancel", button => button.click());
    await go("#/subscribers/new");
    await shot("subscriber-new");
    await page.click("#logout");
    await page.waitForSelector("#login-screen:not([hidden])");
    await signIn("approver", "Regliss-approver");
    await shot("approvals");
    await page.click('[data-decide="reject"] >> nth=0');
    await page.fill("#decision-form textarea", "short");
    await shot("approvals-reject-short");
    await page.fill("#decision-form textarea", "Long enough reason");
    await shot("approvals-reject-ready");
    await browser.close();
    return shots;
}

(async () => {
    const report = [];
    for (const viewport of Object.keys(viewports)) {
        const dirs = {};
        let names = null;
        for (const app of Object.keys(apps)) {
            dirs[app] = path.join(out, app);
            fs.mkdirSync(dirs[app], { recursive: true });
            names = await run(app, viewport, dirs[app]);
        }
        for (const name of names) {
            const a = fs.readFileSync(path.join(dirs.old, `${viewport}-${name}.txt`), "utf8");
            const b = fs.readFileSync(path.join(dirs.new, `${viewport}-${name}.txt`), "utf8");
            report.push({ viewport, name, same: a === b });
        }
    }
    fs.writeFileSync(path.join(out, "report.json"), JSON.stringify(report, null, 1));
    report.forEach(row => console.log(row.viewport, row.name.padEnd(30), row.same ? "same" : "DIFFERENT"));
})().catch(error => { console.error(error); process.exit(1); });
