import { Injectable, signal } from "@angular/core";

export interface ToastAction { label: string; run: () => void; }

/** The message at the bottom of the screen. */
@Injectable({ providedIn: "root" })
export class Toast {
    readonly message = signal("");
    readonly className = signal("toast");
    readonly action = signal<ToastAction | null>(null);
    private timer: ReturnType<typeof setTimeout> | undefined;

    show(message: string, tone?: string, action?: ToastAction): void {
        this.message.set(message);
        this.action.set(action || null);
        this.className.set("toast show " + (tone || "") + (action ? " has-action" : ""));
        clearTimeout(this.timer);
        this.timer = setTimeout(() => this.hide(), action ? 6000 : 3200);
    }

    hide(): void {
        this.className.update(name => name.replace(/(^| )show( |$)/, "$1").replace(/  +/g, " "));
    }

    runAction(): void {
        const action = this.action();
        this.hide();
        if (action) action.run();
    }
}
