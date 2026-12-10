import { ActivatedRouteSnapshot, BaseRouteReuseStrategy } from "@angular/router";

/** Every visit to a screen loads it afresh, even when it is the screen already open (as following a link did before). */
export class FreshScreens extends BaseRouteReuseStrategy {
    override shouldReuseRoute(future: ActivatedRouteSnapshot, current: ActivatedRouteSnapshot): boolean {
        return false;
    }
}
