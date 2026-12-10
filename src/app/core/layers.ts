import { Injectable, TemplateRef, signal } from "@angular/core";

/**
 * What is drawn outside the page, as the page drew it into #modal-root and at the end of the body: a dialog, and the
 * filter list of a column. A page gives a template of its own, so the dialog keeps the page's data and handlers.
 */
@Injectable({ providedIn: "root" })
export class Layers {
    readonly modal = signal<TemplateRef<unknown> | null>(null);
    readonly overlay = signal<TemplateRef<unknown> | null>(null);

    openModal(template: TemplateRef<unknown>): void {
        this.modal.set(template);
    }

    closeModal(): void {
        this.modal.set(null);
    }
}
