import { ChangeDetectionStrategy, Component, OnInit, TemplateRef, ViewChild, ViewEncapsulation } from "@angular/core";
import { Screen } from "./screen";
import { ListChoices } from "../core/list-choices";
import { Family, notApprovedText } from "./lists";
import { SUBSCRIBER_MODES, SUBSCRIBER_NOTE, SUBSCRIBER_SCOPES, ownFormats } from "../core/format";

const LIST_PAGE = 25;

/** Subscribers: who receives a file, in which formats and where, 25 a page, searchable; edited in a dialog. */
@Component({
    selector: "app-subscribers",
    changeDetection: ChangeDetectionStrategy.Eager,
    templateUrl: "./subscribers.html",
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class Subscribers extends Screen implements OnInit {
    @ViewChild("editDialog") editDialog!: TemplateRef<unknown>;
    page: any = { total: 0, offset: 0, subscribers: [] };
    editing: any = null;
    readonly scopes = SUBSCRIBER_SCOPES;
    readonly modes = SUBSCRIBER_MODES;
    readonly note = SUBSCRIBER_NOTE;
    readonly ownFormats = ownFormats;
    readonly notApprovedText = notApprovedText;
    private searchTimer: ReturnType<typeof setTimeout> | undefined;

    ngOnInit(): void {
        this.open();
    }

    protected async refresh(): Promise<void> {
        [this.page, this.state.formats] = await Promise.all([this.loadPage(), this.api.get("/api/subscribers/formats")]);
    }

    private loadPage(): Promise<any> {
        return this.api.get(`/api/subscribers/page?q=${encodeURIComponent(this.state.search["subscribers"])}&offset=${this.state.listOffset["subscribers"]}&limit=${LIST_PAGE}`);
    }

    get subscribers(): any[] {
        return this.page.subscribers;
    }

    async turnPage(step: number): Promise<void> {
        this.state.listOffset["subscribers"] = Math.max(0, this.state.listOffset["subscribers"] + step * LIST_PAGE);
        try {
            this.page = await this.loadPage();
            (document.getElementById("main") as HTMLElement).scrollIntoView({ block: "start" });
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }

    get search(): string {
        return this.state.search["subscribers"];
    }

    /** The list menu of the edit dialog: the first matches of its "Find a list" box, and the subscriber's list. */
    private picked: { id: any; name: string } | null = null;
    readonly choices = new ListChoices(this.api, () => this.picked);

    get families(): Family[] {
        return this.choices.lists;
    }

    /** A list picked in the dialog's menu: kept in the menu while the search changes. */
    pickList(select: HTMLSelectElement): void {
        this.picked = select.value ? { id: select.value, name: select.selectedOptions[0].text } : null;
    }

    formatChoices(): string[] {
        return this.state.formats && this.state.formats.length ? this.state.formats : ["XML"];
    }

    ticked(selected: string, format: string): boolean {
        const on = new Set(ownFormats(selected));
        return on.has(format) || (!on.size && format === this.formatChoices()[0]);
    }

    onSearch(value: string): void {
        this.state.search["subscribers"] = value;
        this.state.listOffset["subscribers"] = 0;
        clearTimeout(this.searchTimer);
        this.searchTimer = setTimeout(async () => {
            try {
                await this.refresh();
            } catch (error) {
                this.toast.show((error as Error).message, "error");
            }
        }, 200);
    }

    async edit(subscriber: any): Promise<void> {
        if (!subscriber) return;
        this.editing = subscriber;
        this.picked = subscriber.templateFamilyId ? { id: subscriber.templateFamilyId, name: subscriber.templateName || "" } : null;
        this.choices.q = "";
        try {
            await this.choices.load();
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
        this.layers.openModal(this.editDialog);
    }

    closeEdit(event?: Event): void {
        if (event && event.target !== event.currentTarget) return;
        this.layers.closeModal();
        this.editing = null;
    }

    toggleFormat(event: Event): void {
        const box = event.target as HTMLInputElement;
        box.closest("label")?.classList.toggle("on", box.checked);
    }

    async save(event: Event): Promise<void> {
        event.preventDefault();
        const form = new FormData(event.target as HTMLFormElement);
        try {
            await this.api.put("/api/subscribers/" + form.get("id"), {
                name: form.get("name"),
                formatType: form.getAll("formatType").join(","),
                scope: form.get("scope"),
                exportMode: form.get("exportMode"),
                businessLine: form.get("businessLine"),
                region: form.get("region"),
                cftEndpoint: form.get("cftEndpoint"),
                templateId: Number(form.get("templateId")) || null,
                active: form.get("active") === "on"
            });
            this.layers.closeModal();
            this.editing = null;
            this.toast.show("Subscriber updated", "success");
            await this.refresh();
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }

    async remove(subscriber: any): Promise<void> {
        if (subscriber && confirm("Delete subscriber " + subscriber.name + "?")) {
            try {
                await this.api.delete("/api/subscribers/" + subscriber.id);
                this.toast.show(subscriber.name + " deleted", "success");
                await this.refresh();
                if (!this.page.subscribers.length && this.state.listOffset["subscribers"] > 0) await this.turnPage(-1);
            } catch (error) {
                this.toast.show((error as Error).message, "error");
            }
        }
    }

    lastFileHref(subscriber: any): string {
        return this.api.href(`/api/subscribers/${subscriber.id}/last-file`);
    }
}
