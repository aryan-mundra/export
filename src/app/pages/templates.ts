import { ChangeDetectionStrategy, Component, ElementRef, HostListener, OnInit, TemplateRef, ViewChild, ViewEncapsulation, inject } from "@angular/core";
import { NgTemplateOutlet } from "@angular/common";
import { Screen } from "./screen";
import { Family, HistoryEvent, historyEvents, statusPill, templateFamilies } from "./lists";
import { Badges } from "../core/badges";
import { Draft, DraftField } from "../core/state";

interface FilterEdit {
    index: number; selected: Set<string>; values: string[]; truncated: boolean; q: string; loading: boolean; error: string | null; seq?: number;
    top: number; left: number;
}

function tableKey(table: unknown): string {
    return table ? String(table).toLowerCase() : "";
}

function fieldKey(table: unknown, column: unknown): string {
    return tableKey(table) + "." + String(column).toLowerCase();
}

/**
 * Create a List: columns picked from the table groups, then a preview per group with Excel-like filters on the column
 * headers; saving sends a new version for approval.
 */
@Component({
    selector: "app-templates",
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [NgTemplateOutlet],
    templateUrl: "./templates.html",
    encapsulation: ViewEncapsulation.None,
    preserveWhitespaces: true,
    host: { style: "display: contents" }
})
export class Templates extends Screen implements OnInit {
    @ViewChild("filterMenu") filterMenu!: TemplateRef<unknown>;
    private readonly badges = inject(Badges);
    private readonly host = inject(ElementRef);
    sources: any[] = [];
    sourcesError: string | null = null;
    filterEdit: FilterEdit | null = null;
    private searchTimer: ReturnType<typeof setTimeout> | undefined;
    readonly statusPill = statusPill;

    ngOnInit(): void {
        // The table filter starts empty on each visit, as the field did.
        this.state.tableFilter = "";
        this.open();
    }

    protected async refresh(): Promise<void> {
        const [templates, sources] = await Promise.all([
            this.api.get("/api/format-templates"),
            this.api.get("/api/format-templates/tables").catch(error => ({ error }))
        ]);
        this.state.templates = templates;
        this.sources = sources.error ? [] : sources;
        this.sourcesError = sources.error ? sources.error.message : null;
        if (!this.state.templateDraft) this.state.templateDraft = this.draftFromActive();
        if (this.state.activeTable === null || !this.sources.some(source => tableKey(source.table) === this.state.activeTable)) {
            this.state.activeTable = this.sources[0] ? tableKey(this.sources[0].table) : null;
        }
        this.badges.update(this.state.templates);
    }

    protected override afterLoad(): void {
        if (this.onPreview) this.loadGroupPreview();
    }

    protected override pollDelay(): number {
        return 15000;
    }

    protected override async pollOnce(): Promise<void> {
        try {
            const templates = await this.api.get<any[]>("/api/format-templates");
            const before = this.state.templates.map(item => item.id + ":" + item.status + ":" + item.active).join();
            const after = templates.map(item => item.id + ":" + item.status + ":" + item.active).join();
            if (before !== after) {
                this.state.templates = templates;
                this.badges.update(templates);
            }
        } catch {
            /* keep the current screen if a refresh fails */
        }
    }

    override ngOnDestroy(): void {
        super.ngOnDestroy();
        clearTimeout(this.searchTimer);
    }

    /* ---------- The list being built ---------- */

    get draft(): Draft {
        return this.state.templateDraft!;
    }

    get families(): Family[] {
        return templateFamilies(this.state.templates);
    }

    get current(): Family | undefined {
        return this.families.find(family => String(family.id) === String(this.draft.familyId));
    }

    get onPreview(): boolean {
        return this.state.templateStep === "data" && this.draft.fields.length > 0;
    }

    draftFromActive(familyId: any = null): Draft {
        const family = familyId ? templateFamilies(this.state.templates).find(item => String(item.id) === String(familyId)) : null;
        if (!family) return { familyId: null, name: "", fields: [] };
        return {
            familyId: family.id,
            name: family.name,
            fields: family.latest.fields.map((field: any) => ({ sourceTable: field.sourceTable, sourceColumn: field.sourceColumn, headerName: field.headerName, filterValues: [...(field.filterValues || [])] }))
        };
    }

    pickList(value: string): void {
        this.state.templateDraft = this.draftFromActive(value || null);
        this.state.templateStep = "columns";
    }

    sourceOf(table: unknown): any {
        return this.sources.find(source => tableKey(source.table) === tableKey(table));
    }

    groupOfField(field: DraftField): string | null {
        const source = this.sourceOf(field.sourceTable);
        return source ? source.group : null;
    }

