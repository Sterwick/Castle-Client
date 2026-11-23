# Build & run Castle Client 26.2

Two ways to ship it:

- **A. Folder build** — fastest to rebuild, served with a local HTTP server.
- **B. Single HTML** — one self-contained file; package it from the folder build.

All commands below run from the repo root:

```sh
cd /Users/elisterbenz/Downloads/CastleClient262
```

## One-time setup

Java 25 and Node are required.

```sh
npm install          # only needed once, installs the Brotli decoder
```

## A. Folder build (recommended)

The links are memory-heavy and output very little while they run. On this
machine the precise client link took about an hour; mesh/server are shorter.
Run them **one at a time** (the default heap is 10 GiB each).

```sh
# 0. Generate the HUD sprites and the static menu background (one-time; both are
#    already committed, so only needed when the source art or colours change).
#    The menu background source photo lives at panorama.png in the repo root;
#    pass a different path after -- to use another photo for one run.
npm run make:hud-sprites
npm run make:menu-background

# 1. Compile the game and pack the Castle assets
./gradlew :game:compileJava :target_lwjgl_desktop:buildAssetsEPK --console=plain --no-daemon
cp target_lwjgl_desktop/build/epk/assets.epk target_teavm/build/web/assets.epk

# 2. Pack the sound effects and create the optional empty music pack.
#    CASTLE_SOUNDS_SOURCES=/path/to/assets/minecraft overrides the defaults.
npm run make:epks

# 3. Link the three Wasm images, one after another
npm run link:client
npm run link:mesh
npm run link:server

# 4. Assemble the website
npm run deploy:web

# 5. Pack the single uploadable folder (assets resolved, .nojekyll included)
npm run pack:web          # -> dist/1.14-full/ for the precise client

# 6. Serve the assembled folder locally
npm run serve:web
```

Open <http://localhost:8000/>.

`npm run serve:web` serves `target_teavm_wasm_gc/build/web`. Leave that terminal
open; press `Ctrl+C` to stop it. It refuses to start on an incomplete build and
prints exactly what is missing. Check the state at any time with:

```sh
npm run status
```

It lists every linked image and every deployed file, and says which link is
still running.

### How to tell a link finished

```sh
ls -l target_teavm_wasm_gc/build/generated/teavm/wasm-gc/classes.wasm
ls -l target_teavm_wasm_gc_mesh/build/generated/teavm/wasm-gc/mesh-worker.wasm
ls -l target_teavm_wasm_gc_server/build/generated/teavm/wasm-gc/server-worker.wasm
```

`deploy:web` also needs
`target_teavm_wasm_gc/build/generated/teavm/wasm-gc/classes.wasm-runtime.js`,
which the client link installs.

### If a link was interrupted

A killed link can leave a stale lock. Clear it and make sure no old linker is
still alive before retrying:

```sh
pgrep -fl StandaloneTeaVMLinker
# kill any stale PIDs it prints, then:
rm -f wasm-toolchain/generated/standalone-link-cache/operation.lock
npm run link:client
```

You do **not** need to redo earlier steps when only a later link was interrupted.

## Fast iteration

Match the change to the cheapest rebuild:

| Change | Command | Time |
| --- | --- | --- |
| Page shell (`target_teavm_wasm_gc/src/web/index.html`): CSS, markup, overlay JS | `npm run deploy:web` | seconds |
| Translations / asset resources (`game/src/main/resources/assets/...`) | `npm run make:hud-sprites` / `npm run make:menu-background` when those sprites changed, `./gradlew :target_lwjgl_desktop:buildAssetsEPK`, copy `assets.epk` into `target_teavm/build/web`, then `npm run deploy:web` | under a minute |
| Menu background photo only | Replace `panorama.png` in the repo root (or pass another path), run `npm run make:menu-background`, then rebuild `assets.epk` as above. Without the EPK rebuild the client shows the dark fallback gradient instead of the photo. | under a minute |
| Java in `game`, `platform`, `platform-teavm` | `npm run link:client`, then `npm run deploy:web` | the full link |
| Mesh worker sources (`target_teavm_wasm_gc_mesh`) | `npm run link:mesh` | minutes |
| Server worker sources (`target_teavm_wasm_gc_server`) | `npm run link:server` | tens of minutes |

The mod menu is deliberately DOM, so most of its visual work needs no Java
relink at all. `deploy:web` reuses the existing Wasm images and only rewrites the
page.

Language strings are served from `assets.epk` (the `build/web/lang` copy is only
a fallback for locale downloads). If a new translation renders as a raw key such
as `options.performanceMode`, the EPK is stale — rebuild it as in the table
above. `deploy:web` bumps the page build id, which cache-busts
`assets.epk?v=<build id>` in the browser.

### Rough visual check without the precise link

`--fast-analysis` switches TeaVM to fast dependency analysis, which also forces
SIMPLE optimization. It is much quicker, but the output is larger and slower and
must not be shipped:

