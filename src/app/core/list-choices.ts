import { Api } from "./api";

/**
 * The lists a menu offers: the first matches of what was typed in its "Find a list" box (at most 50, read from the
 * server), plus the list already chosen, so the menu works with thousands of lists.
 */
export class ListChoices {
    lists: any[] = [];
    total = 0;
    q = "";
    private timer: ReturnType<typeof setTimeout> | undefined;

    /** @param keep the list already chosen (shown even when it does not match the search), or null */
    constructor(private readonly api: Api, private readonly keep: () => { id: any; name: string } | null = () => null) {
    }

    async load(): Promise<void> {
        const page = await this.api.get<any>(`/api/lists?q=${encodeURIComponent(this.q)}&limit=50`);
        const lists: any[] = page.lists;
        const kept = this.keep();
        if (kept && !lists.some(list => String(list.id) === String(kept.id))) {
            lists.unshift({ id: kept.id, name: kept.name, inUse: {}, latest: { status: "APPROVED" } });
        }
        this.lists = lists;
        this.total = page.total;
    }

    /** Typing in the box: reads the matching lists after a short pause. */
    find(value: string): void {
        this.q = value;
        clearTimeout(this.timer);
        this.timer = setTimeout(() => this.load().catch(() => undefined), 250);
    }

    get truncated(): boolean {
        return this.total > this.lists.length;
    }
}
