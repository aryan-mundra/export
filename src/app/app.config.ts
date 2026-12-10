import { ApplicationConfig, provideBrowserGlobalErrorListeners, provideZoneChangeDetection } from "@angular/core";
import { provideHttpClient } from "@angular/common/http";
import { RouteReuseStrategy, provideRouter, withHashLocation } from "@angular/router";
import { routes } from "./app.routes";
import { FreshScreens } from "./core/reuse";

export const appConfig: ApplicationConfig = {
    providers: [
        provideBrowserGlobalErrorListeners(),
        provideZoneChangeDetection({ eventCoalescing: true }),
        provideHttpClient(),
        provideRouter(routes, withHashLocation()),
        { provide: RouteReuseStrategy, useClass: FreshScreens }
    ]
};