```sh
npm run link:client:fast
npm run deploy:web:fast
```

`deploy:web` (no suffix) switches back to the precise image; the fast link never
overwrites it. Fast and precise links share one operation lock, so they cannot
run at the same time.

### Automated check

With `npm run serve:web` running in another terminal:

```sh
npm run test:smoke
```

Headless Chrome boots the real client, dismisses the first-launch profile and
username screens, checks the title screen (including the Mods button), the mod
overlay (Right Shift, Escape, outside click, centering, search bar, two-column
grid, Fullbright + Totem Counter + Keystrokes + AppleSkin + Minimap +
Armor HUD + Smaller Tools with empty placeholders, each
mod flag including Crystal Optimizer, Anchor Optimizer, Block Outline, Low Fire,
Shulker Tooltips, Schematics and Waypoints, No Fog, Hitbox, Password Hider, Clear Weather and Auto Sprint, the category sidebar (including the moved Combat/Misc/Gui mods), the Block Outline
right-click colour panel, the Schematics upload/layer panel and the
Waypoints key/rename/colour/delete panel, the On/Off toggle,
and that Right Shift stays inert while the game reports a focused text field), then
opens Options and the **Screenshots...** gallery, stores a test capture, checks
that it can be renamed and deleted, and closes the gallery with Escape. It ends on
the multiplayer screen so the top-of-list CastleSMP row is visible. Screenshots
plus `report.json` land in `/tmp/castle-smoke` (`title`, `mod-menu`, `options`,
`screenshots`, `multiplayer`). It takes a couple of minutes because it waits for the Wasm
client to paint.

## B. Single HTML

Build the folder first (section A through `deploy:web`), then package the
already-built artifacts into one file:

```sh
npm run pack:single:castle
```

That writes `castle-client.html` in the repo root. Open it directly:

```sh
open castle-client.html
```

This is fast because it reuses the linked Wasm and the deployed folder. The
packaging step Brotli-compresses `classes.wasm`, so give it a few minutes.

### Full single-file build from scratch

```sh
npm run make:epks
npm run build:single
```

The single HTML embeds `sounds.epk` as base64, so with the full 26.2 effect
pack (about 77 MB) the output grows by roughly 103 MB. Prefer the folder build
for normal deployment; the single file is for offline distribution.

On a 16 GiB machine, if macOS auto-detection is too conservative, force the
minimum supported budget (and close other heavy apps first):

```sh
EAGLER_BUILD_CAP_MIB=10240 npm run build:single
```

This builds the client, mesh, server, assets, compression and packaging in one
go. Expect roughly 30–40 minutes and up to ~10 GiB of RAM. Output is
`eaglercraft-26.2-single.html` by default; pass `--output` to change it:

```sh
node wasm-toolchain/build-single-html.js --output castle-client.html
```

Only run one link/build at a time: the client, mesh and server links all use
the same standalone cache and several GiB of RAM.

## C. Static web folder

`target_teavm_wasm_gc/build/web` is the site, but it keeps `classes.wasm`,
`mesh-worker.wasm`, `server-worker.wasm`, `assets.epk` and `sounds.epk` as
symlinks into the build tree. Copying that folder with Finder or `cp -R` ships
80-byte link files, and reusing an old copy leaves stale artifacts behind. Use
the packer instead:

```sh
npm run deploy:web:fast   # or the precise pair, link:client + deploy:web
npm run pack:web          # -> dist/1.14-full (or 1.14-fast for a fast preview)
```

The packer writes exactly one uploadable folder: `dist/1.14-full` when the
deployed `classes.wasm` came from the precise linker, or `dist/1.14-fast` when it
came from `wasm-gc-fast-analysis`. Both names contain the whole site — the shell,
the wasm runtime, all three worker images, `assets.epk`, `sounds.epk`,
`favicon.png` and `lang/en_us.json` — with every symlink already resolved. Do not
upload `target_teavm_wasm_gc/build/web` directly, and do not use the single-file
`pack:single` path for a normal release: the folder is the only release artifact.

For a full, shippable build:

```sh
npm run link:client
npm run link:mesh
npm run link:server
npm run deploy:web
npm run pack:web          # -> dist/1.14-full/
```

Then upload everything **inside** `dist/1.14-full/` to the static host, keeping
`index.html` at the site root. A fast preview uses `link:client:fast` +
`deploy:web:fast` and produces `dist/1.14-fast/`; `pack:web:release` refuses that
image.

The packer deletes the destination folder first, copies every file with symlinks
resolved, adds `.nojekyll` and `build-info.txt`, and refuses to run if:

- a required file is missing or empty in `build/web`;
- `build/web/index.html` is older than `target_teavm_wasm_gc/src/web/index.html`
  (you edited the shell but did not deploy it);
- `classes.wasm` is older than the newest file under `game/src`,
  `platform/src` or `platform-teavm/src` (you changed Java but did not relink).

