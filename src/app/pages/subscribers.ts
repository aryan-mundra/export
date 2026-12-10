import { ChangeDetectionStrategy, Component, OnInit, TemplateRef, ViewChild, ViewEncapsulation } from "@angular/core";
import { Screen } from "./screen";
import { Family, notApprovedText, templateFamilies } from "./lists";
import { SUBSCRIBER_MODES, SUBSCRIBER_NOTE, SUBSCRIBER_SCOPES, ownFormats } from "../core/format";

/** Subscribers: who receives a file, in which formats and where; edited in a dialog. */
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
    subscribers: any[] = [];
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
        [this.subscribers, this.state.templates, this.state.formats] = await Promise.all([
            this.api.get("/api/subscribers?q=" + encodeURIComponent(this.state.search["subscribers"])),
            this.api.get("/api/format-templates"), this.api.get("/api/subscribers/formats")]);
    }

    get search(): string {
        return this.state.search["subscribers"];
    }

    get families(): Family[] {
        return templateFamilies(this.state.templates);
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
        clearTimeout(this.searchTimer);
        this.searchTimer = setTimeout(async () => {
            try {
                await this.refresh();
            } catch (error) {
                this.toast.show((error as Error).message, "error");
            }
        }, 200);
    }

    edit(subscriber: any): void {
        if (!subscriber) return;
        this.editing = subscriber;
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
            } catch (error) {
                this.toast.show((error as Error).message, "error");
            }
        }
    }

    lastFileHref(subscriber: any): string {
        return this.api.href(`/api/subscribers/${subscriber.id}/last-file`);
    }
}
