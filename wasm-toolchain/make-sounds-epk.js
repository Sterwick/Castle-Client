#!/usr/bin/env node
/*
 * Pack Minecraft .ogg sound effects into a real sounds.epk (EPK v2.0).
 *
 * The web client reads `assets/minecraft/sounds/<name>.ogg` from the in-RAM
 * asset map that `EPKDownloadHelper` builds out of the EPKs listed in
 * `eaglercraftXOpts.assetsURI`. `sounds.json` already ships inside assets.epk,
 * so this packer only needs the audio payload.
 *
 * Sources are asset roots. A root may be any of:
 *   <root>/sounds                          (i.e. root = assets/minecraft)
 *   <root>/minecraft/sounds
 *   <root>/assets/minecraft/sounds
 *   <root>/resources/assets/minecraft/sounds
 *
 * Usage:
 *   node wasm-toolchain/make-sounds-epk.js <output.epk> [options]
 *
 * Options:
 *   --source <dir>    Add an asset root (repeatable). Highest priority first.
 *   --include-music   Include the curated main overworld, nether and end music
 *                     set plus all music discs.
 *   --all-audio       Include every music track, record and ambient file
 *                     (hundreds of MB; mostly useful for archival builds).
 *   --no-defaults     Do not append the built-in local source fallbacks.
 *   --quiet           Suppress per-source logging.
 *
 * Environment:
 *   CASTLE_SOUNDS_SOURCES   Path-delimiter separated asset roots, inserted
 *                           after --source arguments and before the defaults.
 *
 * If no .ogg files are found, a valid empty sounds.epk is written (same bytes
 * the old make-empty-epk.js produced) so a clean checkout still boots.
 */
"use strict";

const fs = require("node:fs");
const path = require("node:path");
const zlib = require("node:zlib");

const repo = path.resolve(__dirname, "..");

function fail(message) {
  console.error(`[sounds-epk] ${message}`);
  process.exit(1);
}

// ---- curated background audio ------------------------------------------
//
// Music tracks are several minutes of stereo Ogg Vorbis each, so the full
// 26.2 set is ~259 MB. Keep only the main overworld/nether/end pieces plus
// the four menu tracks; --all-audio bypasses this list.
const CURATED_MUSIC = new Set([
  // Overworld
  "music/game/sweden.ogg",
  "music/game/minecraft.ogg",
  "music/game/subwoofer_lullaby.ogg",
  "music/game/haggstrom.ogg",
  "music/game/memories.ogg",
  "music/game/living_mice.ogg",
  "music/game/mice_on_venus.ogg",
  "music/game/oxygene.ogg",
  "music/game/dry_hands.ogg",
  "music/game/wet_hands.ogg",
  "music/game/key.ogg",
  "music/game/clark.ogg",
  "music/game/danny.ogg",
  "music/game/lilypad.ogg",
  "music/game/a_familiar_room.ogg",
  // Nether: the shared tracks plus one signature track per biome
  "music/game/nether/ballad_of_the_cats.ogg",
  "music/game/nether/concrete_halls.ogg",
  "music/game/nether/dead_voxel.ogg",
  "music/game/nether/warmth.ogg",
  "music/game/nether/crimson_forest/chrysopoeia.ogg",
  "music/game/nether/nether_wastes/rubedo.ogg",
  "music/game/nether/soulsand_valley/so_below.ogg",
  // End
  "music/game/end/the_end.ogg",
  "music/game/end/alpha.ogg",
  "music/game/end/boss.ogg",
  // Title screen
  "music/menu/beginning_2.ogg",
  "music/menu/floating_trees.ogg",
  "music/menu/moog_city_2.ogg",
  "music/menu/mutation.ogg"
]);

// Keep the atmosphere players actually notice: cave ambience, biome loops,
// all underwater loops and additions, rain and thunder. The many one-shot
// nether particles are dropped to save space.
function isCuratedAmbient(name) {
  if (name.startsWith("ambient/cave/")) return true;
  if (name.startsWith("ambient/underwater/")) return true;
  if (name.startsWith("ambient/weather/rain") || name.startsWith("ambient/weather/thunder")) return true;
  return name.endsWith("/ambience.ogg");
}

// ---- arguments -----------------------------------------------------------