    /** The group's common key: always on the list while the group is used, and cannot be removed. */
    isGroupKey(field: { sourceTable: string; sourceColumn: string }): boolean {
        const source = this.sourceOf(field.sourceTable);
        return !!(source && source.root && String(field.sourceColumn).toLowerCase() === String(source.groupKey).toLowerCase());
    }

    groupUsed(group: string): boolean {
        return this.draft.fields.some(field => this.groupOfField(field) === group);
    }

    private ensureGroupKey(group: string): void {
        const root = this.sources.find(source => source.group === group && source.root);
        if (!root) return;
        const fields = this.draft.fields;
        if (fields.some(field => fieldKey(field.sourceTable, field.sourceColumn) === fieldKey(root.table, root.groupKey))) return;
        const key = { sourceTable: root.table, sourceColumn: root.groupKey, headerName: root.groupKey };
        const at = fields.findIndex(field => this.groupOfField(field) === group);
        if (at < 0) fields.push(key); else fields.splice(at, 0, key);
    }

    private dropGroupKeyIfAlone(group: string): void {
        const fields = this.draft.fields;
        if (fields.some(field => this.groupOfField(field) === group && !this.isGroupKey(field))) return;
        const at = fields.findIndex(field => this.groupOfField(field) === group && this.isGroupKey(field));
        if (at >= 0) fields.splice(at, 1);
    }

    groupsOf(): Set<string> {
        return new Set(this.draft.fields.map(field => this.groupOfField(field)).filter(Boolean) as string[]);
    }

    builderSummary(): string {
        const groups = this.groupsOf();
        return this.num(this.draft.fields.length) + " column" + (this.draft.fields.length === 1 ? "" : "s") + " · " + (groups.size ? [...groups].join(", ") : "no group yet");
    }

    /* ---------- Table picker ---------- */

    get picked(): Set<string> {
        return new Set(this.draft.fields.map(field => fieldKey(field.sourceTable, field.sourceColumn)));
    }

    get groups(): { name: string; tables: any[]; root: any }[] {
        const groups: { name: string; tables: any[]; root: any }[] = [];
        this.sources.forEach(source => {
            let group = groups.find(item => item.name === source.group);
            if (!group) groups.push(group = { name: source.group, tables: [], root: null });
            group.tables.push(source);
        });
        groups.forEach(group => group.root = group.tables.find(source => source.root));
        return groups;
    }

    get active(): any {
        return this.sources.find(source => tableKey(source.table) === this.state.activeTable);
    }

    tableKey = tableKey;

    pickedCount(source: any, picked: Set<string>): number {
        return source.columns.filter((column: any) => picked.has(fieldKey(source.table, column.name))).length;
    }

    allPicked(active: any, picked: Set<string>): boolean {
        return active.columns.every((column: any) => picked.has(fieldKey(active.table, column.name)));
    }

    isPicked(active: any, column: any, picked: Set<string>): boolean {
        return picked.has(fieldKey(active.table, column.name));
    }

    locked(active: any, column: any): boolean {
        return active.root && String(column.name).toLowerCase() === String(active.groupKey).toLowerCase() && this.groupUsed(active.group);
    }

    tableHidden(group: string, source: any): boolean {
        const needle = String(this.state.tableFilter || "").trim().toLowerCase();
        return needle !== "" && !(group + " " + source.table).toLowerCase().includes(needle);
    }

    onTableFilter(value: string): void {
        this.state.tableFilter = value;
    }

    onTableFilterKey(event: KeyboardEvent): void {
        if (event.key === "Enter") event.preventDefault();
    }

    /** A different table opens: its columns start at the top. */
    pickTable(key: string): void {
        this.state.activeTable = key;
        setTimeout(() => {
            const columns = this.host.nativeElement.ownerDocument.querySelector(".column-list");
            if (columns) columns.scrollTop = 0;
        });
    }

    toggleColumn(column: string, on: boolean): void {
        const source = this.active;
        if (!source) return;
        const fields = this.draft.fields;
        const index = fields.findIndex(field => fieldKey(field.sourceTable, field.sourceColumn) === fieldKey(source.table, column));
        if (!on && this.isGroupKey({ sourceTable: source.table, sourceColumn: column })
            && fields.some(field => this.groupOfField(field) === source.group && !this.isGroupKey(field))) {
            return; // the key stays while the group has other columns
        }
        if (on && index < 0) {
            fields.push({ sourceTable: source.table, sourceColumn: column, headerName: column });
            this.ensureGroupKey(source.group);
        } else if (!on && index >= 0) {
            fields.splice(index, 1);
            this.dropGroupKeyIfAlone(source.group);
        }
    }

