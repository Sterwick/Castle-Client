#!/usr/bin/env node
"use strict";

// Package target_teavm_wasm_gc/build/web into a clean, self-contained folder for
// a static host. The deployed folder stores several assets as symlinks into the
// build tree; a naive drag-and-drop copies the links, not the data. This script
// always starts from an empty destination, copies the real files, and fails if
// the deployed shell or the linked client is older than the sources it came
// from (the usual reason an "updated" upload looks old).

const fs = require("node:fs");
const path = require("node:path");
const crypto = require("node:crypto");

const repo = path.resolve(__dirname, "..");
const buildDir = path.join(repo, "target_teavm_wasm_gc", "build", "web");
const shellDir = path.join(repo, "target_teavm_wasm_gc", "src", "web");
// The release artifact is one uploadable folder. Its name states which linked
// image it came from, so a fast preview can never be mistaken for a release.
const RELEASE_VERSION = "1.14";
const shellSrc = path.join(shellDir, "index.html");
// Only compiled sources belong here. The web shell (index.html, worker-bootstrap.js)
// is copied verbatim by deploy:web and is covered by the deployed-shell check below;
// including it here made every shell edit look like a stale client wasm.
const sourceRoots = [
  path.join(repo, "game", "src"),
  path.join(repo, "platform", "src"),
  path.join(repo, "platform-teavm", "src")
];
const fastImage = path.join(repo, "target_teavm_wasm_gc", "build", "generated", "teavm", "wasm-gc-fast-analysis", "classes.wasm");
const preciseImage = path.join(repo, "target_teavm_wasm_gc", "build", "generated", "teavm", "wasm-gc", "classes.wasm");

const REQUIRED = [
  "index.html",
  "classes.wasm",
  "classes.wasm-runtime.js",
  "worker-bootstrap.js",
  "wispcraft.js",
  "sw.js",
  "favicon.png",
  "assets.epk",
  "sounds.epk",
  "mesh-worker.wasm",
  "server-worker.wasm",
  "shaderpacks/photon_v1.4.zip",
  "shaderpacks/ComplementaryReimagined_r5.10.zip",
  "shaderpacks/MakeUp-UltraFast-9.6a.zip",
  "shaderpacks/Solas-Shader-V3.9.zip"
];

const rawArgs = process.argv.slice(2);
const args = new Set(rawArgs);
const release = args.has("--release");
const force = args.has("--force");

function valueAfter(flag, fallback) {
  const i = rawArgs.indexOf(flag);
  return i >= 0 && i + 1 < rawArgs.length ? rawArgs[i + 1] : fallback;
}

function fail(message) {
  console.error(`\n[pack:web] ERROR: ${message}\n`);
  process.exit(1);
}

// isInside(a, b) is true when a is b or lives under b.
function isInside(candidate, parent) {
  const rel = path.relative(parent, candidate);
  return rel === "" || (!rel.startsWith("..") && !path.isAbsolute(rel));
}

function deployedImageIsFast() {
  try {
    return fs.realpathSync(path.join(buildDir, "classes.wasm")).includes("wasm-gc-fast-analysis");
  } catch {
    return false;
  }
}

const defaultOutput = `dist/${RELEASE_VERSION}-${deployedImageIsFast() ? "fast" : "full"}`;
const outputFlagIndex = rawArgs.indexOf("--output");
const outputArg = outputFlagIndex >= 0
  ? rawArgs[outputFlagIndex + 1]
  : defaultOutput;

// The destination is deleted recursively before packing. An empty value used to
// resolve to the repo root and wipe the whole checkout, so validate before any
// filesystem work. This is intentionally strict: only a real subdirectory can
// be replaced.
if (outputFlagIndex >= 0 && (outputArg === undefined || outputArg.trim() === "")) {
  fail(`--output requires a non-empty destination, e.g. --output dist/${RELEASE_VERSION}-full`);
}

const output = path.resolve(repo, outputArg);