const argv = process.argv.slice(2);
let output = null;
const sources = [];
let includeMusic = false;
let allAudio = false;
let quiet = false;
let useDefaults = true;
for (let i = 0; i < argv.length; ++i) {
  const a = argv[i];
  if (a === "--include-music") {
    includeMusic = true;
  } else if (a === "--all-audio") {
    includeMusic = true;
    allAudio = true;
  } else if (a === "--no-defaults") {
    useDefaults = false;
  } else if (a === "--quiet") {
    quiet = true;
  } else if (a === "--source") {
    const value = argv[++i];
    if (!value) fail("--source needs a directory");
    sources.push(value);
  } else if (a.startsWith("--source=")) {
    sources.push(a.slice("--source=".length));
  } else if (a.startsWith("--")) {
    fail(`unknown option: ${a}`);
  } else if (!output) {
    output = a;
  } else {
    fail(`unexpected argument: ${a}`);
  }
}
if (!output) {
  fail("usage: make-sounds-epk.js <output.epk> [--source <dir>]... [--include-music] [--all-audio] [--no-defaults] [--quiet]");
}

if (process.env.CASTLE_SOUNDS_SOURCES) {
  for (const entry of process.env.CASTLE_SOUNDS_SOURCES.split(path.delimiter)) {
    if (entry.trim()) sources.push(entry.trim());
  }
}

// Defaults: the small local cache of effects missing from the 26.2 tree we
// have, then the 26.2 tree itself. Absolute fallbacks are convenience only;
// --source / CASTLE_SOUNDS_SOURCES override them.
const defaults = [
  path.join(repo, "wasm-toolchain", "audio-extra"),
  path.join(repo, "..", "GaiusMinecraftWeb", "port", "target", "26.2", "maven", "classes", "assets", "minecraft"),
  path.join(process.env.HOME || "", "Downloads", "GaiusMinecraftWeb", "port", "target", "26.2", "maven", "classes", "assets", "minecraft")
];
if (useDefaults) {
  for (const entry of defaults) {
    if (entry && !sources.includes(entry)) sources.push(entry);
  }
}

// ---- source discovery ----------------------------------------------------

function soundsDirOf(root) {
  const candidates = [
    path.join(root, "sounds"),
    path.join(root, "minecraft", "sounds"),
    path.join(root, "assets", "minecraft", "sounds"),
    path.join(root, "resources", "assets", "minecraft", "sounds")
  ];
  for (const candidate of candidates) {
    let stat;
    try {
      stat = fs.statSync(candidate);
    } catch {
      continue;
    }
    if (stat.isDirectory()) return candidate;
  }
  return null;
}

function walkOgg(root, out) {
  const stack = [["", root]];
  while (stack.length) {
    const [rel, dir] = stack.pop();
    let entries;
    try {
      entries = fs.readdirSync(dir, { withFileTypes: true });
    } catch {
      continue;
    }
    entries.sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0));
    for (const entry of entries) {
      const childRel = rel ? `${rel}/${entry.name}` : entry.name;
      const childAbs = path.join(dir, entry.name);
      if (entry.isDirectory()) {
        stack.push([childRel, childAbs]);
      } else if (entry.isFile() && entry.name.toLowerCase().endsWith(".ogg")) {
        out.push({ name: childRel, file: childAbs });
      }
    }
  }
}

const warnings = [];
const files = new Map(); // archive-relative sounds/... -> absolute path

for (const root of sources) {
  const soundsDir = soundsDirOf(root);
  if (!soundsDir) {
    if (!quiet && fs.existsSync(root)) {
      console.warn(`[sounds-epk] skipping ${root} (no sounds/ directory)`);
    }
    continue;
  }

  const found = [];
  walkOgg(soundsDir, found);
  let added = 0;
  let skippedMusic = 0;
  let skippedAmbient = 0;
  for (const { name, file } of found) {
    const top = name.split("/")[0];
    if (top === "records") {
      if (!includeMusic) {
        ++skippedMusic;
        continue;
      }
    } else if (top === "music") {
      if (!includeMusic) {
        ++skippedMusic;
        continue;
      }
      if (!allAudio && !CURATED_MUSIC.has(name)) {
        ++skippedMusic;
        continue;
      }
    } else if (top === "ambient" && !allAudio && !isCuratedAmbient(name)) {
      ++skippedAmbient;
      continue;
    }
    if (files.has(name)) continue; // first source wins
    files.set(name, file);
    ++added;
  }
  if (!quiet) {
    const suffix = skippedMusic ? `, ${skippedMusic} music/records skipped` : "";
    const ambientSuffix = skippedAmbient ? `, ${skippedAmbient} extra ambient skipped` : "";
    console.log(`[sounds-epk] ${root}: +${added} effects${suffix}${ambientSuffix}`);
  }
}

