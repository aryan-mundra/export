import { ChangeDetectionStrategy, Component, OnInit, ViewEncapsulation } from "@angular/core";
import { NgTemplateOutlet } from "@angular/common";
import { Screen } from "./screen";
import { SUBSCRIBER_NOTE, ownFormats } from "../core/format";

const SEND_PAGE = 10;
const SYNTHESIS_PAGE = 50;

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
                lists: null,          // lists with their newest data version
                familyId: null,       // Previous Versions: the list shown
                versions: null,
                syn: null             // Synthesis: { familyId, versions, after, before, summary, group, change, q, offset, page, detail, seq }
            };
        }
        return this.state.xp;
    }

    async startExportPage(): Promise<void> {
        const view = this.view;
        if (!view.lists) await this.loadLists();
        if (view.tab === "previous" && !view.familyId && view.lists.length) view.familyId = view.lists[0].familyId;
        if (view.tab === "previous" && view.familyId && !view.versions) {
            view.versions = await this.api.get("/api/data-versions?familyId=" + view.familyId).catch(() => []);
        }
    }

    /** Every list (its newest version) with its newest data version. */
    async loadLists(): Promise<void> {
        const view = this.view;
        try {
            const [templates, versions] = await Promise.all([this.api.get<any[]>("/api/format-templates"), this.api.get<any[]>("/api/data-versions")]);
            const families = new Map<any, any>();
            templates.forEach(template => {
                const known = families.get(template.familyId);
                if (!known || template.versionNumber > known.versionNumber) families.set(template.familyId, template);
            });
            view.lists = [...families.values()].sort((a, b) => a.name.localeCompare(b.name)).map(template => {
                const own = versions.filter(version => version.familyId === template.familyId);
                return { familyId: template.familyId, name: template.name, versions: own.length, latest: own[0] || null };
            });
        } catch (error) {
            view.lists = [];
            this.toast.show((error as Error).message, "error");
        }
    }

    showTab(name: string): void {
        this.view.tab = name;
        this.startExportPage();
    }

    xmlHref(versionId: any): string {
        return this.api.href(`/api/data-versions/${versionId}/xml`);
    }

    groupCounts(version: any): string {
        return Object.entries(version.groups || {}).map(([group, count]) => group + " " + this.num(count)).join(" · ");
    }

    pickFamily(value: string): void {
        const view = this.view;
        view.familyId = Number(value);
        view.versions = null;
        this.api.get("/api/data-versions?familyId=" + view.familyId).catch(() => []).then(versions => {
            view.versions = versions;
        });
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

    /** Every active subscriber: those on the version's list first (ticked), then the others. */
    async loadSendRows(): Promise<void> {
        const d = this.dialog;
        d.send = { loading: true };
        try {
            if (!this.state.formats) this.state.formats = await this.api.get("/api/subscribers/formats");
            const all = (await this.api.get<any[]>("/api/subscribers")).filter(item => item.active);
            if (this.dialog !== d) return;
            const rows = all.map(item => ({
                id: item.id, name: item.name, formatType: item.formatType, scope: item.scope, exportMode: item.exportMode,
                templateName: item.templateName, onList: item.templateFamilyId === d.version.familyId
            })).sort((a, b) => (Number(b.onList) - Number(a.onList)) || a.name.localeCompare(b.name));
            d.send = { rows, chosen: new Set(rows.filter(row => row.onList).map(row => row.id)), q: "", page: 0, busy: false };
        } catch (error) {
            if (this.dialog !== d) return;
            d.send = { error: (error as Error).message };
        }
    }

    matching(send: any): any[] {
        return send.rows.filter((row: any) => !send.q || row.name.toLowerCase().includes(send.q.toLowerCase()));
    }

    pageRows(send: any): any[] {
        return this.matching(send).slice(send.page * SEND_PAGE, (send.page + 1) * SEND_PAGE);
    }

    pages(send: any): number {
        return Math.max(1, Math.ceil(this.matching(send).length / SEND_PAGE));
    }

    onList(send: any): any[] {
        return send.rows.filter((row: any) => row.onList);
    }

    tick(send: any, id: number, on: boolean): void {
        if (on) send.chosen.add(id); else send.chosen.delete(id);
    }

    chooseAll(send: any, mode: string): void {
        send.chosen = new Set(mode === "all" ? send.rows.map((row: any) => row.id) : mode === "list" ? this.onList(send).map((row: any) => row.id) : []);
    }

    findSubscriber(send: any, value: string): void {
        send.q = value;
        send.page = 0;
    }

    /** Reviews what the ticked subscribers get (nothing is sent yet), then sends it: one click for the user. */
    async confirmSend(): Promise<void> {
        const d = this.dialog;
        const send = d.send;
        if (send.busy) return;
        send.busy = true;
        try {
            const ids = [...send.chosen];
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
        return (this.view.lists || []).find((item: any) => item.familyId === this.s.familyId) || { name: "" };
    }

    async selectSynthesisList(familyId: number): Promise<void> {
        Object.assign(this.s, { familyId, versions: [], after: null, before: null, summary: null, group: null, page: null, detail: null,
            offset: 0, change: "CHANGES", q: "", error: null });
        await this.loadSynthesisVersions();
    }

    synBack(): void {
        this.s.familyId = null;
    }

    async loadSynthesisVersions(): Promise<void> {
        const s = this.s;
        s.versions = await this.api.get("/api/data-versions?familyId=" + s.familyId);
        s.after = s.versions[0] ? s.versions[0].id : null;
        s.before = s.versions[1] ? s.versions[1].id : null;
        await this.loadSynthesisSummary();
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
