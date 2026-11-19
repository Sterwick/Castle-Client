#!/usr/bin/env node
/*
 * Create a valid, empty EPK v2 resource pack.
 *
 * Used for music.epk: background music and records are optional and are not
 * bundled with this client, but the runtime downloads every EPK listed in
 * `eaglercraftXOpts.assetsURI` and rejects missing or malformed archives.
 * That is also the fallback for sounds.epk when make-sounds-epk.js has no
 * source audio (see wasm-toolchain/make-sounds-epk.js).
 *
 * Usage: node wasm-toolchain/make-empty-epk.js <output.epk> [name]
 *        node wasm-toolchain/make-empty-epk.js target_teavm/build/web/sounds.epk sounds.epk
 */
"use strict";

const fs = require("node:fs");
const path = require("node:path");

const output = process.argv[2];
if (!output) {
  console.error("usage: make-empty-epk.js <output.epk> [archive-name]");
  process.exit(2);
}
const archiveName = process.argv[3] || path.basename(output);
const worldName = archiveName.replace(/\.epk$/i, "");

function u8(value) {
  const out = Buffer.alloc(1);
  out.writeUInt8(value & 0xff, 0);
  return out;
}

function u16(value) {
  const out = Buffer.alloc(2);
  out.writeUInt16BE(value & 0xffff, 0);
  return out;
}

function u32(value) {
  const out = Buffer.alloc(4);
  out.writeUInt32BE(value >>> 0, 0);
  return out;
}

function u64(value) {
  const out = Buffer.alloc(8);
  out.writeBigUInt64BE(BigInt(value), 0);
  return out;
}

function ascii(value) {
  return Buffer.from(String(value), "utf8");
}

function head(name, value) {
  const nameBytes = ascii(name);
  const valueBytes = ascii(value);
  return Buffer.concat([
    ascii("HEAD"),
    u8(nameBytes.length),
    nameBytes,
    u32(valueBytes.length),
    valueBytes,
    ascii(">")
  ]);
}

const nameBytes = ascii(archiveName);
const headerEntries = [
  head("file-type", "epk/resources"),
  head("world-name", worldName),
  head("world-owner", "eagler-26.2")
];

const epk = Buffer.concat([
  ascii("EAGPKG$$"),
  u8(6),
  ascii("ver2.0"),
  u8(nameBytes.length),
  nameBytes,
  u16(0), // comment
  u64(Date.now()),
  u32(headerEntries.length),
  ascii("0"), // no compression
  ...headerEntries,
  ascii("END$"),
  ascii(":::YEE:>")
]);

fs.mkdirSync(path.dirname(output), { recursive: true });
fs.writeFileSync(output, epk);
console.log(`[empty-epk] wrote ${output} (${epk.length} bytes, ${headerEntries.length} header entries)`);
