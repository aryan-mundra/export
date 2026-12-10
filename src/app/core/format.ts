/** The text helpers of the page, as before: numbers and dates in the browser's language, status labels. */

export function num(value: unknown): string {
    return Number(value || 0).toLocaleString();
}

export function when(value: unknown): string {
    if (!value) return "—";
    const date = new Date(value as string);
    if (Number.isNaN(date.getTime())) return String(value);
    return date.toLocaleString(undefined, {
        day: "2-digit", month: "short", year: "numeric", hour: "numeric", minute: "2-digit"
    });
}

export function label(status: string): string {
    return ({ PENDING: "Pending", IN_PROGRESS: "In progress", COMPLETED: "Completed", FAILED: "Failed", SUCCESS: "Success" } as Record<string, string>)[status] || status || "";
}

export function plural(count: number, one = "", many = "s"): string {
    return count === 1 ? one : many;
}

export const STATUS_INFO: Record<string, [string, string]> = {
    PENDING: ["Waiting for review", "wait"],
    APPROVED: ["Approved", "on"],
    CHANGES_REQUESTED: ["Changes requested", "warn"],
    REJECTED: ["Rejected", "bad"],
    SUPERSEDED: ["Replaced before review", "off"]
};

export const SUBSCRIBER_SCOPES = ["ALL", "SANCTIONS", "WORLDCHECK", "PFA"];
export const SUBSCRIBER_MODES = ["FULL", "DELTA"];
export const SUBSCRIBER_NOTE = "Format, mode, scope, business line and region are recorded for each subscriber. Today every subscriber receives the whole list, every record of every group, as XML, CSV, or both.";

/** A subscriber's formats, one or more, such as XML or CSV,XML. */
export function ownFormats(value: unknown): string[] {
    return String(value || "").split(",").map(part => part.trim()).filter(Boolean);
}