In the last case it tells you whether the current fast image is usable
(`deploy:web:fast`) or a relink is required. `npm run pack:web:release` also
rejects the fast-analysis image; use it after the precise `link:client` +
`deploy:web` pair.

Upload the **contents** of `dist/1.14-full` so `index.html` is at the host
root. The folder is about 170 MB; `classes.wasm` alone is 93 MB (fast) or
103 MB (precise). Check your host's per-file limit first: GitHub Pages allows
100 MB per file, Cloudflare Pages only 25 MB, and some hosts also decompress
Brotli variants.

`pack:web` accepts `--output DIR` to write somewhere else and `--force` to pack
a folder that failed the staleness checks (never for a release).

## Troubleshooting

### `http://127.0.0.1:8000` refuses connections / the server exits at once

The folder does not exist yet. `serve:web` only serves the **deployed** build in
`target_teavm_wasm_gc/build/web`; before `npm run deploy:web` has succeeded that
directory is empty, and a plain `python3 -m http.server --directory <missing>`
exits immediately. Run `npm run status` to see which step is missing.

Sequence: `link:client` → `link:mesh` → `link:server` → `deploy:web` →
`serve:web`.

### `pack:single:castle` says `cannot package ...: missing index.html`

Same cause. `--skip-build` packages an already-deployed folder, so run the four
steps above first. A full from-scratch build (`npm run build:single`) does not
need `--skip-build`.

### `Standalone cache operation already locked`

A link is already running (the message names its PID). Only one link or build
can run at a time. Wait for it to finish. If the PID in the message is no longer
running, the lock is stale:

```sh
rm -f wasm-toolchain/generated/standalone-link-cache/operation.lock
```

### `EAGLER_LINK_CAP_MIB must be between ...`

Already handled by `build-single-html.js`, which now passes a consistent cap and
heap to every child linker. If you call a linker directly, give it both:

```sh
EAGLER_LINK_CAP_MIB=10240 EAGLER_LINK_HEAP_MIB=8192 \
  node wasm-toolchain/link-web-target-standalone.js client
```

### The page hangs on "loading castle client" and the console reports
### `section (code 10, "Code") extends past end of the module`

The browser received only part of `classes.wasm`. Static hosts normally serve the
98 MB module gzip-encoded with chunked transfer and **no** `Content-Length`, so a
transfer that dies half-way still looks complete; the damage only surfaces when
WebAssembly parses the module. A single dropped connection used to leave the
client stuck on the splash screen forever.

The shell now downloads the module with self-verifying byte-range requests
(`Range: bytes=...`), checks every response against `Content-Range`, and retries
only the piece that failed instead of restarting the whole 98 MB transfer. Each
request is also small enough to pass intermediaries that cap a single response
body. Look for these lines in the browser console:

    L:[shell] compileStreaming failed (...), falling back to verified ranged fetch
    W:[shell] classes.wasm bytes 50331648-67108863 failed (...), retry 1/3
    L:[shell] fetched classes.wasm 102950076 bytes

If it still fails, the download is being cut consistently — usually a proxy,
antivirus web shield, or a body-size limit. Verify the payload first:

```sh
curl -sI https://<host>/classes.wasm | grep -i content-length   # expect 102950076
shasum -a 256 dist/1.14-full/classes.wasm                      # compare build-info.txt
```

### `pack:web` says the client wasm is older than the shell

`pack:web` used to compare the linked wasm against *every* file under
`src/web`, so editing `index.html` or `worker-bootstrap.js` demanded a needless
relink. Those two files are copied verbatim by `deploy:web` and are now checked
against the deployed copy instead; a shell edit only needs

```sh
npm run deploy:web && npm run pack:web:release
```

## Notes

- The browser client needs `classes.wasm`, `mesh-worker.wasm`,
  `server-worker.wasm`, `assets.epk`, `sounds.epk`, the runtime JS and
  `worker-bootstrap.js`. The folder build provides all of them.
- `sounds.epk` is a real EPK built by `npm run make:sounds` (about 148 MB of
  26.2 Ogg Vorbis effects plus curated music and ambience); `assets.epk`
  carries `sounds.json`, and the runtime finds the audio under
  `assets/minecraft/sounds/`. `music.epk` stays a valid empty EPK. The curated
  set keeps the main overworld/nether/end/menu tracks and the audible
  cave/biome/underwater/weather ambience; `--all-audio` restores every track,
  record and ambient file.
- `make:sounds` reads asset roots from `--source <dir>` or the
  `CASTLE_SOUNDS_SOURCES` path list. By default it uses
  `wasm-toolchain/audio-extra` (effects missing from the local 26.2 tree) and a
  sibling 26.2 `assets/minecraft` folder. With no sources it falls back to a
  valid empty `sounds.epk`, so a clean checkout still boots.
- The folder build must be served over HTTP (WebAssembly and workers do not
  load reliably from `file://`). The single HTML file is the exception.
- If the single-file packager says it is missing `music.epk`, run
  `npm run make:music`.