if (isInside(repo, output)) {
  fail(
    `refusing to pack into "${output}": that is the repository root or one of its parents. ` +
    `Pass a dedicated folder such as --output dist/${RELEASE_VERSION}-full.`
  );
}
if (isInside(output, buildDir) || isInside(buildDir, output)) {
  fail(`refusing to pack into "${output}": it overlaps the build output at "${buildDir}".`);
}
if (isInside(output, path.join(repo, ".git")) || isInside(path.join(repo, ".git"), output)) {
  fail(`refusing to pack into "${output}": it overlaps the repository metadata.`);
}

const outputLabel = path.relative(repo, output).startsWith("..")
  ? output
  : path.relative(repo, output).split(path.sep).join("/");

function warn(message) {
  console.warn(`[pack:web] WARNING: ${message}`);
}

function info(message) {
  console.log(`[pack:web] ${message}`);
}

function mtime(file) {
  try {
    return fs.statSync(file).mtimeMs;
  } catch {
    return 0;
  }
}

function human(bytes) {
  return `${(bytes / 1_000_000).toFixed(1)} MB`;
}

function newestSourceMtime() {
  let newest = 0;
  let newestFile = "";
  const stack = sourceRoots.slice();
  while (stack.length) {
    const current = stack.pop();
    let entries;
    try {
      entries = fs.readdirSync(current, { withFileTypes: true });
    } catch {
      continue;
    }
    for (const entry of entries) {
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) {
        stack.push(full);
      } else {
        const time = mtime(full);
        if (time > newest) {
          newest = time;
          newestFile = full;
        }
      }
    }
  }
  return { mtime: newest, file: newestFile };
}

if (!fs.existsSync(buildDir)) {
  fail(`missing ${path.relative(repo, buildDir)}. Run npm run link:client:fast and npm run deploy:web:fast first.`);
}

// ---- 1. every required file must resolve to a real, non-empty file ----
const problems = [];
for (const name of REQUIRED) {
  const file = path.join(buildDir, name);
  let linkTarget = null;
  try {
    if (fs.lstatSync(file).isSymbolicLink()) linkTarget = fs.readlinkSync(file);
  } catch {
    problems.push(`missing ${name}`);
    continue;
  }
  let stat;
  try {
    stat = fs.statSync(file);
  } catch {
    problems.push(`broken link ${name} -> ${linkTarget}`);
    continue;
  }
  if (!stat.isFile()) {
    problems.push(`${name} is not a file`);
  } else if (stat.size === 0) {
    problems.push(`${name} is empty`);
  }
}
if (problems.length) {
  fail(`the deployed folder is incomplete:\n  - ${problems.join("\n  - ")}\nRun npm run deploy:web:fast (or the precise pair) and try again.`);
}

// ---- 2. the deployed shell must be at least as new as the durable shell ----
// Both files are copied verbatim from src/web by deploy:web, so a newer source copy
// means the packaged page predates the current shell.
for (const name of ["index.html", "worker-bootstrap.js"]) {
  const src = path.join(shellDir, name);
  if (!fs.existsSync(src)) continue;
  if (mtime(path.join(buildDir, name)) - mtime(src) < -1000) {
    fail(`target_teavm_wasm_gc/build/web/${name} is older than target_teavm_wasm_gc/src/web/${name}.\n`
      + "       The page in the build folder does not include your latest shell edits.\n"
      + "       Run npm run deploy:web:fast (or npm run deploy:web) first.");
  }
}

// ---- 3. the linked client must be at least as new as the sources ----
const wasmFile = path.join(buildDir, "classes.wasm");
const wasmMtime = mtime(wasmFile);
const newest = newestSourceMtime();
const wasmPath = fs.realpathSync(wasmFile);
const isFast = wasmPath.includes("wasm-gc-fast-analysis");

if (newest.mtime > wasmMtime + 1000) {
  const relativeSource = path.relative(repo, newest.file);
  let hint;
  if (mtime(fastImage) > newest.mtime && mtime(fastImage) > wasmMtime) {
    hint = "The fast-analysis image is newer than that source change.\n"
      + "       Run npm run deploy:web:fast, then npm run pack:web again.";
  } else {
    hint = "Relink the client first:\n"
      + "       npm run link:client:fast     (preview, quick)\n"
      + "       npm run link:client          (precise, for release)\n"
      + "     then npm run deploy:web:fast (or npm run deploy:web).";
  }
  const message = `the client wasm is older than ${relativeSource}.\n`
    + "       This folder would ship stale game code even if index.html looks new.\n"
    + `       ${hint}`;
  if (force) {
    warn(message.replace(/\n\s+/g, " "));
    warn("packing anyway because --force was given");
  } else {
    fail(message);
  }
}

