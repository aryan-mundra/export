import { ChangeDetectionStrategy, Component, ViewEncapsulation, inject, signal } from "@angular/core";
import { NgTemplateOutlet } from "@angular/common";
import { NavigationEnd, Router, RouterOutlet } from "@angular/router";
import { filter } from "rxjs";
import { Badges } from "./core/badges";
import { Layers } from "./core/layers";
import { Loader } from "./core/loader";
import { Session } from "./core/session";
import { Toast } from "./core/toast";

const PAGES = ["dashboard", "export", "history", "subscribers", "templates", "approvals"];

/**
 * The page's frame, as index.html was: the sign-in screen, the sidebar, the page area (#main), the message at the bottom
 * and the dialogs. The sidebar's Database switch and the sign-in page's demo accounts are gone.
 */
@Component({
    selector: "app-root",
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [RouterOutlet, NgTemplateOutlet],
    templateUrl: "./app.html",
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class App {
    readonly session = inject(Session);
    readonly badges = inject(Badges);
    readonly toast = inject(Toast);
    readonly layers = inject(Layers);
    readonly loader = inject(Loader);
    private readonly router = inject(Router);
    readonly page = signal("dashboard");
    readonly loginError = signal<string | null>(null);

    constructor() {
        this.router.events.pipe(filter(event => event instanceof NavigationEnd)).subscribe(() => {
            const name = this.router.url.replace(/^\//, "").split("?")[0];
            this.page.set(name === "subscribers/new" ? "subscriber-new" : PAGES.includes(name) ? name : "dashboard");
        });
        this.session.boot();
    }

    current(link: string): boolean {
        if (!this.session.visited) return false;
        return this.page() === link || (this.page() === "subscriber-new" && link === "subscribers");
    }

    initials(): string {
        const parts = String(this.session.user()?.displayName || "").split(/\s+/).filter(Boolean);
        return ((parts[0] || "").charAt(0) + (parts[1] || "").charAt(0)).toUpperCase();
    }

    async signIn(event: Event): Promise<void> {
        event.preventDefault();
        const form = new FormData(event.target as HTMLFormElement);
        this.loginError.set(null);
        try {
            await this.session.login(String(form.get("username")), String(form.get("password")));
        } catch (error) {
            this.loginError.set((error as Error).message);
        }
    }

    signOut(): void {
        this.session.logout();
    }
}
