import { Injectable, inject, signal } from "@angular/core";
import { Router } from "@angular/router";
import { Api } from "./api";
import { Badges } from "./badges";
import { Poll } from "./poll";

export interface User { username: string; displayName: string; role: string; }

/** Who is signed in, signing in and out, and where the page opens after signing in. */
@Injectable({ providedIn: "root" })
export class Session {
    private readonly api = inject(Api);
    private readonly router = inject(Router);
    private readonly badges = inject(Badges);
    private readonly poll = inject(Poll);
    /** null: signed out (the sign-in screen). */
    readonly user = signal<User | null>(null);
    /** false until the first check of the session has answered. */
    readonly checked = signal(false);
    /** true once signed in and on the screen to open: the page area is drawn from then on. */
    readonly entered = signal(false);
    /** true once a screen has been opened: the sidebar shows the current screen from then on, as before. */
    visited = false;

    constructor() {
        this.api.signedOut.subscribe(() => this.showLogin());
        this.badges.user = () => this.user();
    }

    async boot(): Promise<void> {
        try {
            this.user.set(await this.api.get<User>("/api/auth/me"));
            this.checked.set(true);
            this.enterApp(false);
        } catch {
            this.checked.set(true);
            this.showLogin();
        }
    }

    async login(username: string, password: string): Promise<void> {
        this.user.set(await this.api.post<User>("/api/auth/login", { username, password }));
        this.enterApp(true);
    }

    async logout(): Promise<void> {
        await this.api.post("/api/auth/logout");
        this.showLogin();
    }

    isApprover(): boolean {
        return this.user()?.role === "APPROVER";
    }

    private async enterApp(fromLogin: boolean): Promise<void> {
        document.body.classList.remove("signed-out");
        this.badges.update();
        const hash = location.hash;
        let target: string | null = null;
        if (fromLogin && this.isApprover()) {
            target = "/approvals";
        } else if (!this.isApprover() && (hash === "" || hash === "#")) {
            target = "/dashboard";
        } else if (this.isApprover() && (hash === "" || hash === "#" || hash === "#/dashboard")) {
            target = "/approvals";
        }
        if (target && target !== this.router.url) await this.router.navigateByUrl(target);
        this.visited = true;
        this.entered.set(true);
    }

    /** Opens a screen; when it is already open it is loaded and drawn again, as before. */
    go(url: string): void {
        this.router.navigateByUrl(url, { onSameUrlNavigation: "reload" });
    }

    showLogin(): void {
        this.entered.set(false);
        this.user.set(null);
        this.poll.stop();
        document.body.classList.add("signed-out");
    }
}
