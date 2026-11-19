#!/usr/bin/env node
"use strict";

/**
 * Builds the static Castle Client menu background from a source photo.
 *
 * The title screen no longer renders the vanilla spinning cube-map panorama;
 * `Panorama.extractRenderState` draws this one image instead. This script
 * downsamples the photo and darkens it, because the raw shot is too bright to
 * sit behind the menu text.
 *
 *   npm run make:menu-background
 *   npm run make:menu-background -- path/to/another-photo.png
 *
 * The default source is panorama.png in the repo root, so a fresh clone can
 * regenerate the background without any file in ~/Downloads.
 *
 * Output: assets/minecraft/textures/gui/title/background/castle_menu.png in
 * both asset trees. Re-run and rebuild assets.epk after changing the photo or
 * the brightness.
 */

const fs = require("fs");
const os = require("os");
const path = require("path");
const { decodePng, encodePng } = require("./png-codec");

const ROOT = path.resolve(__dirname, "..");

const OUTPUT_DIRS = [
  path.join(ROOT, "source/assets/minecraft/textures/gui/title/background"),
  path.join(ROOT, "game/src/main/resources/assets/minecraft/textures/gui/title/background")
];

const DEFAULT_INPUT = path.join(ROOT, "panorama.png");
const OUTPUT_NAME = "castle_menu.png";
const TARGET_WIDTH = 1920;
// 0.72 = "a bit darker than the photo"; lower is darker.
const BRIGHTNESS = 0.72;

function resize(src, sw, sh, dw, dh) {
  const out = Buffer.alloc(dw * dh * 4);
  for (let y = 0; y < dh; y++) {
    const sy = ((y + 0.5) * sh) / dh - 0.5;
    const y0 = Math.max(0, Math.floor(sy));
    const y1 = Math.min(sh - 1, y0 + 1);
    const fy = Math.min(1, Math.max(0, sy - y0));
    for (let x = 0; x < dw; x++) {
      const sx = ((x + 0.5) * sw) / dw - 0.5;
      const x0 = Math.max(0, Math.floor(sx));
      const x1 = Math.min(sw - 1, x0 + 1);
      const fx = Math.min(1, Math.max(0, sx - x0));
      for (let k = 0; k < 4; k++) {
        const p00 = src[(y0 * sw + x0) * 4 + k];
        const p10 = src[(y0 * sw + x1) * 4 + k];
        const p01 = src[(y1 * sw + x0) * 4 + k];
        const p11 = src[(y1 * sw + x1) * 4 + k];
        const value = (p00 * (1 - fx) + p10 * fx) * (1 - fy) + (p01 * (1 - fx) + p11 * fx) * fy;
        out[(y * dw + x) * 4 + k] = Math.round(value);
      }
    }
  }
  return out;
}

function darken(rgba, factor) {
  for (let i = 0; i < rgba.length; i += 4) {
    rgba[i] = Math.round(rgba[i] * factor);
    rgba[i + 1] = Math.round(rgba[i + 1] * factor);
    rgba[i + 2] = Math.round(rgba[i + 2] * factor);
  }
  return rgba;
}

function main() {
  const input = process.argv[2];
  const sourcePath = input
    ? input.startsWith("~")
      ? path.join(os.homedir(), input.slice(1))
      : input
    : DEFAULT_INPUT;

  if (!fs.existsSync(sourcePath)) {
    console.error(`menu background source not found: ${sourcePath}`);
    console.error("usage: npm run make:menu-background [-- <source.png>]");
    console.error(`default source: ${DEFAULT_INPUT}`);
    process.exit(1);
  }

  const { width, height, rgba } = decodePng(sourcePath);
  const targetHeight = Math.max(1, Math.round((height * TARGET_WIDTH) / width));
  const resized = resize(rgba, width, height, TARGET_WIDTH, targetHeight);
  const png = encodePng(TARGET_WIDTH, targetHeight, darken(resized, BRIGHTNESS));

  for (const dir of OUTPUT_DIRS) {
    fs.mkdirSync(dir, { recursive: true });
    fs.writeFileSync(path.join(dir, OUTPUT_NAME), png);
  }

  console.log(
    `${sourcePath} (${width}x${height}) -> ${OUTPUT_NAME} ` +
      `(${TARGET_WIDTH}x${targetHeight}, brightness ${BRIGHTNESS})`
  );
  console.log(`Panorama.java must cover-fit ${TARGET_WIDTH}x${targetHeight}.`);
}

main();
