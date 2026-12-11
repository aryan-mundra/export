import { Injectable, NgZone, inject, signal } from "@angular/core";

/** How long a wait lasts before the loader shows (ms). */
const SHOW_AFTER = 2000;

/**
 * The loading bar: shown when a call to the server has been running for more than 2 seconds, with a percentage from 0
 * to 100. The server does not say how far it is, so the percentage is an estimate: it climbs quickly at first, then
 * more and more slowly (never past 95%), and jumps to 100% when the last call ends. The screens' automatic refreshes
 * run quietly and never show it.
 */
@Injectable({ providedIn: "root" })
export class Loader {
    private readonly zone = inject(NgZone);
    readonly visible = signal(false);
    readonly percent = signal(0);
    private running = 0;
    private quiet = 0;
    private since = 0;
    private showTimer: ReturnType<typeof setTimeout> | undefined;
    private tick: ReturnType<typeof setInterval> | undefined;
    private hideTimer: ReturnType<typeof setTimeout> | undefined;

    /** A call started; returns whether it counts (call {@link end} with that value when it ends). */
    start(): boolean {
        if (this.quiet > 0) return false;
        if (this.running++ === 0) {
            // A new call while the finished bar is closing: close it now; it shows again only if this call is slow too.
            clearTimeout(this.hideTimer);
            this.visible.set(false);
            this.percent.set(0);
            this.showTimer = setTimeout(() => this.show(), SHOW_AFTER);
        }
        return true;
    }

    end(counted: boolean): void {
        if (!counted || this.running === 0) return;
        if (--this.running > 0) return;
        clearTimeout(this.showTimer);
        if (!this.visible()) return;
        clearInterval(this.tick);
        this.percent.set(100);
        this.hideTimer = setTimeout(() => {
            this.visible.set(false);
            this.percent.set(0);
        }, 400);
    }

    /** Runs {@code work} without the loader: for the screens' automatic refreshes. */
    async quietly<T>(work: () => Promise<T>): Promise<T> {
        this.quiet++;
        try {
            return await work();
        } finally {
            this.quiet--;
        }
    }

    private show(): void {
        clearInterval(this.tick);
        this.since = Date.now();
        this.percent.set(0);
        this.visible.set(true);
        this.tick = setInterval(() => this.zone.run(() => {
            const seconds = (Date.now() - this.since) / 1000;
            // 0% when it shows, about 50% after 7 s, 75% after 16 s, then slower and slower up to 95%.
            this.percent.set(Math.floor(95 * (1 - Math.exp(-seconds / 10))));
        }), 200);
    }
}
