import { Routes } from "@angular/router";
import { Approvals } from "./pages/approvals";
import { Dashboard } from "./pages/dashboard";
import { Export } from "./pages/export";
import { History } from "./pages/history";
import { SubscriberNew } from "./pages/subscriber-new";
import { Subscribers } from "./pages/subscribers";
import { Templates } from "./pages/templates";

/** The screens, at the same addresses as before (#/dashboard, #/templates...). An unknown address shows the dashboard. */
export const routes: Routes = [
    { path: "", pathMatch: "full", redirectTo: "dashboard" },
    { path: "dashboard", component: Dashboard },
    { path: "templates", component: Templates },
    { path: "approvals", component: Approvals },
    { path: "export", component: Export },
    { path: "history", component: History },
    { path: "subscribers", component: Subscribers },
    { path: "subscribers/new", component: SubscriberNew },
    { path: "**", component: Dashboard }
];
