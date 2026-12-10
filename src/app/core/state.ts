import { Injectable } from "@angular/core";

/** A list being built on the List page. */
export interface DraftField { sourceTable: string; sourceColumn: string; headerName: string; filterValues?: string[]; }
export interface Draft { familyId: number | null; name: string; fields: DraftField[]; }

/**
 * What the page keeps while the user moves between screens, as before: searches, the History page and its open send,
 * the list being built, the Export page's tab and its Synthesis, the dashboard numbers (they set how often screens
 * refresh) and the newest lists (for the sidebar's counts).
 */
@Injectable({ providedIn: "root" })
export class AppState {
    dashboard: any = null;
    dashboardJson: string | null = null;
    search: Record<string, string> = { history: "", subscribers: "" };
    listOffset: Record<string, number> = { history: 0 };
    openJobId: string | null = null;
    templates: any[] = [];
    templateDraft: Draft | null = null;
    templateStep = "columns";
    activeTable: string | null = null;
    tableFilter = "";
    formats: string[] | null = null;
    /** The Export page: its tab, lists, versions and Synthesis (kept between visits). */
    xp: any = null;
    /** The previews of each group on the List page (seq: the newest request). */
    groupPreview: any = null;

    reset(): void {
        this.dashboard = null;
        this.dashboardJson = null;
    }
}
