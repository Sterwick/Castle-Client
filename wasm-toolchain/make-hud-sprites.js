#!/usr/bin/env node
"use strict";

/**
 * Generates the Castle Client saturation outline sprites.
 *
 * The vanilla hunger "empty" sprite is a filled dark drumstick silhouette, so
 * the black outline the player sees is the whole shape. This script clones that
 * sprite, deletes the interior (every pixel that is not on the 1 px border of
 * the silhouette) and recolours the remaining rim to the saturation gold.
 *
 * Drawn over the vanilla icon, the rim replaces the black edge without adding a
 * halo or a thick bar, and the vanilla meat highlight stays visible through the
 * hollowed interior.
 *
 * One-time step; re-run only if the vanilla sprites or the colour change:
 *   npm run make:hud-sprites
 */

const fs = require("fs");
const path = require("path");
const { decodePng, encodePng } = require("./png-codec");

const ROOT = path.resolve(__dirname, "..");
const RIM_COLOR = { r: 0xff, g: 0xc2, b: 0x1a };

// Both places the game can pick the texture up from.
const OUTPUT_DIRS = [
  path.join(ROOT, "source/assets/minecraft/textures/gui/sprites/hud"),
  path.join(ROOT, "game/src/main/resources/assets/minecraft/textures/gui/sprites/hud")
];

const SOURCES = [
  { input: "food_empty.png", output: "food_empty_saturation.png" },
  { input: "food_empty_hunger.png", output: "food_empty_saturation_hunger.png" }
];

function hollowRim(width, height, rgba) {
  const out = Buffer.alloc(width * height * 4);
  const alphaAt = (x, y) =>
    x < 0 || y < 0 || x >= width || y >= height ? 0 : rgba[(y * width + x) * 4 + 3];

  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      if (alphaAt(x, y) === 0) continue;
      const edge =
        alphaAt(x - 1, y) === 0 ||
        alphaAt(x + 1, y) === 0 ||
        alphaAt(x, y - 1) === 0 ||
        alphaAt(x, y + 1) === 0;
      if (!edge) continue;
      const o = (y * width + x) * 4;
      out[o] = RIM_COLOR.r;
      out[o + 1] = RIM_COLOR.g;
      out[o + 2] = RIM_COLOR.b;
      out[o + 3] = 255;
    }
  }

  return out;
}

function preview(width, height, rgba) {
  const rows = [];
  for (let y = 0; y < height; y++) {
    let row = "";
    for (let x = 0; x < width; x++) {
      row += rgba[(y * width + x) * 4 + 3] === 0 ? "." : "#";
    }
    rows.push(row);
  }
  return rows.join("\n");
}

function main() {
  for (const source of SOURCES) {
    const inputPath = path.join(OUTPUT_DIRS[0], source.input);
    const { width, height, rgba } = decodePng(inputPath);
    const rim = hollowRim(width, height, rgba);
    const png = encodePng(width, height, rim);

    for (const dir of OUTPUT_DIRS) {
      fs.mkdirSync(dir, { recursive: true });
      fs.writeFileSync(path.join(dir, source.output), png);
    }

    console.log(`${source.input} -> ${source.output} (${width}x${height})\n${preview(width, height, rim)}`);
  }
}

main();
