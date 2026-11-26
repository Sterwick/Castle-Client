#!/usr/bin/env node
"use strict";

// Static server for the deployed Wasm-GC client, with a readiness check that
// explains what is missing instead of letting a directory-less server die.
//
//   node wasm-toolchain/serve-web.js            # serve on http://127.0.0.1:8000/
//   node wasm-toolchain/serve-web.js --status   # print build state, do not serve
//
// Env: PORT (default 8000), HOST (default 127.0.0.1; use 0.0.0.0 for LAN).

const fs = require("node:fs");
const http = require("node:http");
const path = require("node:path");

const repo = path.resolve(__dirname, "..");
const webDir = path.join(repo, "target_teavm_wasm_gc", "build", "web");
const genDir = path.join(repo, "target_teavm_wasm_gc", "build", "generated", "teavm", "wasm-gc");
const meshGenDir = path.join(repo, "target_teavm_wasm_gc_mesh", "build", "generated", "teavm", "wasm-gc");
const serverGenDir = path.join(repo, "target_teavm_wasm_gc_server", "build", "generated", "teavm", "wasm-gc");
const lockFile = path.join(repo, "wasm-toolchain", "generated", "standalone-link-cache", "operation.lock");
const statusOnly = process.argv.includes("--status");
const PORT = Number(process.env.PORT || 8000);
const HOST = process.env.HOST || "127.0.0.1";

// name -> [human label, command that produces it]
const sourceArtifacts = [
  ["classes.wasm", "client image", "npm run link:client"],
  ["classes.wasm-runtime.js", "client runtime", "npm run link:client"],
  ["mesh-worker.wasm", "mesh worker", "npm run link:mesh"],
  ["server-worker.wasm", "server worker", "npm run link:server"],
];

const deployedArtifacts = [
  ["index.html", "page shell", "npm run deploy:web"],
  ["worker-bootstrap.js", "worker bootstrap", "npm run deploy:web"],
  ["classes.wasm", "client image", "npm run link:client"],
  ["classes.wasm-runtime.js", "client runtime", "npm run link:client"],
  ["mesh-worker.wasm", "mesh worker", "npm run link:mesh"],
  ["server-worker.wasm", "server worker", "npm run link:server"],
  ["assets.epk", "assets", "npm run make:epks"],
  ["sounds.epk", "sounds", "npm run make:epks"],
];

function present(file) {
  try {
    // existsSync follows symlinks, which is what we want: deploy symlinks the
    // generated images, so a broken link must count as missing.
    return fs.existsSync(file) && fs.statSync(file).size > 0;
  } catch {
    return false;
  }
}

function size(file) {
  try {
    return fs.statSync(file).size;
  } catch {
    return 0;
  }
}

function runningLink() {
  try {
    const owner = JSON.parse(fs.readFileSync(lockFile, "utf8"));
    if (!owner || !Number.isInteger(owner.pid)) return null;
    try {
      process.kill(owner.pid, 0);
      return { pid: owner.pid, alive: true };
    } catch {
      return { pid: owner.pid, alive: false };
    }
  } catch {
    return null;
  }
}

function report() {
  const link = runningLink();
  console.log(`[serve-web] folder: ${webDir}`);
  console.log("[serve-web] linked images:");
  for (const [name, label, command] of sourceArtifacts) {
    const dir = name === "mesh-worker.wasm" ? meshGenDir
      : name === "server-worker.wasm" ? serverGenDir : genDir;
    const file = path.join(dir, name);
    console.log(`  ${present(file) ? "ok     " : "MISSING"}  ${label.padEnd(14)} ${file}`);
  }
  console.log("[serve-web] deployed site:");
  for (const [name, label] of deployedArtifacts) {
    const file = path.join(webDir, name);
    const ok = present(file);
    console.log(`  ${ok ? "ok     " : "MISSING"}  ${label.padEnd(14)} ${file}${ok ? ` (${size(file).toLocaleString()} bytes)` : ""}`);
  }
  if (link) {
    console.log(`[serve-web] link cache lock: PID ${link.pid} ${link.alive ? "is still running" : "is dead (stale lock)"}`);
  }

  const missingDeployed = deployedArtifacts
    .filter(([name]) => !present(path.join(webDir, name)))
    .map(([name]) => name);
  if (!missingDeployed.length) return { ready: true, missingDeployed };

  console.log("[serve-web] not ready to serve. missing in the deployed folder: " + missingDeployed.join(", "));
  const missingSources = sourceArtifacts
    .filter(([name]) => {
      const dir = name === "mesh-worker.wasm" ? meshGenDir
        : name === "server-worker.wasm" ? serverGenDir : genDir;
      return !present(path.join(dir, name));
    })
    .map(([name]) => name);
  if (missingSources.length) {
    console.log("[serve-web] links that have not finished: " + missingSources.join(", "));
    if (link && link.alive) {
      console.log(`[serve-web] a linker is running right now (PID ${link.pid}); wait for it, then run the next step.`);
    } else {
      console.log("[serve-web] no linker is running. Start with: npm run link:client");
    }
  } else {
    console.log("[serve-web] all linked images exist, so just run: npm run deploy:web");
  }
  return { ready: false, missingDeployed };
}