// ---- sound registry coverage (informational) -----------------------------

function readJson(file) {
  try {
    return JSON.parse(fs.readFileSync(file, "utf8"));
  } catch {
    return null;
  }
}

function registryRefs() {
  const json = readJson(path.join(repo, "game", "src", "main", "resources", "assets", "minecraft", "sounds.json"));
  if (!json) return null;
  const refs = new Set();
  for (const event of Object.values(json)) {
    for (const sound of event.sounds || []) {
      if (typeof sound === "string") {
        refs.add(sound);
      } else if (sound && (sound.type || "file") === "file" && sound.name) {
        refs.add(sound.name);
      }
    }
  }
  return refs;
}

// ---- EPK v2 writer ------------------------------------------------------

function u8(value) {
  return Buffer.from([value & 0xff]);
}

function u16(value) {
  const out = Buffer.allocUnsafe(2);
  out.writeUInt16BE(value & 0xffff, 0);
  return out;
}

function u32(value) {
  const out = Buffer.allocUnsafe(4);
  out.writeUInt32BE(value >>> 0, 0);
  return out;
}

function u64(value) {
  const out = Buffer.allocUnsafe(8);
  out.writeBigUInt64BE(BigInt(value), 0);
  return out;
}

function ascii(value) {
  return Buffer.from(String(value), "utf8");
}

function head(name, value) {
  const nameBytes = ascii(name);
  if (nameBytes.length > 255) throw new Error(`HEAD name too long: ${name}`);
  const valueBytes = ascii(value);
  return Buffer.concat([ascii("HEAD"), u8(nameBytes.length), nameBytes, u32(valueBytes.length), valueBytes, ascii(">")]);
}

const crc32 = typeof zlib.crc32 === "function" ? zlib.crc32 : (() => {
  const table = new Int32Array(256);
  for (let i = 0; i < 256; ++i) {
    let c = i;
    for (let k = 0; k < 8; ++k) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    table[i] = c;
  }
  return (buffer) => {
    let c = 0xffffffff;
    for (let i = 0; i < buffer.length; ++i) c = table[(c ^ buffer[i]) & 0xff] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
  };
})();

function fileEntry(name, data) {
  const nameBytes = ascii(name);
  if (nameBytes.length > 255) throw new Error(`FILE name too long (${nameBytes.length}): ${name}`);
  return Buffer.concat([
    ascii("FILE"),
    u8(nameBytes.length),
    nameBytes,
    u32(data.length + 5),
    u32(crc32(data)),
    data,
    ascii(":>")
  ]);
}

const headerEntries = [
  head("file-type", "epk/resources"),
  head("world-name", "sounds"),
  head("world-owner", "eagler-26.2")
];

const archiveName = path.basename(output);
const nameBytes = ascii(archiveName);
if (nameBytes.length > 255) throw new Error(`archive name too long: ${archiveName}`);

let audioBytes = 0;
const fileEntries = [];
const packed = new Set();
for (const [name, file] of files) {
  const data = fs.readFileSync(file);
  const probe = data.subarray(0, 200);
  if (probe.length < 32 || probe.toString("latin1", 0, 4) !== "OggS") {
    warnings.push(`${name}: not an Ogg file (skipped)`);
    continue;
  }
  const codecOffset = 27 + probe[26];
  const codec = probe.toString("latin1", codecOffset, codecOffset + 8);
  if (!codec.startsWith("\x01vorbis")) {
    warnings.push(`${name}: codec is ${JSON.stringify(codec)}, JOrbis needs Vorbis`);
  }
  audioBytes += data.length;
  packed.add(name);
  fileEntries.push(fileEntry(`assets/minecraft/sounds/${name}`, data));
}

const chunks = [
  ascii("EAGPKG$$"),
  u8(6),
  ascii("ver2.0"),
  u8(nameBytes.length),
  nameBytes,
  u16(0), // comment
  u64(0), // fixed timestamp: identical audio must produce identical bytes
  u32(headerEntries.length + fileEntries.length),
  ascii("0"), // stored, not gzip: Ogg Vorbis is already compressed
  ...headerEntries,
  ...fileEntries,
  ascii("END$"),
  ascii(":::YEE:>")
];

