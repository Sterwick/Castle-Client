#!/usr/bin/env bash
# Rebuild Castle Client 26.2 and pack a clean release into dist/<version>.
#
#   bash rebuild-release.sh            # -> dist/1.13-full
#   bash rebuild-release.sh 1.14-full  # custom folder name
#
# This intentionally does NOT rebuild sounds.epk/music.epk: the restored
# sounds.epk contains the full effect set, while wasm-toolchain/audio-extra is
# now only a partial cache. Rebuilding audio here would silently drop effects.
set -euo pipefail

REPO="/Users/elisterbenz/Downloads/CastleClient262"
VERSION="${1:-1.13-full}"
CNAME_HOST="castleclientbeta.surge.sh"
OUT="$REPO/dist/$VERSION"

cd "$REPO"

# ---- safety --------------------------------------------------------------
if pgrep -f "StandaloneTeaVMLinker" >/dev/null 2>&1; then
  echo "ERROR: a TeaVM linker is already running. Let it finish or kill it first." >&2
  pgrep -fl "StandaloneTeaVMLinker" >&2
  exit 1
fi

if [[ ! "$VERSION" =~ ^[A-Za-z0-9._-]+$ ]]; then
  echo "ERROR: version/folder name may only use letters, digits, dot, dash, underscore: $VERSION" >&2
  exit 1
fi

# Resolve "..", ".", duplicate slashes, and symlink-free path tricks before any
# comparison so a crafted version cannot escape dist/.
OUT="$(node -e 'process.stdout.write(require("node:path").resolve(process.argv[1]))' "$OUT")"

case "$OUT" in
  "$REPO"/dist/?*) ;;
  *)
    echo "ERROR: refusing an output outside $REPO/dist: $OUT" >&2
    exit 1
    ;;
esac
if [ "$OUT" = "$REPO" ] || [ "$OUT" = "/" ] || [ "$OUT" = "$REPO/dist" ]; then
  echo "ERROR: refusing to pack into $OUT" >&2
  exit 1
fi
if ! grep -q "refusing to pack into" wasm-toolchain/pack-web-folder.js; then
  echo "ERROR: wasm-toolchain/pack-web-folder.js is missing its output guard." >&2
  echo "       Restore that guard before building; it is what prevents a repeat wipe." >&2
  exit 1
fi
if [ ! -s target_teavm/build/web/sounds.epk ]; then
  echo "ERROR: target_teavm/build/web/sounds.epk is missing." >&2
  echo "       Restore it before packing (make:epks is NOT safe here)." >&2
  exit 1
fi

rm -f wasm-toolchain/generated/standalone-link-cache/operation.lock

verify_epk() {
  node - "$1" <<'NODE'
const fs = require("node:fs");
const zlib = require("node:zlib");
const raw = fs.readFileSync(process.argv[2]);
if (raw.toString("latin1", 0, 8) !== "EAGPKG$$") throw new Error("bad EPK magic");
if (raw.toString("latin1", raw.length - 8) !== ":::YEE:>") throw new Error("missing EPK EOF code");

let p = 8;
const u8 = () => raw[p++];
const u16 = () => { const v = raw.readUInt16BE(p); p += 2; return v; };
const u32 = () => { const v = raw.readUInt32BE(p); p += 4; return v; };
const str = (n) => { const v = raw.toString("latin1", p, p + n); p += n; return v; };

const version = str(u8());
const nameLen = u8(); p += nameLen;
const commentLen = u16(); p += commentLen;
p += 8;
const count = u32();
const compression = String.fromCharCode(u8());

let data = raw.subarray(p, raw.length - 8);
if (compression === "G") data = zlib.gunzipSync(data);
else if (compression !== "0") throw new Error(`unknown EPK compression ${compression}`);

let q = 0;
const r8 = () => data[q++];
const r32 = () => { const v = data.readUInt32BE(q); q += 4; return v; };

let heads = 0;
let files = 0;
let castle = null;
let lang = false;
for (let i = 0; i < count; i++) {
  const type = data.toString("latin1", q, q + 4); q += 4;
  const entryNameLen = r8();
  const name = data.toString("utf8", q, q + entryNameLen); q += entryNameLen;
  const len = r32();
  if (type === "HEAD") {
    q += len + 1;
    heads++;
  } else if (type === "FILE") {
    q += 4;
    const start = q;
    const size = len - 5;
    q += size;
    if (name === "assets/minecraft/textures/gui/title/background/castle_menu.png") {
      castle = data.subarray(start, start + size);
    }
    if (name === "assets/minecraft/lang/en_us.json") lang = true;
    if (data[q++] !== 0x3a || data[q++] !== 0x3e) throw new Error(`bad terminator: ${name}`);
    files++;
  } else {
    throw new Error(`unknown EPK entry type ${JSON.stringify(type)} at entry ${i}`);
  }
}

if (!castle) throw new Error("castle_menu.png is MISSING from assets.epk");
if (castle.length < 100000) throw new Error(`castle_menu.png is suspiciously small (${castle.length} bytes)`);
if (castle.toString("latin1", 0, 8) !== "\x89PNG\r\n\x1a\n") throw new Error("castle_menu.png is not a PNG");
console.log(
  `EPK OK: ${version}, ${files} files + ${heads} headers = ${count}, ` +
  `castle_menu.png ${castle.length} bytes, en_us.json ${lang ? "present" : "MISSING"}`
);
NODE
}

echo "[1/6] menu background from ./panorama.png"
npm run make:menu-background

echo "[2/6] assets.epk (must contain castle_menu.png)"
./gradlew :game:compileJava :target_lwjgl_desktop:buildAssetsEPK --console=plain --no-daemon
cp target_lwjgl_desktop/build/epk/assets.epk target_teavm/build/web/assets.epk
verify_epk target_teavm/build/web/assets.epk

echo "[3/6] precise client link (about 1 hour)"
npm run link:client

echo "[4/6] mesh + server links"
npm run link:mesh
npm run link:server

echo "[5/6] deploy the precise image and page shell"
npm run deploy:web

echo "[6/6] pack a clean, symlink-free release into $OUT"
npm run pack:web:release -- --output "$OUT"
printf '%s\n' "$CNAME_HOST" > "$OUT/CNAME"
printf 'version: %s\n' "$VERSION" >> "$OUT/build-info.txt"
verify_epk "$OUT/assets.epk"

echo
echo "DONE: $OUT"
ls -lh "$OUT"
du -sh "$OUT"
