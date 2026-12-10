// Takes the same screens in the old page and the new Angular app, at 1440×900 and 390×844, and compares them pixel by pixel.
// Usage: node compare.js <outDir> [normalize]   (normalize: hide the old sidebar Database block, an allowed difference)
const { chromium } = require("playwright");
const fs = require("fs"), path = require("path");
const { PNG } = require("pngjs");
const pixelmatch = require("pixelmatch");
const out = process.argv[2] || "shots";
const normalize = process.argv[3] === "normalize";
const apps = { old: "http://localhost:4300/", new: "http://localhost:4200/" };
const viewports = { desktop: { width: 1440, height: 900 }, phone: { width: 390, height: 844 } };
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
        const file = path.join(dir, `${viewport}-${name}.png`);
        // Where the user's view was, then the whole content from the top (main is the scroller on a desktop).
        const scroll = await page.evaluate(() => ({ main: document.querySelector("main").scrollTop, window: window.scrollY }));
        await page.evaluate(() => {
            const style = document.createElement("style");
            style.id = "shot-full";
            style.textContent = "main{height:auto!important;overflow:visible!important}.sidebar{height:100vh!important}";
            document.head.appendChild(style);
            document.querySelector("main").scrollTop = 0;
            window.scrollTo(0, 0);
        });
        await page.waitForTimeout(100);
        await page.screenshot({ path: file, fullPage: true });
        await page.evaluate(() => document.getElementById("shot-full").remove());
        positions[`${viewport}-${name}`] = scroll;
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
        fs.mkdirSync(path.join(out, "diff"), { recursive: true });
        for (const name of names) {
            const a = PNG.sync.read(fs.readFileSync(path.join(dirs.old, `${viewport}-${name}.png`)));
            const b = PNG.sync.read(fs.readFileSync(path.join(dirs.new, `${viewport}-${name}.png`)));
            const width = Math.max(a.width, b.width), height = Math.max(a.height, b.height);
            const pad = img => { const p = new PNG({ width, height }); p.data.fill(255); PNG.bitblt(img, p, 0, 0, img.width, img.height, 0, 0); return p; };
            const pa = pad(a), pb = pad(b), diff = new PNG({ width, height });
            const changed = pixelmatch(pa.data, pb.data, diff.data, width, height, { threshold: 0.1 });
            fs.writeFileSync(path.join(out, "diff", `${viewport}-${name}.png`), PNG.sync.write(diff));
            report.push({ viewport, name, size: `${a.width}×${a.height} / ${b.width}×${b.height}`, changed, percent: (100 * changed / (width * height)).toFixed(3) });
        }
    }
    report.forEach(row => { const key = row.viewport + "-" + row.name; row.scrollOld = allPositions.old[key]; row.scrollNew = allPositions.new[key]; });
    fs.writeFileSync(path.join(out, "report.json"), JSON.stringify(report, null, 1));
    report.forEach(row => console.log(row.viewport.padEnd(8), row.name.padEnd(30), row.size.padEnd(24), String(row.changed).padStart(8), row.percent + "%", JSON.stringify(row.scrollOld) === JSON.stringify(row.scrollNew) ? "" : "scroll " + JSON.stringify(row.scrollOld) + " vs " + JSON.stringify(row.scrollNew)));
})().catch(error => { console.error(error); process.exit(1); });