const epk = Buffer.concat(chunks);

// ---- self-verification (same rules as EPKDecompiler) ---------------------

function verify(buffer, expectedFiles) {
  if (buffer.toString("latin1", 0, 8) !== "EAGPKG$$") throw new Error("bad magic");
  if (buffer.toString("latin1", buffer.length - 8) !== ":::YEE:>") throw new Error("missing EOF code");
  let pos = 8;
  const version = readAsciiString();
  if (!version.startsWith("ver2.")) throw new Error(`bad version ${version}`);
  const filenameLength = readU8();
  pos += filenameLength;
  const commentLength = readU16();
  pos += commentLength;
  pos += 8; // timestamp
  const count = readU32();
  const compression = String.fromCharCode(buffer[pos++]);
  if (compression !== "0") throw new Error(`unexpected compression ${compression}`);
  let seen = 0;
  for (;;) {
    const type = buffer.toString("latin1", pos, pos + 4);
    pos += 4;
    if (type === "END$") break;
    if (seen >= count) throw new Error("more entries than the declared count");
    const nameLen = readU8();
    const name = buffer.toString("utf8", pos, pos + nameLen);
    pos += nameLen;
    const len = readU32();
    if (type === "FILE") {
      if (len < 5) throw new Error(`${name}: no checksum`);
      const expected = readU32();
      const data = buffer.subarray(pos, pos + len - 5);
      pos += len - 5;
      if (crc32(data) !== expected) throw new Error(`${name}: checksum mismatch`);
      if (buffer[pos++] !== 0x3a) throw new Error(`${name}: missing ':'`);
      ++seen;
    } else {
      pos += len;
    }
    if (buffer[pos++] !== 0x3e) throw new Error(`${name}: missing '>'`);
  }
  if (seen !== expectedFiles) throw new Error(`declared ${expectedFiles} files but archived ${seen}`);
  if (seen !== count - headerEntries.length) throw new Error("entry count mismatch");

  function readU8() {
    return buffer[pos++];
  }
  function readU16() {
    const value = buffer.readUInt16BE(pos);
    pos += 2;
    return value;
  }
  function readU32() {
    const value = buffer.readUInt32BE(pos);
    pos += 4;
    return value;
  }
  function readAsciiString() {
    const length = buffer[pos++];
    const value = buffer.toString("latin1", pos, pos + length);
    pos += length;
    return value;
  }
}

verify(epk, fileEntries.length);

fs.mkdirSync(path.dirname(output), { recursive: true });
const temp = `${output}.tmp`;
fs.writeFileSync(temp, epk);
fs.renameSync(temp, output);

// ---- summary ------------------------------------------------------------

console.log(
  `[sounds-epk] wrote ${output} (${(epk.length / 1048576).toFixed(1)} MB, ` +
    `${fileEntries.length} files, ${(audioBytes / 1048576).toFixed(1)} MB audio)`
);

for (const warning of warnings.slice(0, 10)) console.warn(`[sounds-epk] WARN ${warning}`);
if (warnings.length > 10) console.warn(`[sounds-epk] WARN ...and ${warnings.length - 10} more`);

const refs = registryRefs();
if (refs) {
  const missing = [];
  let present = 0;
  for (const ref of refs) {
    if (packed.has(`${ref}.ogg`)) {
      ++present;
    } else {
      missing.push(ref);
    }
  }
  if (missing.length) {
    const byTop = new Map();
    for (const ref of missing) {
      const top = ref.split("/")[0];
      byTop.set(top, (byTop.get(top) || 0) + 1);
    }
    const summary = [...byTop.entries()]
      .sort((a, b) => b[1] - a[1])
      .map(([top, count]) => `${top}=${count}`)
      .join(", ");
    console.log(`[sounds-epk] registry coverage: ${present}/${refs.size} referenced sounds (${summary})`);
    if (!includeMusic) {
      console.log("[sounds-epk] run with --include-music for the curated main music set");
    } else if (!allAudio) {
      console.log("[sounds-epk] curated audio: use --all-audio to bundle every track, record and ambient file");
    }
  } else {
    console.log(`[sounds-epk] registry coverage: ${present}/${refs.size} referenced sounds (complete)`);
  }
}
