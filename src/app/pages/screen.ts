import { Directive, OnDestroy, inject } from "@angular/core";
import { Api } from "../core/api";
import { AppState } from "../core/state";
import { Frame } from "../core/frame";
import { Layers } from "../core/layers";
import { Poll } from "../core/poll";
import { Session } from "../core/session";
import { Toast } from "../core/toast";
import { label, num, plural, when } from "../core/format";

/**
 * What every screen does, as the page did on each visit: show "Loading…", load its data, draw it with the entrance
 * animation, then refresh now and then. A screen that fails to load shows the reason instead.
 */
@Directive()
export abstract class Screen implements OnDestroy {
    protected readonly api = inject(Api);
    protected readonly state = inject(AppState);
    protected readonly session = inject(Session);
    protected readonly toast = inject(Toast);
    protected readonly layers = inject(Layers);
    protected readonly poll = inject(Poll);
    private readonly frame = inject(Frame);

    loaded = false;
    error: string | null = null;

    readonly num = num;
    readonly when = when;
    readonly label = label;
    readonly plural = plural;

    /** Loads the screen's data. */
    protected abstract refresh(): Promise<void>;

    /** How long until the next refresh (0: none). */
    protected pollDelay(): number {
        return 0;
    }

    /** The refresh itself. */
    protected async pollOnce(): Promise<void> {
    }

    /** Called after the first draw (the Export page then loads its lists). */
    protected afterLoad(): void {
    }

    protected async open(): Promise<void> {
        this.frame.begin();
        try {
            await this.refresh();
            this.loaded = true;
            setTimeout(() => {
                this.frame.ready();
                this.afterLoad();
            });
            this.schedulePoll();
        } catch (error) {
            this.error = (error as Error).message;
        }
    }

    protected schedulePoll(): void {
        if (!this.session.user()) return;
        this.poll.schedule(() => this.pollDelay(), () => this.pollOnce());
    }

    ngOnDestroy(): void {
        this.poll.stop();
        this.layers.closeModal();
        this.layers.overlay.set(null);
    }

    badgeClass(status: string): string {
        return "badge badge-" + status;
    }
}
