import { inject } from "@angular/core";
import { CanActivateFn, Router } from "@angular/router";
import { Session } from "./session";

/** A List Owner only reviews: every screen but Approvals is for the List Manager, so an owner is sent to Approvals. */
export const managersOnly: CanActivateFn = () => {
    const session = inject(Session);
    return session.isApprover() ? inject(Router).parseUrl("/approvals") : true;
};