if (isFast && release) {
  fail("the deployed client is the fast-analysis image, which is not a release build.\n"
    + "       Run npm run link:client && npm run deploy:web, then npm run pack:web:release.");
}
if (isFast) {
  warn("the deployed client is the fast-analysis image (larger and slower than the precise build).");
  warn("for a real release use: npm run link:client && npm run deploy:web && npm run pack:web:release");
}

// ---- 4. rebuild the destination from scratch, dereferencing every symlink ----
let copiedFiles = 0;
let copiedBytes = 0;
function copyEntry(from, to) {
  const stat = fs.statSync(from);
  if (stat.isDirectory()) {
    fs.mkdirSync(to, { recursive: true });
    for (const name of fs.readdirSync(from)) {
      if (name === ".DS_Store") continue;
      copyEntry(path.join(from, name), path.join(to, name));
    }
    return;
  }
  if (!stat.isFile()) return;
  fs.mkdirSync(path.dirname(to), { recursive: true });
  fs.copyFileSync(from, to);
  copiedFiles++;
  copiedBytes += stat.size;
}

// The destination is replaced wholesale, so only delete a folder that is empty
// or already looks like a pack output. This keeps a typo in --output from
// erasing an unrelated project directory.
if (!fs.existsSync(buildDir)) {
  fail(`build output is missing: ${buildDir}. Run npm run deploy:web first.`);
}
if (fs.existsSync(output)) {
  const entries = fs.readdirSync(output).filter((name) => name !== ".DS_Store");
  const packMarkers = [".nojekyll", "index.html", "build-info.txt", "classes.wasm"];
  const looksLikePack = entries.length === 0 || packMarkers.some((name) => fs.existsSync(path.join(output, name)));
  if (!looksLikePack) {
    fail(
      `refusing to delete "${output}": it is not empty and does not look like a previous pack output. ` +
      "Delete it yourself or choose a different --output."
    );
  }
  info(`removing previous ${outputLabel}/`);
}
fs.rmSync(output, { recursive: true, force: true });
fs.mkdirSync(output, { recursive: true });
for (const name of fs.readdirSync(buildDir)) {
  if (name === ".DS_Store") continue;
  copyEntry(path.join(buildDir, name), path.join(output, name));
}
fs.writeFileSync(path.join(output, ".nojekyll"), "");

// ---- 5. report ----
const wasmBytes = fs.statSync(wasmFile).size;
const hash = crypto.createHash("sha256");
hash.update(fs.readFileSync(wasmFile));
const digest = hash.digest("hex");

const infoLines = [
  "Castle Client 26.2 - static web folder",
  `packed: ${new Date().toISOString()}`,
  `source: ${path.relative(repo, buildDir).split(path.sep).join("/")}`,
  `client image: ${isFast ? "wasm-gc-fast-analysis (FAST, not for release)" : "wasm-gc (precise)"}`,
  `client image path: ${path.relative(repo, wasmPath).split(path.sep).join("/")}`,
  `classes.wasm: ${wasmBytes} bytes`,
  `classes.wasm sha256: ${digest}`
];
fs.writeFileSync(path.join(output, "build-info.txt"), `${infoLines.join("\n")}\n`);

info(`wrote ${outputLabel}/`);
info(`  files:       ${copiedFiles}`);
info(`  total size:  ${human(copiedBytes)}`);
info(`  client wasm: ${human(wasmBytes)} (${isFast ? "fast-analysis" : "precise"})`);
info(`  sha256:      ${digest.slice(0, 24)}...`);
if (wasmBytes > 100 * 1024 * 1024) {
  warn(`classes.wasm is ${human(wasmBytes)}; GitHub Pages rejects files over 100 MB.`);
} else if (wasmBytes > 25 * 1024 * 1024) {
  info("note: GitHub Pages allows 100 MB per file, but Cloudflare Pages caps files at 25 MB");
}
info(`upload the CONTENTS of ${outputLabel}/ so index.html sits at the host root`);
