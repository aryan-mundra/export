/** Lists (format templates) as the screens group them: one entry per list with the version in use and the newest. */
import { STATUS_INFO } from "../core/format";

export interface Family { id: any; name: string; inUse: any; latest: any; }

export function templateFamilies(templates: any[]): Family[] {
    const families = new Map<any, Family>();
    templates.forEach(template => {
        const family = families.get(template.familyId) || { id: template.familyId, name: template.name, inUse: null, latest: template };
        if (template.active) family.inUse = template;
        if (template.versionNumber > family.latest.versionNumber) family.latest = template;
        families.set(template.familyId, family);
    });
    return [...families.values()].sort((a, b) => a.name.localeCompare(b.name));
}

/** The lists of GET /api/lists (already one row each, with the version in use and the newest) in menu order. */
export function listFamilies(lists: any[]): Family[] {
    return [...lists].sort((a, b) => a.name.localeCompare(b.name));
}

/** Why a list cannot be picked yet: "(waiting for approval)"... */
export function notApprovedText(family: Family): string {
    return family.inUse ? "" : " (" + (({ PENDING: "waiting for approval", CHANGES_REQUESTED: "changes requested", REJECTED: "rejected" } as Record<string, string>)[family.latest.status] || "not approved") + ")";
}

/** Every version of a list, oldest first. */
export function familyVersions(templates: any[], familyId: any): any[] {
    return templates.filter(item => String(item.familyId) === String(familyId))
        .sort((a, b) => a.versionNumber - b.versionNumber);
}

/** The pill of a version: its text and class. */
export function statusPill(template: any): { text: string; className: string } {
    if (template.status === "APPROVED") {
        return template.active ? { text: "Approved · in use", className: "pill pill-on" } : { text: "Approved · no longer in use", className: "pill pill-off" };
    }
    const info = STATUS_INFO[template.status] || [template.status, "off"];
    return { text: info[0], className: "pill pill-" + info[1] };
}

/** The columns of a version, by table. */
export function tablesOf(template: any): { table: string; fields: any[] }[] {
    const tables = new Map<string, any[]>();
    template.fields.forEach((field: any) => {
        if (!tables.has(field.sourceTable)) tables.set(field.sourceTable, []);
        tables.get(field.sourceTable)!.push(field);
    });
    return [...tables.entries()].map(([table, fields]) => ({ table, fields }));
}

export interface HistoryEvent { at: any; tone: string; version: any; title: string; who: string; comment?: string; }

/** Every step of a list's life, oldest first, from its versions. */
export function historyEvents(templates: any[], familyId: any): HistoryEvent[] {
    const events: HistoryEvent[] = [];
    const versions = familyVersions(templates, familyId);
    versions.forEach((version, index) => {
        const previous = versions[index - 1];
        const resubmitted = previous && previous.status === "CHANGES_REQUESTED";
        events.push({
            at: version.createdAt, tone: "submit", version: version,
            title: version.createdBy === "system" ? `Version ${version.versionNumber} set up with the demo data`
                : `${resubmitted ? "Resubmitted" : "Submitted"} version ${version.versionNumber}`,
            who: version.createdByName || version.createdBy
        });
        if (version.status === "APPROVED" && (version.reviewedAt || version.approvedAt)) {
            events.push({ at: version.reviewedAt || version.approvedAt, tone: "good", version: version, title: `Approved version ${version.versionNumber}`, who: version.reviewedByName || version.approvedByName, comment: version.reviewComment });
        } else if (version.status === "REJECTED") {
            events.push({ at: version.reviewedAt, tone: "bad", version: version, title: `Rejected version ${version.versionNumber}`, who: version.reviewedByName, comment: version.reviewComment });
        } else if (version.status === "CHANGES_REQUESTED") {
            events.push({ at: version.reviewedAt, tone: "warn", version: version, title: `Changes requested on version ${version.versionNumber}`, who: version.reviewedByName, comment: version.reviewComment });
        } else if (version.status === "SUPERSEDED") {
            events.push({ at: version.reviewedAt, tone: "off", version: version, title: `Version ${version.versionNumber} replaced before review`, who: version.reviewedByName });
        }
    });
    return events.sort((a, b) => String(a.at).localeCompare(String(b.at)));
}