    onColumnBox(event: Event, column: string): void {
        const box = event.target as HTMLInputElement;
        this.toggleColumn(column, box.checked);
        box.checked = this.picked.has(fieldKey(this.active.table, column));
    }

    pickAll(all: boolean): void {
        const source = this.active;
        if (source) source.columns.forEach((column: any) => this.toggleColumn(column.name, all));
    }

    /* ---------- Export columns ---------- */

    onHeader(field: DraftField, value: string): void {
        field.headerName = value;
    }

    resetHeader(field: DraftField): void {
        field.headerName = field.sourceColumn;
    }

    move(index: number, stepBy: number): void {
        const fields = this.draft.fields;
        const to = index + stepBy;
        if (to >= 0 && to < fields.length) [fields[index], fields[to]] = [fields[to], fields[index]];
    }

    removeField(index: number): void {
        const [removed] = this.draft.fields.splice(index, 1);
        if (removed && this.groupOfField(removed)) this.dropGroupKeyIfAlone(this.groupOfField(removed)!);
    }

    filterSummary(field: DraftField): string {
        const values = field.filterValues || [];
        return values.slice(0, 6).join(", ") + (values.length > 6 ? " … +" + (values.length - 6) : "");
    }

    /* ---------- Steps and previews ---------- */

    step(name: string): void {
        if (name === "data" && !this.draft.fields.length) return;
        this.state.templateStep = name;
        if (name === "data") this.loadGroupPreview();
    }

    private draftFields(): DraftField[] {
        return this.draft.fields.map(field => ({
            sourceTable: field.sourceTable,
            sourceColumn: field.sourceColumn,
            headerName: (field.headerName || "").trim() || field.sourceColumn,
            filterValues: field.filterValues || []
        }));
    }

    async loadGroupPreview(): Promise<void> {
        const draft = this.state.templateDraft;
        if (!draft || !draft.fields.length) return;
        const seq = (this.state.groupPreview && this.state.groupPreview.seq || 0) + 1;
        this.state.groupPreview = { seq, loading: true, groups: this.state.groupPreview ? this.state.groupPreview.groups : [] };
        try {
            const groups = await this.api.post("/api/format-templates/preview", { fields: this.draftFields(), limit: 20 });
            if (seq !== this.state.groupPreview.seq) return;
            this.state.groupPreview = { seq, loading: false, groups };
        } catch (error) {
            if (seq !== this.state.groupPreview.seq) return;
            this.state.groupPreview = { seq, loading: false, groups: [], error: (error as Error).message };
        }
    }

    get preview(): any {
        return this.state.groupPreview;
    }

    draftIndexOf(table: string, column: string): number {
        return this.draft.fields.findIndex(field => tableKey(field.sourceTable) === tableKey(table)
            && String(field.sourceColumn).toLowerCase() === String(column).toLowerCase());
    }

    filterCount(at: number): number {
        return at < 0 ? 0 : (this.draft.fields[at].filterValues || []).length;
    }

    arrowTitle(at: number): string {
        const on = this.filterCount(at);
        return on ? "Filtered: " + this.draft.fields[at].filterValues!.join(", ") : "Filter this column";
    }

    columnTitle(column: any): string {
        return column.table + "." + column.column + (column.root ? "" : " (related table: every value of the record)");
    }

    get activeFilters(): { field: DraftField; index: number }[] {
        return this.draft.fields.map((field, index) => ({ field, index })).filter(item => (item.field.filterValues || []).length);
    }

    chipText(field: DraftField): string {
        const values = field.filterValues || [];
        return values.slice(0, 4).join(", ") + (values.length > 4 ? " +" + (values.length - 4) : "");
    }

    removeFilter(index: number | "all"): void {
        if (index === "all") this.draft.fields.forEach(field => { field.filterValues = []; });
        else this.draft.fields[index].filterValues = [];
        this.loadGroupPreview();
    }

    /* ---------- The filter list of a column, like the arrow of an Excel table ---------- */

    toggleFilterMenu(index: number, anchor: HTMLElement): void {
        const wasOpen = this.filterEdit && this.filterEdit.index === index;
        if (wasOpen) this.closeFilterMenu(); else this.openFilterMenu(index, anchor);
    }

    closeFilterMenu(): void {
        this.filterEdit = null;
        this.layers.overlay.set(null);
        clearTimeout(this.searchTimer);
    }

