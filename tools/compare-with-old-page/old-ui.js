// Serves the old page's static files (unchanged, from the old repository) and passes /api to the new backend,
// so the old and the new front end can be compared on the same data.
const http = require("http"), fs = require("fs"), path = require("path");
const root = process.argv[2], port = Number(process.argv[3] || 4300), api = { host: "localhost", port: Number(process.argv[4] || 8082) };
const types = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".png": "image/png", ".svg": "image/svg+xml" };
http.createServer((req, res) => {
    if (req.url.startsWith("/api/")) {
        const upstream = http.request({ ...api, path: req.url, method: req.method, headers: req.headers }, answer => {
            res.writeHead(answer.statusCode, answer.headers);
            answer.pipe(res);
        });
        upstream.on("error", () => { res.writeHead(502); res.end(); });
        req.pipe(upstream);
        return;
    }
    const file = path.join(root, decodeURIComponent(req.url.split("?")[0]) === "/" ? "index.html" : decodeURIComponent(req.url.split("?")[0]));
    if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); res.end(); return; }
    res.writeHead(200, { "Content-Type": types[path.extname(file)] || "application/octet-stream" });
    fs.createReadStream(file).pipe(res);
}).listen(port, () => console.log("old UI on " + port));
