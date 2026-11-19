#!/usr/bin/env node
"use strict";

/**
 * Minimal PNG codec used by the Castle Client asset scripts.
 *
 * Reads 8-bit, non-interlaced PNGs of colour types 0/2/4/6 and always writes
 * RGBA (colour type 6). Node built-ins only, so there is nothing to install.
 */

const fs = require("fs");
const zlib = require("zlib");

let CRC_TABLE = null;

function crc32(buf) {
  if (!CRC_TABLE) {
    CRC_TABLE = new Int32Array(256);
    for (let n = 0; n < 256; n++) {
      let c = n;
      for (let k = 0; k < 8; k++) {
        c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
      }
      CRC_TABLE[n] = c;
    }
  }
  let crc = -1;
  for (let i = 0; i < buf.length; i++) {
    crc = CRC_TABLE[(crc ^ buf[i]) & 0xff] ^ (crc >>> 8);
  }
  return crc ^ -1;
}

function chunk(type, data) {
  const header = Buffer.alloc(8);
  header.writeUInt32BE(data.length, 0);
  header.write(type, 4, "ascii");
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(Buffer.concat([header.subarray(4, 8), data])) >>> 0, 0);
  return Buffer.concat([header, data, crc]);
}

/**
 * @returns {{ width: number, height: number, rgba: Buffer }}
 */
function decodePng(file) {
  const buf = fs.readFileSync(file);
  let pos = 8;
  let width = 0;
  let height = 0;
  let depth = 0;
  let colorType = 0;
  let interlace = 0;
  const idat = [];

  while (pos + 8 <= buf.length) {
    const length = buf.readUInt32BE(pos);
    const type = buf.toString("ascii", pos + 4, pos + 8);
    const data = buf.subarray(pos + 8, pos + 8 + length);
    if (type === "IHDR") {
      width = data.readUInt32BE(0);
      height = data.readUInt32BE(4);
      depth = data[8];
      colorType = data[9];
      interlace = data[12];
    } else if (type === "IDAT") {
      idat.push(data);
    }
    pos += 12 + length;
  }

  if (depth !== 8 || interlace !== 0) {
    throw new Error(`${file}: only 8-bit non-interlaced PNGs are supported`);
  }

  const channels = { 0: 1, 2: 3, 4: 2, 6: 4 }[colorType];
  if (!channels) {
    throw new Error(`${file}: unsupported colour type ${colorType}`);
  }

  const raw = zlib.inflateSync(Buffer.concat(idat));
  const stride = width * channels;
  const rgba = Buffer.alloc(width * height * 4);
  let prev = Buffer.alloc(stride);

  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)];
    const line = raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1));
    const cur = Buffer.alloc(stride);

    for (let i = 0; i < stride; i++) {
      const a = i >= channels ? cur[i - channels] : 0;
      const b = prev[i];
      const c = i >= channels ? prev[i - channels] : 0;
      let value = line[i];
      if (filter === 1) value += a;
      else if (filter === 2) value += b;
      else if (filter === 3) value += (a + b) >> 1;
      else if (filter === 4) {
        const p = a + b - c;
        const pa = Math.abs(p - a);
        const pb = Math.abs(p - b);
        const pc = Math.abs(p - c);
        value += pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
      }
      cur[i] = value & 0xff;
    }

    for (let x = 0; x < width; x++) {
      const out = (y * width + x) * 4;
      const src = x * channels;
      if (channels === 1) {
        rgba[out] = rgba[out + 1] = rgba[out + 2] = cur[src];
        rgba[out + 3] = 255;
      } else if (channels === 2) {
        rgba[out] = rgba[out + 1] = rgba[out + 2] = cur[src];
        rgba[out + 3] = cur[src + 1];
      } else if (channels === 3) {
        rgba[out] = cur[src];
        rgba[out + 1] = cur[src + 1];
        rgba[out + 2] = cur[src + 2];
        rgba[out + 3] = 255;
      } else {
        rgba[out] = cur[src];
        rgba[out + 1] = cur[src + 1];
        rgba[out + 2] = cur[src + 2];
        rgba[out + 3] = cur[src + 3];
      }
    }

    prev = cur;
  }

  return { width, height, rgba };
}

/** Writes RGBA pixels as an 8-bit RGBA PNG. */
function encodePng(width, height, rgba) {
  const stride = width * 4;
  const raw = Buffer.alloc((stride + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (stride + 1)] = 0; // filter: none
    rgba.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride);
  }

  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;

  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", ihdr),
    chunk("IDAT", zlib.deflateSync(raw, { level: 9 })),
    chunk("IEND", Buffer.alloc(0))
  ]);
}

module.exports = { decodePng, encodePng };
