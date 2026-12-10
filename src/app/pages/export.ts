import { ChangeDetectionStrategy, Component, OnInit, ViewEncapsulation } from "@angular/core";
import { NgTemplateOutlet } from "@angular/common";
import { Screen } from "./screen";
import { SUBSCRIBER_NOTE, ownFormats } from "../core/format";

const SEND_PAGE = 10;
const SYNTHESIS_PAGE = 50;
const LIST_PAGE = 25;
const PICK_PAGE = 50;
const VERSION_PAGE = 25;
const SYNTHESIS_VERSIONS = 50;

/** The banner after a send was started. */
interface SentMessage { id: number; listName: string; number: number; count: number; records: number; }

/**
 * Export: Export Latest (take a data version now, then send it), Previous Versions (stored versions, as XML or sent)
 * and Synthesis (what changed between two data versions). The tab, the lists and the Synthesis are kept between visits;
 * the send page and the banner are not.
 */
@Component({
    selector: "app-export",
    changeDetection: ChangeDetectionStrategy.Eager,
    templateUrl: "./export.html",
    imports: [NgTemplateOutlet],
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class Export extends Screen implements OnInit {
    /** The open send page (null: the tabs are shown). */
    dialog: any = null;
    message: SentMessage | null = null;
    readonly ownFormats = ownFormats;
    readonly formatNote = SUBSCRIBER_NOTE.split(". ")[0];
    readonly filters = [["CHANGES", "All changes"], ["ADDED", "Added"], ["REMOVED", "Removed"], ["CHANGED", "Changed"], ["ALL", "Every record"]];
    private synthesisTimer: ReturnType<typeof setTimeout> | undefined;

    ngOnInit(): void {
        this.open();
    }

    protected async refresh(): Promise<void> {
    }

    protected override afterLoad(): void {
        this.startExportPage();
    }

    override ngOnDestroy(): void {
        super.ngOnDestroy();
        clearTimeout(this.synthesisTimer);
    }

    get view(): any {
        if (!this.state.xp) {
            this.state.xp = {
                tab: "latest",
                lists: null,          // one page of the lists with their newest data version (Export Latest, Synthesis)
                listsTotal: 0, listsOffset: 0, listsQ: "",
                pick: null,           // Previous Versions: the lists to choose from { q, lists, total }
                familyId: null,       // Previous Versions: the list shown
                familyName: "",
                versions: null,       // one page of its data versions
                versionsTotal: 0, versionsOffset: 0,
                syn: null             // Synthesis: { familyId, versions, after, before, summary, group, change, q, offset, page, detail, seq }
            };
        }
        return this.state.xp;
    }

    async startExportPage(): Promise<void> {
        const view = this.view;
        if (view.tab === "previous") {
            if (!view.pick) await this.loadPick();
            if (!view.familyId && view.pick.lists.length) this.chooseFamily(view.pick.lists[0].familyId, view.pick.lists[0].name);
            if (view.familyId && !view.versions) await this.loadVersions();
        } else if (!view.lists) {
            await this.loadLists();
        }
    }

    private static row(list: any): any {
        return { familyId: list.id, name: list.name, versions: list.dataVersions, latest: list.newestData };
    }

    /** One page of the lists (its newest version) with their newest data version: the Export Latest and Synthesis tables. */
    async loadLists(): Promise<void> {
        const view = this.view;
        try {
            const page = await this.api.get<any>(`/api/lists?q=${encodeURIComponent(view.listsQ)}&offset=${view.listsOffset}&limit=${LIST_PAGE}`);
            view.lists = page.lists.map(Export.row);
            view.listsTotal = page.total;
        } catch (error) {
            view.lists = [];
            view.listsTotal = 0;
            this.toast.show((error as Error).message, "error");
        }
    }

    private listTimer: ReturnType<typeof setTimeout> | undefined;

    searchLists(value: string): void {
        this.view.listsQ = value;
        this.view.listsOffset = 0;
        clearTimeout(this.listTimer);
        this.listTimer = setTimeout(() => this.loadLists(), 250);
    }

    async turnListsPage(step: number): Promise<void> {
        this.view.listsOffset = Math.max(0, this.view.listsOffset + step * LIST_PAGE);
        await this.loadLists();
    }

    /** The lists to choose from on Previous Versions: the first matches of what was typed, and the list shown. */
    async loadPick(): Promise<void> {
        const view = this.view;
        const q = view.pick ? view.pick.q : "";
        try {
            const page = await this.api.get<any>(`/api/lists?q=${encodeURIComponent(q)}&limit=${PICK_PAGE}`);
            const lists = page.lists.map(Export.row);
            if (view.familyId && !lists.some((list: any) => list.familyId === view.familyId)) {
                lists.unshift({ familyId: view.familyId, name: view.familyName });
            }
            view.pick = { q, lists, total: page.total };
        } catch (error) {
            view.pick = { q, lists: [], total: 0 };
            this.toast.show((error as Error).message, "error");
        }
    }

    private pickTimer: ReturnType<typeof setTimeout> | undefined;

    findPick(value: string): void {
        this.view.pick = { ...(this.view.pick || { lists: [], total: 0 }), q: value };
        clearTimeout(this.pickTimer);
        this.pickTimer = setTimeout(() => this.loadPick(), 250);
    }

    private chooseFamily(familyId: number, name: string): void {
        const view = this.view;
        view.familyId = familyId;
        view.familyName = name;
        view.versions = null;
        view.versionsOffset = 0;
    }

    /** One page of the data versions of the list shown, newest first. */
    async loadVersions(): Promise<void> {
        const view = this.view;
        const familyId = view.familyId;
        try {
            const page = await this.api.get<any>(`/api/data-versions?familyId=${familyId}&offset=${view.versionsOffset}&limit=${VERSION_PAGE}`);
            if (view.familyId !== familyId) return;
            view.versions = page.versions;
            view.versionsTotal = page.total;
        } catch {
            view.versions = [];
            view.versionsTotal = 0;
        }
    }

    async turnVersionsPage(step: number): Promise<void> {
        this.view.versionsOffset = Math.max(0, this.view.versionsOffset + step * VERSION_PAGE);
        await this.loadVersions();
    }

    showTab(name: string): void {
        this.view.tab = name;
        this.startExportPage();
    }

    xmlHref(versionId: any): string {
        return this.api.href(`/api/data-versions/${versionId}/xml`);
    }

    csvHref(versionId: any): string {
        return this.api.href(`/api/data-versions/${versionId}/csv`);
    }

    /** One file per chosen subscriber and format (a subscriber with XML and CSV receives two). */
    fileCount(send: any): number {
        let total = 0;
        for (const files of send.chosen.values()) total += files;
        return total;
    }

    groupCounts(version: any): string {
        return Object.entries(version.groups || {}).map(([group, count]) => group + " " + this.num(count)).join(" · ");
    }

    pickFamily(value: string): void {
        const picked = (this.view.pick ? this.view.pick.lists : []).find((list: any) => String(list.familyId) === String(value));
        this.chooseFamily(Number(value), picked ? picked.name : "");
        this.loadVersions();
    }

    /* ---------- The send page ---------- */

    get lede(): string {
        if (this.dialog.step === "checking") return "Reading the current data and preparing a version.";
        if (this.dialog.step === "error") return "This export could not be prepared.";
        return "Tick the subscribers who receive this version, or download it.";
    }

    closeDialog(): void {
        this.dialog = null;
        this.startExportPage();
    }

    /** Export: reads the list's current data into a data version (or reuses the newest), then opens the send page. */
    async openExportLatest(familyId: number): Promise<void> {
        const view = this.view;
        const list = view.lists.find((entry: any) => entry.familyId === familyId);
        const d: any = { kind: "latest", step: "checking", name: list.name, title: "Export " + list.name };
        this.dialog = d;
        this.message = null;
        try {
            const taken = await this.api.post<any>("/api/data-versions?familyId=" + familyId);
            if (this.dialog !== d) return;
            Object.assign(d, { step: "ready", version: taken.version, created: taken.created });
            view.lists = null;
            view.versions = null;
            await this.loadSendRows();
        } catch (error) {
            if (this.dialog !== d) return;
            Object.assign(d, { step: "error", error: (error as Error).message });
        }
    }

    /** Previous Versions → Send: opens the send page for a stored version. */
    async openSendVersion(versionId: number): Promise<void> {
        const version = (this.view.versions || []).find((entry: any) => entry.id === versionId);
        if (!version) return;
        this.dialog = { kind: "previous", step: "ready", version, title: `Send ${version.listName} data version ${version.number}` };
        this.message = null;
        await this.loadSendRows();
    }

    /**
     * The send page: one page of active subscribers at a time from the server (those on the version's list first), so it
     * stays fast with thousands of subscribers. The ticked ones are kept as id → number of files; "Select all" asks the
     * server for the ids, so a subscriber need not be on the page to be ticked.
     */
    async loadSendRows(): Promise<void> {
        const d = this.dialog;
        d.send = { loading: true };
        try {
            if (!this.state.formats) this.state.formats = await this.api.get("/api/subscribers/formats");
            const [mine, page] = await Promise.all([
                this.api.get<any[]>(`/api/subscribers/ids?active=true&familyId=${d.version.familyId}`),
                this.api.get<any>(this.sendPageUrl(d, "", 0))]);
            if (this.dialog !== d) return;
            d.send = {
                rows: this.sendRows(d, page), total: page.total, activeTotal: page.total, listIds: mine.map(item => item.id),
                chosen: new Map(mine.map(item => [item.id, item.files])), q: "", page: 0, busy: false, seq: 0, paging: false
            };
        } catch (error) {
            if (this.dialog !== d) return;
            d.send = { error: (error as Error).message };
        }
    }

    private sendPageUrl(d: any, q: string, page: number): string {
        return `/api/subscribers/page?active=true&familyId=${d.version.familyId}&q=${encodeURIComponent(q)}&offset=${page * SEND_PAGE}&limit=${SEND_PAGE}`;
    }

    private sendRows(d: any, page: any): any[] {
        return page.subscribers.map((item: any) => ({
            id: item.id, name: item.name, formatType: item.formatType, scope: item.scope, exportMode: item.exportMode,
            templateName: item.templateName, onList: item.templateFamilyId === d.version.familyId
        }));
    }

    /** Loads the page {@code send.page} of the subscribers matching {@code send.q}. */
    async loadSendPage(send: any): Promise<void> {
        const d = this.dialog;
        const seq = ++send.seq;
        send.paging = true;
        try {
            const page = await this.api.get<any>(this.sendPageUrl(d, send.q, send.page));
            if (this.dialog !== d || seq !== send.seq) return;
            send.rows = this.sendRows(d, page);
            send.total = page.total;
            if (!send.q) send.activeTotal = page.total;
        } catch (error) {
            if (this.dialog === d && seq === send.seq) this.toast.show((error as Error).message, "error");
        } finally {
            if (seq === send.seq) send.paging = false;
        }
    }

    pageRows(send: any): any[] {
        return send.rows;
    }

    pages(send: any): number {
        return Math.max(1, Math.ceil(send.total / SEND_PAGE));
    }

    turnSendPage(send: any, step: number): void {
        send.page = Math.max(0, send.page + step);
        this.loadSendPage(send);
    }

    tick(send: any, row: any, on: boolean): void {
        if (on) send.chosen.set(row.id, Math.max(1, ownFormats(row.formatType).length)); else send.chosen.delete(row.id);
    }

    async chooseAll(send: any, mode: string): Promise<void> {
        if (mode === "none") {
            send.chosen = new Map();
        } else if (mode === "list") {
            send.chosen = new Map((await this.api.get<any[]>(`/api/subscribers/ids?active=true&familyId=${this.dialog.version.familyId}`)).map(item => [item.id, item.files]));
        } else {
            send.chosen = new Map((await this.api.get<any[]>("/api/subscribers/ids?active=true")).map(item => [item.id, item.files]));
        }
    }

    private searchTimer: ReturnType<typeof setTimeout> | undefined;

    findSubscriber(send: any, value: string): void {
        send.q = value;
        send.page = 0;
        clearTimeout(this.searchTimer);
        this.searchTimer = setTimeout(() => this.loadSendPage(send), 250);
    }

    /** Reviews what the ticked subscribers get (nothing is sent yet), then sends it: one click for the user. */
    async confirmSend(): Promise<void> {
        const d = this.dialog;
        const send = d.send;
        if (send.busy) return;
        send.busy = true;
        try {
            const ids = [...send.chosen.keys()];
            const review = await this.api.post<any>(`/api/data-versions/${d.version.id}/send/review`, { subscriberIds: ids });
            const job = await this.api.post<any>(`/api/data-versions/${d.version.id}/send`, { subscriberIds: ids, reviewToken: review.reviewToken });
            this.message = { id: job.id, listName: d.version.listName, number: d.version.number, count: ids.length, records: d.version.records };
            this.toast.show("Send " + job.id + " started", "success");
            this.closeDialog();
        } catch (error) {
            this.toast.show((error as Error).message, "error");
            send.busy = false;
        }
    }

    /* ---------- Synthesis ---------- */

    get s(): any {
        const view = this.view;
        if (!view.syn) {
            view.syn = { familyId: null, versions: [], after: null, before: null, summary: null, group: null, change: "CHANGES", q: "",
                offset: 0, page: null, detail: null, busy: false, error: null, seq: 0 };
        }
        return view.syn;
    }

    get synList(): any {
        return { name: this.s.listName };
    }

    async selectSynthesisList(familyId: number): Promise<void> {
        const list = (this.view.lists || []).find((item: any) => item.familyId === familyId);
        Object.assign(this.s, { familyId, listName: list ? list.name : "", versions: [], versionsTotal: 0, after: null, before: null, summary: null,
            group: null, page: null, detail: null, offset: 0, change: "CHANGES", q: "", error: null });
        await this.loadSynthesisVersions();
    }

    synBack(): void {
        this.s.familyId = null;
    }

    async loadSynthesisVersions(): Promise<void> {
        const s = this.s;
        // The newest versions; older ones are added on request ("Show older versions").
        const page = await this.api.get<any>(`/api/data-versions?familyId=${s.familyId}&limit=${SYNTHESIS_VERSIONS}`);
        s.versions = page.versions;
        s.versionsTotal = page.total;
        s.after = s.versions[0] ? s.versions[0].id : null;
        s.before = s.versions[1] ? s.versions[1].id : null;
        await this.loadSynthesisSummary();
    }

    /** Adds the next older data versions to the two menus. */
    async showOlderVersions(): Promise<void> {
        const s = this.s;
        const page = await this.api.get<any>(`/api/data-versions?familyId=${s.familyId}&offset=${s.versions.length}&limit=${SYNTHESIS_VERSIONS}`);
        s.versions = [...s.versions, ...page.versions];
        s.versionsTotal = page.total;
    }

    async takeSynthesisVersion(): Promise<void> {
        const s = this.s;
        s.busy = true;
        try {
            const taken = await this.api.post<any>("/api/data-versions?familyId=" + s.familyId);
            this.toast.show(taken.created ? "Data version " + taken.version.number + " stored (" + this.num(taken.version.records) + " records)"
                : "The data has not changed since version " + taken.version.number + ": nothing new was stored", taken.created ? "success" : "info");
            this.view.lists = null;
            await this.loadLists();
            await this.loadSynthesisVersions();
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
        s.busy = false;
    }

    pickVersion(which: "before" | "after", value: string): void {
        this.s[which] = Number(value);
        this.loadSynthesisSummary();
    }

    async loadSynthesisSummary(): Promise<void> {
        const s = this.s;
        Object.assign(s, { summary: null, page: null, detail: null, error: null });
        if (!s.after || !s.before || s.after === s.before) return;
        const seq = ++s.seq;
        try {
            const summary = await this.api.get<any>(`/api/data-versions/${s.after}/compare/${s.before}/summary`);
            if (seq !== s.seq) return;
            s.summary = summary;
            if (!s.group || !summary.groups.some((group: any) => group.group === s.group)) s.group = summary.groups[0] ? summary.groups[0].group : null;
            s.offset = 0;
            await this.loadSynthesisRecords();
        } catch (error) {
            if (seq !== s.seq) return;
            s.error = (error as Error).message;
        }
    }

    async loadSynthesisRecords(): Promise<void> {
        const s = this.s;
        if (!s.summary || !s.group) return;
        const seq = ++s.seq;
        try {
            const page = await this.api.get(`/api/data-versions/${s.after}/compare/${s.before}/records?group=${encodeURIComponent(s.group)}`
                + `&change=${s.change}&q=${encodeURIComponent(s.q)}&offset=${s.offset}&limit=${SYNTHESIS_PAGE}`);
            if (seq !== s.seq) return;
            s.page = page;
        } catch (error) {
            s.page = { total: 0, offset: 0, records: [], error: (error as Error).message };
        }
    }

    get synGroup(): any {
        return this.s.summary ? this.s.summary.groups.find((item: any) => item.group === this.s.group) : null;
    }

    pickGroup(name: string): void {
        Object.assign(this.s, { group: name, change: "CHANGES", q: "", offset: 0, page: null, detail: null });
        this.loadSynthesisRecords();
    }

    pickChange(value: string): void {
        Object.assign(this.s, { change: value, offset: 0, page: null });
        this.loadSynthesisRecords();
    }

    turnPage(step: number): void {
        this.s.offset = Math.max(0, this.s.offset + step * SYNTHESIS_PAGE);
        this.loadSynthesisRecords();
    }

    searchKey(value: string): void {
        this.s.q = value;
        this.s.offset = 0;
        clearTimeout(this.synthesisTimer);
        this.synthesisTimer = setTimeout(() => this.loadSynthesisRecords(), 250);
    }

    async openRecord(key: string): Promise<void> {
        const s = this.s;
        try {
            s.detail = await this.api.get(`/api/data-versions/${s.after}/compare/${s.before}/record?group=${encodeURIComponent(s.group)}&key=${encodeURIComponent(key)}`);
        } catch (error) {
            this.toast.show((error as Error).message, "error");
            return;
        }
        setTimeout(() => document.getElementById("syn-detail")?.scrollIntoView({ block: "start", behavior: "smooth" }));
    }

    layoutText(group: any): string {
        return [
            group.columnsAdded.length ? "Columns added: " + group.columnsAdded.join(", ") : "",
            group.columnsRemoved.length ? "Columns removed: " + group.columnsRemoved.join(", ") : ""
        ].filter(Boolean).join(" · ");
    }

    changeClass(change: string): string {
        return "chip " + (({ ADDED: "added", REMOVED: "removed", CHANGED: "changed" } as Record<string, string>)[change] || "same");
    }

    lower(value: unknown): string {
        return String(value).toLowerCase();
    }

    entries(value: any): [string, any][] {
        return Object.entries(value || {});
    }
}
