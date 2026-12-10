// Puts the same demo-like data into the new backend through its API only (no seed data in the backend itself):
// lists in each review state, subscribers, data versions and a send. Usage: node seed-via-api.js http://localhost:8082 step
const base = process.argv[2] || "http://localhost:8082";
const step = process.argv[3] || "all";
async function session(username, password) {
    let cookie = "";
    const call = async (method, url, body) => {
        const response = await fetch(base + url, { method, headers: { "Content-Type": "application/json", Cookie: cookie }, body: body === undefined ? undefined : JSON.stringify(body) });
        const set = response.headers.get("set-cookie");
        if (set) cookie = set.split(";")[0];
        const text = await response.text();
        if (!response.ok) throw new Error(method + " " + url + " → " + response.status + " " + text);
        return text ? JSON.parse(text) : null;
    };
    await call("POST", "/api/auth/login", { username, password });
    return call;
}
const f = (sourceTable, sourceColumn, headerName = sourceColumn, filterValues = []) => ({ sourceTable, sourceColumn, headerName, filterValues });
(async () => {
    const maker = await session("maker", "Regliss-maker");
    const owner = await session("approver", "Regliss-approver");
    if (step === "all" || step === "lists") {
        const global = await maker("POST", "/api/format-templates", { name: "Global sanctions", fields: [
            f("gs_person", "person_id"), f("gs_person", "full_name", "name"), f("gs_person", "nationality"),
            f("gs_person_alias", "alias_name", "alias"), f("gs_person_address", "city"), f("gs_person_address", "country"),
            f("gs_entity", "entity_id"), f("gs_entity", "entity_name")] });
        await owner("POST", `/api/format-templates/${global.id}/approve`, { comment: null });
        const entities = await maker("POST", "/api/format-templates", { name: "Entities only", fields: [f("gs_entity", "entity_id"), f("gs_entity", "entity_name"), f("gs_entity_address", "city")] });
        await owner("POST", `/api/format-templates/${entities.id}/request-changes`, { comment: "Please add the registration country of each entity." });
        await maker("POST", "/api/format-templates", { name: "Entities only", fields: [f("gs_entity", "entity_id"), f("gs_entity", "entity_name"), f("gs_entity", "registration_country"), f("gs_entity_address", "city")] });
        await maker("POST", "/api/format-templates", { name: "PEP watch", fields: [f("gs_person", "person_id"), f("gs_person", "full_name"), f("gs_person", "birth_year"), f("gs_person_address", "country", "country", ["FR", "IN"])] });
        const groups = await maker("POST", "/api/format-templates", { name: "List group names", fields: [f("gs_listgroupname", "lgn_id"), f("gs_listgroupname", "group_name")] });
        await owner("POST", `/api/format-templates/${groups.id}/reject`, { comment: "This list duplicates the reference data feed." });
        const seeds = [["SUN", "ALL", "FULL", "CIB", "EMEA"], ["SHINE", "SANCTIONS", "DELTA", "Retail", "APAC"], ["Vigilance", "WORLDCHECK", "FULL", "Compliance", "Europe"],
            ["Actimize", "PFA", "FULL", "Financial Security", "Americas"], ["NetReveal", "SANCTIONS", "FULL", "Financial Security", "EMEA"], ["Compliance Team", "ALL", "FULL", "Compliance", "Global"]];
        for (const [name, scope, exportMode, businessLine, region] of seeds) {
            const saved = await maker("POST", "/api/subscribers", { name, formatType: "XML", scope, exportMode, businessLine, region,
                cftEndpoint: "http://cft.local/inbox/" + name.toLowerCase().replace(/ /g, "-"), templateId: global.familyId, active: true });
            if (name !== "Compliance Team") await owner("POST", `/api/subscribers/${saved.id}/approve-endpoint`);
        }
        console.log("lists and subscribers ready");
    }
    if (step === "all" || step === "version1") {
        const lists = await maker("GET", "/api/format-templates");
        const global = lists.find(item => item.name === "Global sanctions");
        console.log(JSON.stringify((await maker("POST", "/api/data-versions?familyId=" + global.familyId)).version));
    }
    if (step === "version2") {
        const lists = await maker("GET", "/api/format-templates");
        const global = lists.find(item => item.name === "Global sanctions");
        const taken = await maker("POST", "/api/data-versions?familyId=" + global.familyId);
        console.log(JSON.stringify(taken.version));
        const subscribers = (await maker("GET", "/api/subscribers")).filter(item => item.active).slice(0, 3).map(item => item.id);
        const review = await maker("POST", `/api/data-versions/${taken.version.id}/send/review`, { subscriberIds: subscribers });
        const job = await maker("POST", `/api/data-versions/${taken.version.id}/send`, { subscriberIds: subscribers, reviewToken: review.reviewToken });
        console.log("send " + job.id);
    }
})().catch(error => { console.error(error.message); process.exit(1); });
