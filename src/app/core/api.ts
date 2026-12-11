import { HttpClient, HttpErrorResponse } from "@angular/common/http";
import { Injectable, inject } from "@angular/core";
import { Subject, firstValueFrom } from "rxjs";
import { environment } from "../../environments/environment";
import { Loader } from "./loader";

/**
 * Calls the backend's REST API with the session cookie (withCredentials), as the page did with fetch: JSON in and
 * out, the server's message as the error text, and a 401 on any call but sign-in signs the user out.
 */
@Injectable({ providedIn: "root" })
export class Api {
    private readonly http = inject(HttpClient);
    private readonly loader = inject(Loader);
    /** Emits when the session has ended (a 401). */
    readonly signedOut = new Subject<void>();

    get<T = any>(url: string): Promise<T> {
        return this.request<T>("GET", url);
    }

    post<T = any>(url: string, body?: unknown): Promise<T> {
        return this.request<T>("POST", url, body);
    }

    put<T = any>(url: string, body?: unknown): Promise<T> {
        return this.request<T>("PUT", url, body);
    }

    delete<T = any>(url: string): Promise<T> {
        return this.request<T>("DELETE", url);
    }

    /** A link to an API file (download), on the backend's origin. */
    href(url: string): string {
        return environment.apiBase + url;
    }

    private async request<T>(method: string, url: string, body?: unknown): Promise<T> {
        const counted = this.loader.start();
        try {
            const text = await firstValueFrom(this.http.request(method, environment.apiBase + url, {
                body: body === undefined ? undefined : body,
                responseType: "text",
                withCredentials: true
            }));
            return parse(text) as T;
        } catch (error) {
            if (!(error instanceof HttpErrorResponse)) throw error;
            if (error.status === 401 && !url.endsWith("/api/auth/login") && !url.endsWith("/api/auth/me")) {
                this.signedOut.next();
            }
            const data = typeof error.error === "string" ? parse(error.error) : error.error;
            throw new Error((data && data.message) || "Request failed");
        } finally {
            this.loader.end(counted);
        }
    }
}

function parse(text: string | null): any {
    if (!text) return null;
    try {
        return JSON.parse(text);
    } catch {
        return { message: text };
    }
}
