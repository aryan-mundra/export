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

    /** Asks the server for the two counts (GET /api/format-templates/counts), whatever the number of lists. */
    async update(): Promise<void> {
        const user = this.user();
        if (!user) return;
        try {
            const counts = await this.api.get<{ waiting: number; returned: number }>("/api/format-templates/counts");
            this.approvals.set(user.role === "APPROVER" ? counts.waiting : 0);
            this.templates.set(user.role !== "APPROVER" ? counts.returned : 0);
        } catch {
            /* badges are a convenience */
        }
    }
}
