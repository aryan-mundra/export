import { ChangeDetectionStrategy, Component, OnInit, TemplateRef, ViewChild, ViewEncapsulation, inject } from "@angular/core";
import { Screen } from "./screen";
import { familyVersions, tablesOf } from "./lists";
import { Badges } from "../core/badges";

interface Decision { action: string; template: any; title: string; label: string; confirm: string; tone: string; }

/** Approvals: lists waiting for a List Owner, and new delivery endpoints. Only a List Owner can open it. */
@Component({
    selector: "app-approvals",
    changeDetection: ChangeDetectionStrategy.Eager,
    templateUrl: "./approvals.html",
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class Approvals extends Screen implements OnInit {
    @ViewChild("decisionDialog") decisionDialog!: TemplateRef<unknown>;
    private readonly badges = inject(Badges);
    subscribers: any[] = [];
    pending: any[] = [];
    decision: Decision | null = null;
    commentOk = false;
    readonly tablesOf = tablesOf;

    ngOnInit(): void {
        this.open();
    }

    get approver(): boolean {
        return this.session.isApprover();
    }

    protected async refresh(): Promise<void> {
        if (this.approver) {
            [this.state.templates, this.subscribers] = await Promise.all([this.api.get("/api/format-templates/waiting"),
                this.api.get("/api/subscribers?endpointStatus=PENDING")]);
            this.sortPending();
        }
        this.badges.update();
    }

    private sortPending(): void {
        this.pending = this.state.templates.filter(item => item.status === "PENDING")
            .sort((a, b) => String(a.createdAt).localeCompare(String(b.createdAt)));
    }

    get waitingEndpoints(): any[] {
        return (this.subscribers || []).filter(subscriber => subscriber.endpointStatus === "PENDING");
    }

    own(template: any): boolean {
        const user = this.session.user();
        return !!(user && template.createdBy && user.username && template.createdBy.toLowerCase() === user.username.toLowerCase());
    }

    /** The version before (the server sends it with each waiting version), when it was sent back: the note "Resubmitted after you asked…". */
    returned(template: any): any {
        const previous = familyVersions(this.state.templates, template.familyId).filter(item => item.versionNumber < template.versionNumber).pop();
        return previous && previous.status === "CHANGES_REQUESTED" ? previous : null;
    }

    columnsText(fields: any[]): string {
        return fields.map(field => field.sourceColumn + ((field.filterValues || []).length ? " [only " + field.filterValues.join(", ") + "]" : "")).join(", ");
    }

    protected override pollDelay(): number {
        return 15000;
    }

    protected override async pollOnce(): Promise<void> {
        if (!this.approver) return;
        try {
            const templates = await this.api.get<any[]>("/api/format-templates/waiting");
            const before = this.state.templates.map(item => item.id + ":" + item.status + ":" + item.active).join();
            if (document.querySelector("#decision-form")) return;
            const after = templates.map(item => item.id + ":" + item.status + ":" + item.active).join();
            if (before !== after) {
                this.state.templates = templates;
                this.badges.update();
                this.sortPending();
            }
        } catch {
            /* keep the current screen if a refresh fails */
        }
    }

    async approveEndpoint(subscriber: any): Promise<void> {
        try {
            await this.api.post("/api/subscribers/" + subscriber.id + "/approve-endpoint");
            this.toast.show("Delivery endpoint approved", "success");
            await this.refresh();
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }

    /** Rejecting or sending back asks for a reason the maker will see. */
    openDecision(action: string, template: any): void {
        this.decision = action === "reject"
            ? { action, template, title: `Reject ${template.name} version ${template.versionNumber}?`, label: "Reason (required)", confirm: "Reject", tone: "btn-danger" }
            : { action, template, title: `Request changes to ${template.name}`, label: "What should change? (required)", confirm: "Send back", tone: "btn-primary" };
        this.commentOk = false;
        this.layers.openModal(this.decisionDialog);
        setTimeout(() => (document.querySelector("#decision-form textarea") as HTMLElement | null)?.focus());
    }

    closeDecision(event?: Event): void {
        if (event && event.target !== event.currentTarget) return;
        this.layers.closeModal();
        this.decision = null;
    }

    onComment(value: string): void {
        this.commentOk = value.trim().length >= 10;
    }

    async submitDecision(event: Event): Promise<void> {
        event.preventDefault();
        const form = event.target as HTMLFormElement;
        if (!this.decision) return;
        await this.decide(this.decision.action, this.decision.template.id, new FormData(form).get("comment") as string,
            form.querySelector('button[type="submit"]') as HTMLButtonElement);
    }

    async decide(action: string, id: any, comment: string | null, button: HTMLButtonElement | null): Promise<void> {
        if (button) button.disabled = true;
        try {
            const saved = await this.api.post<any>(`/api/format-templates/${id}/${action}`, { comment: comment });
            this.layers.closeModal();
            this.decision = null;
            const words = ({ approve: "approved", reject: "rejected", "request-changes": "sent back to the List Manager" } as Record<string, string>)[action];
            this.toast.show(`${saved.name} version ${saved.versionNumber} ${words}`, "success");
            this.state.templates = await this.api.get("/api/format-templates/waiting");
            this.sortPending();
            this.badges.update();
        } catch (error) {
            this.toast.show((error as Error).message, "error");
            if (button) button.disabled = false;
        }
    }
}