    async openFilterMenu(index: number, anchor: HTMLElement): Promise<void> {
        const field = this.draft.fields[index];
        if (!field) return;
        this.closeFilterMenu();
        const box = anchor.getBoundingClientRect();
        const edit: FilterEdit = {
            index, selected: new Set(field.filterValues || []), values: [], truncated: false, q: "", loading: true, error: null,
            top: Math.min(box.bottom + 4, window.innerHeight - 40), left: Math.max(8, Math.min(box.left, window.innerWidth - 280))
        };
        this.filterEdit = edit;
        this.layers.overlay.set(this.filterMenu);
        setTimeout(() => (document.querySelector("#filter-menu [data-filter-search]") as HTMLElement | null)?.focus());
        await this.loadFilterValues("");
    }

    get filterField(): DraftField | null {
        return this.filterEdit ? this.draft.fields[this.filterEdit.index] : null;
    }

    onFilterSearch(value: string): void {
        clearTimeout(this.searchTimer);
        this.searchTimer = setTimeout(() => this.loadFilterValues(value), 250);
    }

    async loadFilterValues(q: string): Promise<void> {
        const edit = this.filterEdit;
        if (!edit) return;
        const field = this.draft.fields[edit.index];
        edit.q = q;
        edit.loading = true;
        const seq = (edit.seq || 0) + 1;
        edit.seq = seq;
        try {
            const result = await this.api.get<any>(`/api/format-templates/column-values?table=${encodeURIComponent(field.sourceTable)}&column=${encodeURIComponent(field.sourceColumn)}&q=${encodeURIComponent(q)}`);
            if (this.filterEdit !== edit || seq !== edit.seq) return;
            edit.values = result.values;
            edit.truncated = result.truncated;
            edit.error = null;
        } catch (error) {
            if (this.filterEdit !== edit || seq !== edit.seq) return;
            edit.error = (error as Error).message;
        }
        edit.loading = false;
    }

    /** The ticked values stay on the list even when a search hides them. */
    shownValues(edit: FilterEdit): string[] {
        return [...new Set([...edit.selected, ...edit.values])].sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));
    }

    filterCountText(edit: FilterEdit): string {
        return this.num(edit.selected.size) + " ticked" + (edit.truncated ? " · more values exist: search to find them" : "");
    }

    tickValue(edit: FilterEdit, value: string, on: boolean): void {
        if (on) edit.selected.add(value); else edit.selected.delete(value);
    }

    selectAllShown(edit: FilterEdit): void {
        edit.values.forEach(value => edit.selected.add(value));
    }

    applyFilter(edit: FilterEdit): void {
        this.draft.fields[edit.index].filterValues = [...edit.selected];
        this.closeFilterMenu();
        this.loadGroupPreview();
    }

    /** A click anywhere else closes the list without applying, like Excel. */
    @HostListener("document:click", ["$event"])
    onDocumentClick(event: MouseEvent): void {
        const target = event.target as Element;
        if (!this.filterEdit || !target.closest) return;
        if (target.closest("#filter-menu") || target.closest("[data-th-filter]") || target.closest("[data-filter-remove]")) return;
        this.closeFilterMenu();
    }

    @HostListener("document:keydown", ["$event"])
    onKey(event: KeyboardEvent): void {
        if (event.key === "Escape" && this.filterEdit) this.closeFilterMenu();
    }

    /* ---------- Saved lists ---------- */

    /** "city: Mumbai, Delhi · country: FR" for a list version, or "" when it has no filter. */
    filtersText(template: any): string {
        return template.fields.filter((field: any) => (field.filterValues || []).length)
            .map((field: any) => field.headerName + ": " + field.filterValues.join(", ")).join(" · ");
    }

    headersText(template: any): string {
        return template.fields.map((field: any) => field.headerName).join(", ");
    }

    xmlHref(template: any): string {
        return this.api.href(`/api/format-templates/${template.id}/xml`);
    }

    history(familyId: any): HistoryEvent[] {
        return historyEvents(this.state.templates, familyId);
    }

    async save(event: Event): Promise<void> {
        event.preventDefault();
        const draft = this.draft;
        const clash = !draft.familyId && this.families.find(family => family.name.toLowerCase() === (draft.name || "").trim().toLowerCase());
        if (clash) {
            this.toast.show(`A list named "${clash.name}" already exists. Pick it in the list menu to save a new version of it.`, "error");
            return;
        }
        try {
            const saved = await this.api.post<any>("/api/format-templates", { name: draft.name, fields: this.draftFields() });
            this.toast.show(saved.name + " version " + saved.versionNumber + " is pending for approval", "success");
            await this.refresh();
            // Stay on the list just saved, so its next version can be edited straight away.
            this.state.templateDraft = this.draftFromActive(saved.familyId);
            if (this.state.templateStep === "data") this.loadGroupPreview();
        } catch (error) {
            this.toast.show((error as Error).message, "error");
        }
    }
}
