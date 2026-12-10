import { ChangeDetectionStrategy, Component, ElementRef, OnInit, ViewEncapsulation, inject } from "@angular/core";
import { Screen } from "./screen";

const LIST_PAGE = 25;
const FILE_PAGE = 25;

/** History: the sends, 25 a page, searchable; a send opens to show each subscriber's file. */
@Component({
    selector: "app-history",
    changeDetection: ChangeDetectionStrategy.Eager,
    templateUrl: "./history.html",
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class History extends Screen implements OnInit {
    private readonly host = inject(ElementRef);
    jobs: any = null;
    jobDetail: any = null;
    private searchTimer: ReturnType<typeof setTimeout> | undefined;

    ngOnInit(): void {
        this.open();
    }

    protected async refresh(): Promise<void> {
        this.jobs = await this.loadJobs();
        if (this.state.openJobId) this.jobDetail = await this.loadDetail(this.state.openJobId);
    }

    /** Which files of the open send are listed: all, or only the failed ones; from which one. */
    fileStatus = "";
    fileOffset = 0;

    /** One page of the open send's files (a send to thousands of subscribers has thousands of files). */
    private loadDetail(id: string | number): Promise<any> {
        return this.api.get(`/api/jobs/${id}?status=${this.fileStatus}&offset=${this.fileOffset}&limit=${FILE_PAGE}&auditLimit=1`);
    }

    async showFiles(status: string): Promise<void> {
        this.fileStatus = status;
        this.fileOffset = 0;
        this.jobDetail = await this.loadDetail(this.state.openJobId!);
    }

    async turnFilePage(step: number): Promise<void> {
        this.fileOffset = Math.max(0, this.fileOffset + step * FILE_PAGE);
        this.jobDetail = await this.loadDetail(this.state.openJobId!);
    }

    private loadJobs(): Promise<any> {
        return this.api.get(`/api/jobs?q=${encodeURIComponent(this.state.search["history"])}&offset=${this.state.listOffset["history"]}&limit=${LIST_PAGE}`);
    }

    get page(): any {
        return this.jobs || { total: 0, offset: 0, jobs: [] };
    }

    get search(): string {
        return this.state.search["history"];
    }

    isOpen(job: any): boolean {
        return String(this.state.openJobId) === String(job.id);
    }

    protected override pollDelay(): number {
        return this.state.dashboard && this.state.dashboard.inProgressJobs > 0 ? 2000 : 15000;
    }

    protected override async pollOnce(): Promise<void> {
        try {
            const dashboard = await this.api.get("/api/dashboard");
            const busy = dashboard.inProgressJobs > 0;
            const snapshot = JSON.stringify(dashboard);
            const changed = snapshot !== this.state.dashboardJson;
            this.state.dashboard = dashboard;
            this.state.dashboardJson = snapshot;
            if (!changed && !busy) return;
            this.jobs = await this.loadJobs();
            if (this.state.openJobId) this.jobDetail = await this.loadDetail(this.state.openJobId);
        } catch {
            /* keep the current screen if a refresh fails */
        }
    }

    async toggle(job: any, event: Event): Promise<void> {
        if ((event.target as Element).closest("a")) return;
        const id = String(job.id);
        this.state.openJobId = String(this.state.openJobId) === id ? null : id;
        if (this.state.openJobId) {
            this.fileStatus = "";
            this.fileOffset = 0;
            this.jobDetail = await this.loadDetail(id);
        }
    }

    async turnPage(step: number): Promise<void> {
        this.state.listOffset["history"] = Math.max(0, this.state.listOffset["history"] + step * LIST_PAGE);
        try {
            this.jobs = await this.loadJobs();
            (document.getElementById("main") as HTMLElement).scrollIntoView({ block: "start" });
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }

    onSearch(value: string): void {
        this.state.search["history"] = value;
        this.state.listOffset["history"] = 0;
        clearTimeout(this.searchTimer);
        this.searchTimer = setTimeout(async () => {
            try {
                await this.refresh();
            } catch (error) {
                this.toast.show((error as Error).message, "error");
            }
        }, 200);
    }

    async retry(detail: any, file: any): Promise<void> {
        try {
            await this.api.post(`/api/jobs/${detail.id}/files/${file.id}/retry`);
            this.jobDetail = await this.loadDetail(detail.id);
            this.jobs = await this.loadJobs();
            this.toast.show("File sent again", "success");
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }

    async proof(detail: any, file: any): Promise<void> {
        try {
            const result = await this.api.post(`/api/jobs/${detail.id}/files/${file.id}/proof`);
            this.toast.show(result.result + ". " + result.message, result.result === "MATCH" ? "success" : "error");
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }

    fileHref(detail: any, file: any): string {
        return this.api.href(`/api/jobs/${detail.id}/files/${file.id}`);
    }
}