const state = report();
// A fast link only rebuilds the Wasm image. The page shell is copied by
// deploy:web:fast; if that step was skipped, the browser gets yesterday's mod
// list even though classes.wasm is new.
try {
  const sourceShell = path.join(repo, "target_teavm_wasm_gc", "src", "web", "index.html");
  const builtShell = path.join(webDir, "index.html");
  if (fs.existsSync(sourceShell) && fs.existsSync(builtShell)
      && fs.statSync(sourceShell).mtimeMs > fs.statSync(builtShell).mtimeMs + 1000) {
    console.warn("[serve-web] WARNING: the deployed page shell is older than target_teavm_wasm_gc/src/web/index.html.");
    console.warn("[serve-web]          Run `npm run deploy:web:fast` (or deploy:web) before testing menu changes.");
  }
} catch {
  // The readiness report above already covers missing files.
}
if (statusOnly) process.exit(state.ready ? 0 : 1);
if (!state.ready) {
  console.error("[serve-web] ERROR: refusing to start a server with a broken site (the browser would 404).");
  process.exit(1);
}

const MIME = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".mjs": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".wasm": "application/wasm",
  ".epk": "application/octet-stream",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".svg": "image/svg+xml",
  ".ico": "image/x-icon",
  ".txt": "text/plain; charset=utf-8",
  ".zip": "application/zip",
};

function resolveRequest(urlPath) {
  let decoded;
  try {
    decoded = decodeURIComponent(urlPath.split("?")[0]);
  } catch {
    return null;
  }
  if (decoded.includes("\0")) return null;
  const target = path.resolve(webDir, "." + decoded);
  if (target !== webDir && !target.startsWith(webDir + path.sep)) return null;
  let file = target;
  try {
    if (fs.statSync(file).isDirectory()) file = path.join(file, "index.html");
  } catch {
    return null;
  }
  return file;
}

const server = http.createServer((req, res) => {
  const file = resolveRequest(req.url || "/");
  if (!file || !fs.existsSync(file)) {
    res.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" });
    res.end("404 not found\n");
    return;
  }
  // Precompressed siblings (precompress-web.sh) are optional; use them only
  // when the client actually advertises support.
  const accept = req.headers["accept-encoding"] || "";
  let served = file;
  if (/\bbr\b/.test(accept) && fs.existsSync(`${file}.br`)) served = `${file}.br`;
  else if (/\bgzip\b/.test(accept) && fs.existsSync(`${file}.gz`)) served = `${file}.gz`;
  let body;
  try {
    body = fs.readFileSync(served);
  } catch {
    res.writeHead(500, { "Content-Type": "text/plain; charset=utf-8" });
    res.end("500 cannot read file\n");
    return;
  }
  const base = served.replace(/\.(br|gz)$/, "");
  const headers = {
    "Content-Type": MIME[path.extname(base).toLowerCase()] || "application/octet-stream",
    "Content-Length": body.length,
    "Cache-Control": path.basename(base) === "index.html" ? "no-cache" : "public, max-age=60",
  };
  if (served.endsWith(".br")) headers["Content-Encoding"] = "br";
  if (served.endsWith(".gz")) headers["Content-Encoding"] = "gzip";
  res.writeHead(200, headers);
  if (req.method === "HEAD") res.end();
  else res.end(body);
});

server.on("error", (error) => {
  if (error.code === "EADDRINUSE") {
    console.error(`[serve-web] ERROR: port ${PORT} is already in use.`);
    console.error(`[serve-web] Stop the other process (lsof -nP -iTCP:${PORT} -sTCP:LISTEN) or run with PORT=8001 npm run serve:web`);
  } else {
    console.error(`[serve-web] ERROR: ${error.message}`);
  }
  process.exit(1);
});

server.listen(PORT, HOST, () => {
  console.log(`[serve-web] serving ${webDir}`);
  console.log(`[serve-web] open http://${HOST === "0.0.0.0" ? "localhost" : HOST}:${PORT}/  (Ctrl+C to stop)`);
});
