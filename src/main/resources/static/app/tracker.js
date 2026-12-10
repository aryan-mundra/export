/*
 * API explorer tracker. This page is a copy of the REGLISS Export frontend. When it runs inside the explorer
 * (../index.html) this script reports to the explorer what the user did (a click, a choice, typing, opening a screen)
 * and every API call the page then makes. Outside the explorer it does nothing. It changes nothing in the page.
 */
(function () {
    "use strict";
    if (window.parent === window) return;
    var seq = 0;
    function send(message) {
        try { window.parent.postMessage(Object.assign({ source: "reg-tracker" }, message), location.origin); } catch (e) { /* ignore */ }
    }

    /* ---- API calls: XMLHttpRequest (Angular's HttpClient) and fetch ---- */
    function path(url) {
        try { var u = new URL(url, location.href); return u.pathname + u.search; } catch (e) { return String(url); }
    }
    function body(value) {
        if (value == null) return null;
        var text = typeof value === "string" ? value : "[binary]";
        return text.length > 4000 ? text.slice(0, 4000) + "…" : text;
    }
    var open = XMLHttpRequest.prototype.open, sendX = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function (method, url) {
        this.__reg = { method: String(method).toUpperCase(), url: path(url) };
        return open.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function (payload) {
        var info = this.__reg;
        if (info && info.url.indexOf("/api/") === 0) {
            var id = ++seq, started = Date.now();
            info.body = body(payload);
            send({ type: "api-start", id: id, method: info.method, url: info.url, body: info.body });
            this.addEventListener("loadend", function () {
                send({ type: "api-end", id: id, status: this.status, ms: Date.now() - started });
            });
        }
        return sendX.apply(this, arguments);
    };
    if (window.fetch) {
        var original = window.fetch;
        window.fetch = function (input, init) {
            var url = path(typeof input === "string" ? input : input.url), method = ((init && init.method) || (input && input.method) || "GET").toUpperCase();
            if (url.indexOf("/api/") !== 0) return original.apply(this, arguments);
            var id = ++seq, started = Date.now();
            send({ type: "api-start", id: id, method: method, url: url, body: init ? body(init.body) : null });
            return original.apply(this, arguments).then(function (response) {
                send({ type: "api-end", id: id, status: response.status, ms: Date.now() - started });
                return response;
            }, function (error) {
                send({ type: "api-end", id: id, status: 0, ms: Date.now() - started });
                throw error;
            });
        };
    }

    /* ---- What the user did ---- */
    function clean(text, max) {
        text = String(text || "").replace(/\s+/g, " ").trim();
        return text.length > (max || 70) ? text.slice(0, max || 70) + "…" : text;
    }
    function nameOf(el) {
        var label = el.getAttribute("aria-label") || el.getAttribute("title") || "";
        var text = clean(el.innerText || el.value || "");
        return clean(text || label || el.getAttribute("placeholder") || el.id || el.tagName.toLowerCase());
    }
    function screen() {
        var h = (location.hash || "#/").replace(/^#\/?/, "");
        return h.split("?")[0] || "dashboard";
    }
    var lastAction = 0;
    function action(kind, label, extra) {
        lastAction = Date.now();
        send(Object.assign({ type: "action", kind: kind, label: label, screen: screen() }, extra || {}));
    }

    document.addEventListener("click", function (event) {
        var target = event.target;
        if (!target || !target.closest) return;
        var el = target.closest("button, a, summary, select, input, label, tr.clickable, [role=tab], [data-modal-close]");
        if (!el) return;
        if (el.tagName === "SELECT" || (el.tagName === "INPUT" && el.type !== "checkbox" && el.type !== "radio" && el.type !== "submit")) return; // the choice / typing is reported when it happens
        if (el.tagName === "LABEL" && el.querySelector("input,select")) return;
        var href = el.getAttribute && el.getAttribute("href");
        var tag = el.tagName === "A" ? "link" : el.tagName === "INPUT" ? (el.type + " box") : el.tagName === "TR" ? "row" : "button";
        var label = nameOf(el);
        if (href && href.indexOf("/api/") === 0) {
            action("click", "Clicked the " + tag + " “" + label + "” (a file download)");
            send({ type: "api-start", id: ++seq, method: "GET", url: path(href), download: true });
            send({ type: "api-end", id: seq, status: 200, ms: 0 });
            return;
        }
        action("click", "Clicked the " + tag + " “" + label + "”");
    }, true);

    document.addEventListener("change", function (event) {
        var el = event.target;
        if (!el || el.tagName !== "SELECT") return;
        var option = el.options[el.selectedIndex];
        action("change", "Chose “" + clean(option ? option.text : el.value) + "” in the menu “" + clean(el.getAttribute("aria-label") || el.name || el.id || "menu") + "”");
    }, true);

    // Typing: reported at the first keystroke (the page's search calls follow within 200 ms), then the label is
    // updated with the text as it grows.
    var typedAt = 0;
    document.addEventListener("input", function (event) {
        var el = event.target;
        if (!el || el.tagName !== "INPUT" || el.type === "checkbox" || el.type === "radio" || el.type === "password") return;
        var label = "Typed “" + clean(el.value, 40) + "” in the field “" + clean(el.getAttribute("aria-label") || el.getAttribute("placeholder") || el.name || "field") + "”";
        if (Date.now() - typedAt < 1500) send({ type: "relabel", label: label });
        else action("input", label);
        typedAt = Date.now();
    }, true);

    document.addEventListener("submit", function () {
        // Pressing Enter in a form: a click on its button was not seen.
        if (Date.now() - lastAction < 400) return;
        action("submit", "Submitted the form");
    }, true);

    window.addEventListener("hashchange", function () {
        if (Date.now() - lastAction < 600) { send({ type: "screen", screen: screen() }); return; }
        action("screen", "Opened the screen “" + screen() + "”");
    });
    window.addEventListener("load", function () { send({ type: "ready", screen: screen() }); });
})();
