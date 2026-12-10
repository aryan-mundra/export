import { Injectable } from "@angular/core";

/** The page area: its entrance animation, replayed each time a screen has loaded, as before. */
@Injectable({ providedIn: "root" })
export class Frame {
    /** The page is about to load: stop the animation (and scroll nothing). */
    begin(): void {
        document.getElementById("main")?.classList.remove("is-entering");
    }

    /** The screen has been drawn: play the entrance animation once. */
    ready(): void {
        const main = document.getElementById("main");
        if (!main) return;
        main.classList.remove("is-entering");
        void main.offsetWidth;
        main.classList.add("is-entering");
    }
}
