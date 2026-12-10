import { Injectable } from "@angular/core";

/** A list being built on the List page. */
export interface DraftField { sourceTable: string; sourceColumn: string; headerName: string; filterValues?: string[]; }
export interface Draft { familyId: number | null; name: string; fields: DraftField[]; }

/**
 * What the page keeps while the user moves between screens, as before: searches, the History page and its open send,
 * the list being built, the Export page's tab and its Synthesis, the dashboard numbers (they set how often screens
 * refresh) and the lists.
 */
@Injectable({ providedIn: "root" })
export class AppState {
    dashboard: any = null;
    dashboardJson: string | null = null;
    search: Record<string, string> = { history: "", subscribers: "", templates: "" };
    listOffset: Record<string, number> = { history: 0, subscribers: 0, templates: 0 };
    openJobId: string | null = null;
    /** Approvals: the versions waiting for a List Owner, each with the version before it. */
    templates: any[] = [];
    /** The List page: every version of the list being edited, and the page of versions in the table. */
    listVersions: any[] = [];
    /** How many versions the list being edited has, and how many of them were read (the newest ones). */
    listVersionsTotal = 0;
    listVersionsLoaded = 0;
    templatePage: any = null;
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
