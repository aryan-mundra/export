import { Routes } from "@angular/router";
import { managersOnly } from "./core/access";
import { Approvals } from "./pages/approvals";
import { Dashboard } from "./pages/dashboard";
import { Export } from "./pages/export";
import { History } from "./pages/history";
import { SubscriberNew } from "./pages/subscriber-new";
import { Subscribers } from "./pages/subscribers";
import { Templates } from "./pages/templates";

/**
 * The screens, at the same addresses as before (#/dashboard, #/templates...). An unknown address shows the dashboard.
 * A List Owner only reviews, so every screen but Approvals is closed to them (managersOnly): they are sent to Approvals.
 */
export const routes: Routes = [
    { path: "", pathMatch: "full", redirectTo: "dashboard" },
    { path: "dashboard", component: Dashboard, canActivate: [managersOnly] },
    { path: "templates", component: Templates, canActivate: [managersOnly] },
    { path: "approvals", component: Approvals },
    { path: "export", component: Export, canActivate: [managersOnly] },
    { path: "history", component: History, canActivate: [managersOnly] },
    { path: "subscribers", component: Subscribers, canActivate: [managersOnly] },
    { path: "subscribers/new", component: SubscriberNew, canActivate: [managersOnly] },
    { path: "**", component: Dashboard, canActivate: [managersOnly] }
];
