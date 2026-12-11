import { Injectable, NgZone, inject } from "@angular/core";
import { Loader } from "./loader";

/** Refreshes the open screen now and then: every 2 seconds while a send runs, else every 15 seconds (some screens only). */
@Injectable({ providedIn: "root" })
export class Poll {
    private readonly zone = inject(NgZone);
    private readonly loader = inject(Loader);
    private timer: ReturnType<typeof setTimeout> | undefined;

    /** Calls {@code run} after {@code delay} ms (none when 0), then asks {@code next} for the following delay. */
    schedule(delay: () => number, run: () => Promise<void>): void {
        this.stop();
        const ms = delay();
        if (!ms) return;
        this.timer = setTimeout(() => {
            this.zone.run(async () => {
                await this.loader.quietly(run); // automatic refreshes never show the loading bar
                this.schedule(delay, run);
            });
        }, ms);
    }

    stop(): void {
        clearTimeout(this.timer);
        this.timer = undefined;
    }
}
