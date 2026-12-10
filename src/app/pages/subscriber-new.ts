import { ChangeDetectionStrategy, Component, OnInit, ViewEncapsulation, inject } from "@angular/core";
import { Router } from "@angular/router";
import { Screen } from "./screen";
import { Family, listFamilies, notApprovedText } from "./lists";
import { SUBSCRIBER_MODES, SUBSCRIBER_NOTE, SUBSCRIBER_SCOPES } from "../core/format";

/** Add subscriber: the formats, the list, and where the file is delivered. */
@Component({
    selector: "app-subscriber-new",
    changeDetection: ChangeDetectionStrategy.Eager,
    templateUrl: "./subscriber-new.html",
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class SubscriberNew extends Screen implements OnInit {
    private readonly router = inject(Router);
    readonly scopes = SUBSCRIBER_SCOPES;
    readonly modes = SUBSCRIBER_MODES;
    readonly note = SUBSCRIBER_NOTE;
    readonly notApprovedText = notApprovedText;
    families: Family[] = [];

    ngOnInit(): void {
        this.open();
    }

    protected async refresh(): Promise<void> {
        [this.state.lists, this.state.formats] = await Promise.all([this.api.get("/api/lists"), this.api.get("/api/subscribers/formats")]);
        this.families = listFamilies(this.state.lists);
    }

    formatChoices(): string[] {
        return this.state.formats && this.state.formats.length ? this.state.formats : ["XML"];
    }

    toggleFormat(event: Event): void {
        const box = event.target as HTMLInputElement;
        box.closest("label")?.classList.toggle("on", box.checked);
    }

    async add(event: Event): Promise<void> {
        event.preventDefault();
        const form = new FormData(event.target as HTMLFormElement);
        try {
            await this.api.post("/api/subscribers", {
                name: form.get("name"),
                formatType: form.getAll("formatType").join(","),
                scope: form.get("scope"),
                exportMode: form.get("exportMode"),
                businessLine: form.get("businessLine"),
                region: form.get("region"),
                cftEndpoint: form.get("cftEndpoint"),
                templateId: Number(form.get("templateId")) || null,
                active: true
            });
            this.toast.show("Subscriber added", "success");
            this.state.search["subscribers"] = "";
            this.state.listOffset["subscribers"] = 0;
            this.router.navigateByUrl("/subscribers");
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }
}
