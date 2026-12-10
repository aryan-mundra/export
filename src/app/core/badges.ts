import { Injectable, inject, signal } from "@angular/core";
import { Api } from "./api";

/** The counts on the sidebar: lists waiting for a List Owner, lists sent back to their List Manager. */
@Injectable({ providedIn: "root" })
export class Badges {
    private readonly api = inject(Api);
    readonly approvals = signal(0);
    readonly templates = signal(0);
    /** Set by Session: who is signed in. */
    user: () => { username: string; role: string } | null = () => null;

    async update(templates?: any[]): Promise<void> {
        const user = this.user();
        if (!user) return;
        try {
            const list = templates || await this.api.get<any[]>("/api/format-templates");
            const latest = new Map<any, any>();
            list.forEach(item => {
                const current = latest.get(item.familyId);
                if (!current || item.versionNumber > current.versionNumber) latest.set(item.familyId, item);
            });
            const waiting = list.filter(item => item.status === "PENDING").length;
            const returned = [...latest.values()].filter(item => item.status === "CHANGES_REQUESTED"
                && (!user.username || String(item.createdBy).toLowerCase() === user.username.toLowerCase())).length;
            this.approvals.set(user.role === "APPROVER" ? waiting : 0);
            this.templates.set(user.role !== "APPROVER" ? returned : 0);
        } catch {
            /* badges are a convenience */
        }
    }
}
