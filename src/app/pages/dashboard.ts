import { ChangeDetectionStrategy, Component, OnInit, ViewEncapsulation, inject } from "@angular/core";
import { Router } from "@angular/router";
import { Screen } from "./screen";

/** Dashboard: files still to deliver, what is running, the recent sends. */
@Component({
    selector: "app-dashboard",
    changeDetection: ChangeDetectionStrategy.Eager,
    templateUrl: "./dashboard.html",
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class Dashboard extends Screen implements OnInit {
    private readonly router = inject(Router);

    ngOnInit(): void {
        this.open();
    }

    protected async refresh(): Promise<void> {
        this.state.dashboard = await this.api.get("/api/dashboard");
    }

    get data(): any {
        return this.state.dashboard || {};
    }

    protected override pollDelay(): number {
        return this.state.dashboard && this.state.dashboard.inProgressJobs > 0 ? 2000 : 15000;
    }

    protected override async pollOnce(): Promise<void> {
        try {
            const dashboard = await this.api.get("/api/dashboard");
            const snapshot = JSON.stringify(dashboard);
            this.state.dashboard = dashboard;
            this.state.dashboardJson = snapshot;
        } catch {
            /* keep the current screen if a refresh fails */
        }
    }

    openSend(id: number): void {
        this.state.listOffset["history"] = 0;
        this.state.openJobId = String(id);
        this.router.navigateByUrl("/history");
    }
}
