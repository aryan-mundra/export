/**
 * Where the backend's API is. Empty: the same origin as the page (the development server passes /api to the backend,
 * see proxy.conf.json; in production one web server serves the page and /api). Set it, e.g. to
 * https://export-api.example.com, only when the API is on another origin; the backend must then list this page's origin
 * in export.cors.allowed-origins.
 */
export const environment = {
    apiBase: ""
};
