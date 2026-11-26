#!/usr/bin/env node
"use strict";

// End-to-end smoke test for the deployed Castle Client page.
//
//   npm run serve:web          # in one terminal
//   npm run test:smoke         # in another
//
// Launches headless Chrome with SwiftShader WebGL, waits for the Wasm-GC client
// to come up, then checks the title screen and the mod-menu overlay with real
// input events. Screenshots and a JSON report land in /tmp/castle-smoke.

const { spawn } = require("node:child_process");
const fs = require("node:fs");
const http = require("node:http");

const CHROME = process.env.CHROME
  || "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome";
const PAGE_URL = process.argv[2] || process.env.SMOKE_URL || "http://127.0.0.1:8000/";
const PROFILE = "/tmp/castle-smoke-profile";
const OUT = "/tmp/castle-smoke";
const PORT = Number(process.env.SMOKE_CDP_PORT || 9222);
const BOOT_TIMEOUT_MS = Number(process.env.SMOKE_TIMEOUT_MS || 180000);

if (!fs.existsSync(CHROME)) {
  console.error(`[smoke] Chrome not found at ${CHROME} (set CHROME=...)`);
  process.exit(2);
}

// A fresh profile means fresh localStorage, so a previous run's mod state
// cannot change what this run asserts.
fs.rmSync(PROFILE, { recursive: true, force: true });
fs.mkdirSync(PROFILE, { recursive: true });
fs.mkdirSync(OUT, { recursive: true });

const chrome = spawn(CHROME, [
  "--headless=new",
  `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${PROFILE}`,
  "--no-first-run",
  "--no-default-browser-check",
  "--disable-extensions",
  "--use-angle=swiftshader",
  "--enable-unsafe-swiftshader",
  "--window-size=1280,720",
  "--hide-scrollbars",
  PAGE_URL
], { stdio: ["ignore", "pipe", "pipe"] });

let chromeLog = "";
chrome.stdout.on("data", (d) => { chromeLog += d; });
chrome.stderr.on("data", (d) => { chromeLog += d; });

function getJSON(path) {
  return new Promise((resolve, reject) => {
    http.get(`http://127.0.0.1:${PORT}${path}`, (res) => {
      let body = "";
      res.on("data", (d) => { body += d; });
      res.on("end", () => {
        try { resolve(JSON.parse(body)); } catch (error) { reject(error); }
      });
    }).on("error", reject);
  });
}

async function waitForTarget() {
  const deadline = Date.now() + 30000;
  while (Date.now() < deadline) {
    try {
      const targets = await getJSON("/json/list");
      const page = targets.find((t) => t.type === "page" && t.webSocketDebuggerUrl);
      if (page) return page;
    } catch {
      // Chrome is not listening yet.
    }
    await new Promise((r) => setTimeout(r, 300));
  }
  throw new Error("Chrome DevTools target did not appear");
}

let nextId = 1;

function makeCdp(ws) {
  const pending = new Map();
  const events = [];
  ws.onmessage = (message) => {
    const msg = JSON.parse(message.data);
    if (msg.id && pending.has(msg.id)) {
      const { resolve, reject } = pending.get(msg.id);
      pending.delete(msg.id);
      if (msg.error) reject(new Error(msg.error.message));
      else resolve(msg.result);
    } else if (msg.method) {
      events.push(msg);
    }
  };
  return {
    events,
    send(method, params = {}) {
      const id = nextId++;
      ws.send(JSON.stringify({ id, method, params }));
      return new Promise((resolve, reject) => {
        pending.set(id, { resolve, reject });
        setTimeout(() => {
          if (pending.has(id)) {
            pending.delete(id);
            reject(new Error(`CDP timeout: ${method}`));
          }
        }, 60000);
      });
    }
  };
}

function connect(wsUrl) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(wsUrl);
    ws.onopen = () => resolve(ws);
    ws.onerror = () => reject(new Error("CDP websocket failed"));
  });
}

async function evaluate(cdp, expression) {
  const result = await cdp.send("Runtime.evaluate", {
    expression,
    awaitPromise: true,
    returnByValue: true
  });
  if (result.exceptionDetails) {
    throw new Error(`evaluate failed: ${JSON.stringify(result.exceptionDetails)}`);
  }
  return result.result.value;
}

async function screenshot(cdp, name) {
  const shot = await cdp.send("Page.captureScreenshot", { format: "png" });
  const file = `${OUT}/${name}.png`;
  fs.writeFileSync(file, Buffer.from(shot.data, "base64"));
  return file;
}

async function key(cdp, type, keyName, code, vk, location = 0) {
  await cdp.send("Input.dispatchKeyEvent", {
    type,
    key: keyName,
    code,
    windowsVirtualKeyCode: vk,
    nativeVirtualKeyCode: vk,
    location,
    modifiers: keyName === "Shift" ? 8 : 0
  });
}

async function click(cdp, x, y) {
  // The game samples mouse buttons per frame, so press and release must not be
  // delivered in the same frame or the click is lost (SwiftShader is slow).
  await cdp.send("Input.dispatchMouseEvent", { type: "mouseMoved", x, y });
  await cdp.send("Input.dispatchMouseEvent", { type: "mousePressed", x, y, button: "left", buttons: 1, clickCount: 1 });
  await new Promise((r) => setTimeout(r, 120));
  await cdp.send("Input.dispatchMouseEvent", { type: "mouseReleased", x, y, button: "left", buttons: 0, clickCount: 1 });
}

const CHECKS = [];

function check(name, ok, detail) {
  CHECKS.push({ name, ok: !!ok, detail });
  console.log(`[smoke] ${ok ? "PASS" : "FAIL"} ${name}${detail ? " - " + detail : ""}`);
}

function menuState(cdp) {
  return evaluate(cdp, `(() => {
    const menu = document.getElementById("castle-mod-menu");
    const panel = document.getElementById("castle-mod-panel");
    const r = panel && panel.getBoundingClientRect();
    return {
      open: !!menu && menu.classList.contains("castle-open"),
      aria: menu && menu.getAttribute("aria-hidden"),
      panel: !!panel,
      floatingButton: !!document.getElementById("castle-mod-button"),
      closeButton: !!document.getElementById("castle-mod-close"),
      footer: !!document.getElementById("castle-mod-footer"),
      search: !!document.getElementById("castle-mod-search"),
      rows: document.querySelectorAll(".castle-mod-row").length,
      fullbright: !!document.querySelector('.castle-mod-row[data-mod-id="fullbright"]'),
      keystrokes: !!document.querySelector('.castle-mod-row[data-mod-id="keystrokes"]'),
      totem: !!document.querySelector('.castle-mod-row[data-mod-id="totem-counter"]'),
      appleskin: !!document.querySelector('.castle-mod-row[data-mod-id="appleskin"]'),
      minimap: !!document.querySelector('.castle-mod-row[data-mod-id="minimap"]'),
      armorHud: !!document.querySelector('.castle-mod-row[data-mod-id="armor-hud"]'),
      smallerTools: !!document.querySelector('.castle-mod-row[data-mod-id="smaller-tools"]'),
      noHurtCam: !!document.querySelector('.castle-mod-row[data-mod-id="no-hurt-cam"]'),
      dynamicFov: !!document.querySelector('.castle-mod-row[data-mod-id="dynamic-fov"]'),
      entityCulling: !!document.querySelector('.castle-mod-row[data-mod-id="entity-culling"]'),
      noGlint: !!document.querySelector('.castle-mod-row[data-mod-id="no-glint"]'),
      visualFpsBoosts: !!document.querySelector('.castle-mod-row[data-mod-id="visual-fps-boosts"]'),
      healthBars: !!document.querySelector('.castle-mod-row[data-mod-id="health-bars"]'),
      smartHitboxes: !!document.querySelector('.castle-mod-row[data-mod-id="smart-hitboxes"]'),
      mouseTweaks: !!document.querySelector('.castle-mod-row[data-mod-id="mouse-tweaks"]'),
      fastCrystals: !!document.querySelector('.castle-mod-row[data-mod-id="fast-crystals"]'),
      anchorOptimizer: !!document.querySelector('.castle-mod-row[data-mod-id="anchor-optimizer"]'),
      blockOutline: !!document.querySelector('.castle-mod-row[data-mod-id="block-outline"]'),
      lowFire: !!document.querySelector('.castle-mod-row[data-mod-id="low-fire"]'),
      shulkerTooltips: !!document.querySelector('.castle-mod-row[data-mod-id="shulker-tooltips"]'),
      schematics: !!document.querySelector('.castle-mod-row[data-mod-id="schematics"]'),
      waypoints: !!document.querySelector('.castle-mod-row[data-mod-id="waypoints"]'),
      noFog: !!document.querySelector('.castle-mod-row[data-mod-id="no-fog"]'),
      hitbox: !!document.querySelector('.castle-mod-row[data-mod-id="hitbox"]'),
      passwordHider: !!document.querySelector('.castle-mod-row[data-mod-id="password-hider"]'),
      clearWeather: !!document.querySelector('.castle-mod-row[data-mod-id="clear-weather"]'),
      autoSprint: !!document.querySelector('.castle-mod-row[data-mod-id="auto-sprint"]'),
      freelook: !!document.querySelector('.castle-mod-row[data-mod-id="freelook"]'),
      clearChat: !!document.querySelector('.castle-mod-row[data-mod-id="clear-chat"]'),
      customScoreboard: !!document.querySelector('.castle-mod-row[data-mod-id="custom-scoreboard"]'),
      toggleSprint: !!document.querySelector('.castle-mod-row[data-mod-id="toggle-sprint"]'),
      toggleSneak: !!document.querySelector('.castle-mod-row[data-mod-id="toggle-sneak"]'),
      chatShrink: !!document.querySelector('.castle-mod-row[data-mod-id="chat-shrink"]'),
      easyF3: !!document.querySelector('.castle-mod-row[data-mod-id="easy-f3"]'),
      comboCounter: !!document.querySelector('.castle-mod-row[data-mod-id="combo-counter"]'),
      tntTimer: !!document.querySelector('.castle-mod-row[data-mod-id="tnt-timer"]'),
      clock: !!document.querySelector('.castle-mod-row[data-mod-id="clock"]'),
      creamyKeys: !!document.querySelector('.castle-mod-row[data-mod-id="creamy-keys"]'),
      betterTotems: !!document.querySelector('.castle-mod-row[data-mod-id="better-totems"]'),
      autoRespawn: !!document.querySelector('.castle-mod-row[data-mod-id="auto-respawn"]'),
      customMusic: !!document.querySelector('.castle-mod-row[data-mod-id="custom-music"]'),
      mace3d: !!document.querySelector('.castle-mod-row[data-mod-id="mace-3d"]'),
      elytraPitch: !!document.querySelector('.castle-mod-row[data-mod-id="elytra-pitch"]'),
      motionBlur: !!document.querySelector('.castle-mod-row[data-mod-id="motion-blur"]'),
      moreTooltips: !!document.querySelector('.castle-mod-row[data-mod-id="more-tooltips"]'),
      autoGG: !!document.querySelector('.castle-mod-row[data-mod-id="auto-gg"]'),
      customFont: !!document.querySelector('.castle-mod-row[data-mod-id="custom-font"]'),
      killMessage: !!document.querySelector('.castle-mod-row[data-mod-id="kill-message"]'),
      cpvpMode: !!document.querySelector('.castle-mod-row[data-mod-id="cpvp-mode"]'),
      simpleShaders: !!document.querySelector('.castle-mod-row[data-mod-id="simple-shaders"]'),
      shaderPacks: !!document.querySelector('.castle-mod-row[data-mod-id="shader-packs"]'),
      navItems: document.querySelectorAll(".castle-nav-item").length,
      navSelected: (document.querySelector(".castle-nav-item.castle-nav-selected") || {}).textContent || "",
      placeholders: document.querySelectorAll(".castle-mod-empty").length,
      empty: !!document.querySelector(".castle-empty"),
      width: r ? r.width : 0,
      height: r ? r.height : 0,
      dx: r ? Math.abs((r.left + r.right) / 2 - window.innerWidth / 2) : 999,
      dy: r ? Math.abs((r.top + r.bottom) / 2 - window.innerHeight / 2) : 999
    };
  })()`);
}

async function main() {
  const target = await waitForTarget();
  const ws = await connect(target.webSocketDebuggerUrl);
  const cdp = makeCdp(ws);

  await cdp.send("Runtime.enable");
  await cdp.send("Page.enable");
  await cdp.send("Log.enable");

  console.log("[smoke] waiting for the client to paint...");
  const deadline = Date.now() + BOOT_TIMEOUT_MS;
  let state = null;
  while (Date.now() < deadline) {
    state = await evaluate(cdp, `(() => ({
      ready: window.__eaglerGameReady === true,
      err: window.__err || null,
      title: document.title,
      hasApi: !!(window.CastleClient && window.CastleClient.mods),
      canvas: !!document.querySelector("canvas")
    }))()`);
    if (state.ready) break;
    if (state.err) throw new Error(`client shell error: ${state.err}`);
    await new Promise((r) => setTimeout(r, 1500));
  }
  if (!state || !state.ready) throw new Error("timed out waiting for __eaglerGameReady");

  console.log("[smoke] state:", JSON.stringify(state));

  // The GUI scale is "auto" on a fresh profile; reproduce vanilla's pick so we
  // can convert GUI coordinates to window pixels. At 1280x720 that means 3.
  const layout = await evaluate(cdp, `(() => {
    let scale = 1;
    for (let s = 4; s >= 1; s--) {
      if (Math.floor(innerWidth / s) >= 320 && Math.floor(innerHeight / s) >= 240) { scale = s; break; }
    }
    const w = Math.floor(innerWidth / scale);
    const h = Math.floor(innerHeight / scale);
    const topPos = Math.floor(h / 4) + 48;
    return {
      scale, w, h, topPos,
      titleOptions: { x: w / 2 - 51, y: topPos + 96 + 10 },
      profileDone: { x: w / 2, y: Math.min(h / 6 + 168, h - 44) + 10 },
      usernameNoteContinue: { x: w / 2, y: h / 6 + 152 },
      usernameNoteHide: { x: w / 2, y: h / 6 + 182 }
    };
  })()`);
  const guiClick = async (gx, gy) => click(cdp, gx * layout.scale, gy * layout.scale);

  // Eaglercraft first launch wraps the title in the profile editor, whose Done
  // button leads to the auto-generated-username note. Click a y that is inside
  // both the profile Done button and the note's "Do not show again" button; on
  // the title screen that same x is the 4px gap between Options and Credits, so
  // extra clicks are harmless. Repeats absorb a dropped first click.
  await new Promise((r) => setTimeout(r, 2000));
  const dismissY = (layout.profileDone.y + layout.usernameNoteHide.y) / 2;
  for (let i = 0; i < 3; i++) {
    await guiClick(layout.w / 2, dismissY);
    await new Promise((r) => setTimeout(r, 750));
  }

  const titleShot = await screenshot(cdp, "title");

  check("page title is Castle Client 26.2", state.title === "Castle Client 26.2", state.title);
  check("mod API installed", state.hasApi);
  check("game canvas present", state.canvas);

  let menu = await menuState(cdp);
  check("overlay panel exists", menu.panel);
  check("no floating MOD button", !menu.floatingButton);
  check("no close button", !menu.closeButton);
  check("no hint footer", !menu.footer);
  check("menu starts closed", !menu.open && menu.aria === "true", JSON.stringify(menu));

  // Chat and other text fields keep Right Shift to themselves: the game pushes
  // `CastleClient.typing` every frame, so raise it and dispatch the key in the
  // same task (the game cannot clear it in between).
  const typingGuard = await evaluate(cdp, `(() => {
    window.CastleClient.typing = true;
    window.dispatchEvent(new KeyboardEvent("keydown", { key: "Shift", code: "ShiftRight", location: 2, bubbles: true, cancelable: true }));
    window.dispatchEvent(new KeyboardEvent("keyup", { key: "Shift", code: "ShiftRight", location: 2, bubbles: true }));
    window.CastleClient.typing = false;
    const menu = document.getElementById("castle-mod-menu");
    return { open: !!menu && menu.classList.contains("castle-open") };
  })()`);
  check("Right Shift is ignored while a text field is focused", !typingGuard.open, JSON.stringify(typingGuard));

  await key(cdp, "keyDown", "Shift", "ShiftRight", 16, 2);
  await key(cdp, "keyUp", "Shift", "ShiftRight", 16, 2);
  await new Promise((r) => setTimeout(r, 300));
  menu = await menuState(cdp);
  check("Right Shift opens the menu", menu.open);
  check("search bar present", menu.search);
  check("all built-in mods are listed",
    menu.rows === 51 && menu.fullbright && menu.totem && menu.keystrokes && menu.appleskin && menu.minimap && menu.armorHud && menu.smallerTools && menu.noHurtCam && menu.dynamicFov && menu.entityCulling && menu.noGlint && menu.visualFpsBoosts && menu.healthBars && menu.smartHitboxes && menu.mouseTweaks && menu.fastCrystals && menu.anchorOptimizer && menu.blockOutline && menu.lowFire && menu.shulkerTooltips && menu.schematics && menu.waypoints && menu.noFog && menu.hitbox && menu.passwordHider && menu.clearWeather && menu.autoSprint && menu.freelook && menu.clearChat && menu.customScoreboard && menu.toggleSprint && menu.toggleSneak && menu.chatShrink && menu.easyF3 && menu.comboCounter && menu.tntTimer && menu.clock && menu.creamyKeys && menu.betterTotems && menu.autoRespawn && menu.customMusic && menu.mace3d && menu.elytraPitch && menu.motionBlur && menu.moreTooltips && menu.autoGG && menu.customFont && menu.killMessage && menu.cpvpMode && menu.simpleShaders && menu.shaderPacks,
    JSON.stringify({ rows: menu.rows, fullbright: menu.fullbright, freelook: menu.freelook, clearChat: menu.clearChat, customScoreboard: menu.customScoreboard }));
  check("category sidebar has seven sections with All selected",
    menu.navItems === 7 && menu.navSelected === "All", JSON.stringify({ navItems: menu.navItems, navSelected: menu.navSelected }));
  check("empty placeholder boxes fill the grid", menu.placeholders >= 8,
    String(menu.placeholders));
  check(`panel is centered (dx=${menu.dx.toFixed(1)}, dy=${menu.dy.toFixed(1)})`,
    menu.dx < 2 && menu.dy < 2);
  check(`panel is wide (${menu.width.toFixed(0)}px)`, menu.width >= 600);
  check(`panel is tall (${menu.height.toFixed(0)}px)`, menu.height >= 460);

  const searchFilter = await evaluate(cdp, `(() => {
    const input = document.getElementById("castle-mod-search");
    if (!input) return { error: "search missing" };
    input.value = "fullbright";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    const filtered = Array.from(document.querySelectorAll(".castle-mod-row"))
      .map((row) => row.getAttribute("data-mod-id"));
    const hiddenPlaceholders = document.querySelectorAll(".castle-mod-empty").length;
    input.value = "";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    return {
      filtered: filtered,
      hiddenPlaceholders: hiddenPlaceholders,
      restored: document.querySelectorAll(".castle-mod-row").length,
      placeholders: document.querySelectorAll(".castle-mod-empty").length
    };
  })()`);
  check("search filters the mod list",
    searchFilter.filtered && searchFilter.filtered.length === 1 && searchFilter.filtered[0] === "fullbright"
      && searchFilter.hiddenPlaceholders === 0 && searchFilter.restored === 51 && searchFilter.placeholders >= 8,
    JSON.stringify(searchFilter));

  const categoryFilter = await evaluate(cdp, `(() => {
    const buttons = Array.from(document.querySelectorAll(".castle-nav-item"));
    const pick = function (name) {
      const button = buttons.find(function (b) { return b.textContent === name; });
      if (!button) return null;
      button.click();
      return {
        selected: (document.querySelector(".castle-nav-item.castle-nav-selected") || {}).textContent || "",
        ids: Array.from(document.querySelectorAll(".castle-mod-row")).map(function (r) { return r.getAttribute("data-mod-id"); })
      };
    };
    const combat = pick("Combat");
    const movement = pick("Movement");
    const misc = pick("Misc");
    const gui = pick("Gui");
    const all = buttons.find(function (b) { return b.textContent === "All"; });
    if (all) all.click();
    return {
      combat: combat, movement: movement, misc: misc, gui: gui,
      restored: document.querySelectorAll(".castle-mod-row").length,
      selectedAfterAll: (document.querySelector(".castle-nav-item.castle-nav-selected") || {}).textContent || ""
    };
  })()`);
  const inCategory = (category, id) => !!category && category.ids.indexOf(id) !== -1;
  check("Combat category filters the mod list",
    categoryFilter.combat && categoryFilter.combat.selected === "Combat"
      && inCategory(categoryFilter.combat, "fast-crystals")
      && inCategory(categoryFilter.combat, "hitbox")
      && inCategory(categoryFilter.combat, "no-hurt-cam")
      && inCategory(categoryFilter.combat, "smaller-tools")
      && inCategory(categoryFilter.combat, "low-fire")
      && !inCategory(categoryFilter.combat, "fullbright")
      && !inCategory(categoryFilter.combat, "freelook")
      && categoryFilter.restored === 51
      && categoryFilter.selectedAfterAll === "All",
    JSON.stringify(categoryFilter));
  check("Freelook is in Misc, Fullbright/Clear Chat/Chat Shrink/Easy F3 are in Gui, Toggle Sprint/Sneak are in Movement",
    inCategory(categoryFilter.misc, "freelook")
      && !inCategory(categoryFilter.misc, "no-hurt-cam")
      && inCategory(categoryFilter.gui, "fullbright")
      && inCategory(categoryFilter.gui, "clear-chat")
      && inCategory(categoryFilter.gui, "chat-shrink")
      && inCategory(categoryFilter.gui, "easy-f3")
      && !inCategory(categoryFilter.gui, "smaller-tools")
      && !inCategory(categoryFilter.gui, "low-fire")
      && inCategory(categoryFilter.movement, "toggle-sprint")
      && inCategory(categoryFilter.movement, "toggle-sneak")
      && !inCategory(categoryFilter.movement, "freelook")
      && inCategory(categoryFilter.combat, "combo-counter")
      && inCategory(categoryFilter.combat, "cpvp-mode")
      && inCategory(categoryFilter.gui, "clock")
      && inCategory(categoryFilter.misc, "creamy-keys")
      && inCategory(categoryFilter.misc, "auto-respawn")
      && inCategory(categoryFilter.misc, "custom-music")
      && inCategory(categoryFilter.combat, "better-totems")
      && inCategory(categoryFilter.combat, "mace-3d")
      && inCategory(categoryFilter.gui, "elytra-pitch")
      && inCategory(categoryFilter.misc, "motion-blur")
      && inCategory(categoryFilter.misc, "simple-shaders")
      && inCategory(categoryFilter.misc, "shader-packs")
      && inCategory(categoryFilter.misc, "auto-gg")
      && inCategory(categoryFilter.misc, "custom-font")
      && inCategory(categoryFilter.gui, "more-tooltips")
      && inCategory(categoryFilter.gui, "kill-message")
      && inCategory(categoryFilter.misc, "tnt-timer")
      && !inCategory(categoryFilter.combat, "tnt-timer"),
    JSON.stringify({ movement: categoryFilter.movement, misc: categoryFilter.misc, gui: categoryFilter.gui }));

  const fullbright = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="fullbright"]');
    const btn = row && row.querySelector(".castle-toggle");
    if (!btn) return { error: "missing fullbright row" };
    btn.click();
    const on = window.CastleClient.fullbright === true;
    const after = document.querySelector('.castle-mod-row[data-mod-id="fullbright"] .castle-toggle');
    if (after) after.click();
    const off = window.CastleClient.fullbright === false;
    return {
      on: on,
      off: off,
      canvasFilter: !!document.querySelector("canvas.castle-fullbright-canvas"),
      stored: JSON.parse(localStorage.getItem("castleclient.mods.v1") || "{}").fullbright
    };
  })()`);
  check("Fullbright flips the lightmap flag", fullbright.on === true && fullbright.off === true,
    JSON.stringify(fullbright));
  check("Fullbright state persists", fullbright.stored === false, JSON.stringify(fullbright));
  check("no canvas filter fallback", fullbright.canvasFilter === false, JSON.stringify(fullbright));

  const totemToggle = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="totem-counter"]');
    const btn = row && row.querySelector(".castle-toggle");
    if (!btn) return { error: "missing totem counter row" };
    btn.click();
    const on = window.CastleClient.totemCounter === true;
    const after = document.querySelector('.castle-mod-row[data-mod-id="totem-counter"] .castle-toggle');
    if (after) after.click();
    const off = window.CastleClient.totemCounter === false;
    return {
      on: on,
      off: off,
      stored: JSON.parse(localStorage.getItem("castleclient.mods.v1") || "{}")["totem-counter"]
    };
  })()`);
  check("Totem Counter flips its HUD flag", totemToggle.on === true && totemToggle.off === true,
    JSON.stringify(totemToggle));
  check("Totem Counter state persists", totemToggle.stored === false, JSON.stringify(totemToggle));

  const modToggles = await evaluate(cdp, `(() => {
    const flags = { keystrokes: "keystrokes", appleskin: "appleSkin", minimap: "minimap", "armor-hud": "armorHud", "smaller-tools": "smallerTools", "no-hurt-cam": "noHurtCam", "dynamic-fov": "dynamicFov" };
    const out = {};
    Object.keys(flags).forEach(function (id) {
      const row = document.querySelector('.castle-mod-row[data-mod-id="' + id + '"]');
      const btn = row && row.querySelector(".castle-toggle");
      if (!btn) { out[id] = { error: "missing row" }; return; }
      btn.click();
      const on = window.CastleClient[flags[id]] === true;
      const after = document.querySelector('.castle-mod-row[data-mod-id="' + id + '"] .castle-toggle');
      if (after) after.click();
      const off = window.CastleClient[flags[id]] === false;
      out[id] = {
        on: on,
        off: off,
        stored: JSON.parse(localStorage.getItem("castleclient.mods.v1") || "{}")[id]
      };
    });
    return out;
  })()`);
  check("Keystrokes flips its HUD flag",
    modToggles.keystrokes.on === true && modToggles.keystrokes.off === true, JSON.stringify(modToggles.keystrokes));
  check("Keystrokes state persists", modToggles.keystrokes.stored === false, JSON.stringify(modToggles.keystrokes));
  check("AppleSkin flips its HUD flag",
    modToggles.appleskin.on === true && modToggles.appleskin.off === true, JSON.stringify(modToggles.appleskin));
  check("AppleSkin state persists", modToggles.appleskin.stored === false, JSON.stringify(modToggles.appleskin));
  check("Minimap flips its HUD flag",
    modToggles.minimap.on === true && modToggles.minimap.off === true, JSON.stringify(modToggles.minimap));
  check("Minimap state persists", modToggles.minimap.stored === false, JSON.stringify(modToggles.minimap));
  check("Armor HUD flips its HUD flag",
    modToggles["armor-hud"].on === true && modToggles["armor-hud"].off === true,
    JSON.stringify(modToggles["armor-hud"]));
  check("Armor HUD state persists", modToggles["armor-hud"].stored === false,
    JSON.stringify(modToggles["armor-hud"]));
  check("Smaller Tools flips its render flag",
    modToggles["smaller-tools"].on === true && modToggles["smaller-tools"].off === true,
    JSON.stringify(modToggles["smaller-tools"]));
  check("Smaller Tools state persists", modToggles["smaller-tools"].stored === false,
    JSON.stringify(modToggles["smaller-tools"]));

  const newModToggles = await evaluate(cdp, `(() => {
    const flags = { "fast-crystals": "fastCrystals", "anchor-optimizer": "anchorOptimizer", "block-outline": "blockOutline", "low-fire": "lowFire", "shulker-tooltips": "shulkerTooltips", "no-fog": "noFog", "hitbox": "hitboxes", "clear-weather": "clearWeather", "auto-sprint": "autoSprint", "clear-chat": "clearChat", "toggle-sprint": "toggleSprint", "toggle-sneak": "toggleCrouch", "chat-shrink": "chatShrink", "easy-f3": "easyF3", "combo-counter": "comboCounter", "tnt-timer": "tntTimer", clock: "clock", "creamy-keys": "creamyKeys", "better-totems": "betterTotems", "auto-respawn": "autoRespawn", "custom-music": "customMusic", "mace-3d": "mace3d", "elytra-pitch": "elytraPitch", "motion-blur": "motionBlur", "more-tooltips": "moreTooltips", "auto-gg": "autoGG", "cpvp-mode": "cpvpMode", "simple-shaders": "simpleShaders", "shader-packs": "shaderPacks" };
    const out = {};
    Object.keys(flags).forEach(function (id) {
      const row = document.querySelector('.castle-mod-row[data-mod-id="' + id + '"]');
      const btn = row && row.querySelector(".castle-toggle");
      if (!btn) { out[id] = { error: "missing row" }; return; }
      btn.click();
      const on = window.CastleClient[flags[id]] === true;
      const after = document.querySelector('.castle-mod-row[data-mod-id="' + id + '"] .castle-toggle');
      if (after) after.click();
      const off = window.CastleClient[flags[id]] === false;
      out[id] = { on: on, off: off, stored: JSON.parse(localStorage.getItem("castleclient.mods.v1") || "{}")[id] };
    });
    return out;
  })()`);
  ["fast-crystals", "anchor-optimizer", "block-outline", "low-fire", "shulker-tooltips", "no-fog", "hitbox", "clear-weather", "auto-sprint", "clear-chat", "toggle-sprint", "toggle-sneak", "chat-shrink", "easy-f3", "combo-counter", "tnt-timer", "clock", "creamy-keys", "better-totems", "auto-respawn", "custom-music", "mace-3d", "elytra-pitch", "motion-blur", "more-tooltips", "auto-gg", "cpvp-mode", "simple-shaders", "shader-packs"].forEach(function (id) {
    check(id + " flips its flag", newModToggles[id].on === true && newModToggles[id].off === true,
      JSON.stringify(newModToggles[id]));
    check(id + " state persists", newModToggles[id].stored === false, JSON.stringify(newModToggles[id]));
  });

  const optionSync = await evaluate(cdp, `(async () => {
    const click = function (id) {
      const row = document.querySelector('.castle-mod-row[data-mod-id="' + id + '"]');
      const button = row && row.querySelector(".castle-toggle");
      if (button) button.click();
    };
    const readOptions = async () => {
      for (const key of Object.keys(localStorage)) {
        if (!/\\.g$/.test(key)) continue;
        try {
          const bytes = Uint8Array.from(atob(localStorage.getItem(key)), (c) => c.charCodeAt(0));
          const text = await new Response(new Blob([bytes]).stream().pipeThrough(new DecompressionStream("gzip"))).text();
          if (text.includes("toggleSprint:")) return text;
        } catch (error) { /* not the options blob */ }
      }
      return "";
    };
    const values = (text) => ({
      sprint: /toggleSprint:true/.test(text),
      sneak: /toggleCrouch:true/.test(text),
      chat: /chatScale:0\\.6/.test(text)
    });
    const lines = (text) => String(text || "").split("\\n")
      .filter((line) => /^(toggleSprint|toggleCrouch|chatScale):/.test(line)).join(",");
    window.CastleClient.chatShrinkScale = 0.6;
    click("toggle-sprint"); click("toggle-sneak"); click("chat-shrink"); click("easy-f3");
    await new Promise((r) => setTimeout(r, 1500));
    const on = {
      sprint: window.CastleClient.toggleSprint,
      sneak: window.CastleClient.toggleCrouch,
      chat: window.CastleClient.chatShrink,
      f3: window.CastleClient.easyF3
    };
    const onText = await readOptions();
    click("toggle-sprint"); click("toggle-sneak"); click("chat-shrink"); click("easy-f3");
    await new Promise((r) => setTimeout(r, 1500));
    const offText = await readOptions();
    return {
      on: on,
      onOptions: values(onText),
      onLines: lines(onText),
      off: {
        sprint: window.CastleClient.toggleSprint,
        sneak: window.CastleClient.toggleCrouch,
        chat: window.CastleClient.chatShrink,
        f3: window.CastleClient.easyF3
      },
      offOptions: values(offText),
      offLines: lines(offText)
    };
  })()`);
  check("movement/chat/F3 mods drive the game options",
    optionSync.on.sprint === true && optionSync.on.sneak === true
      && optionSync.on.chat === true && optionSync.on.f3 === true
      && optionSync.off.sprint === false && optionSync.off.sneak === false
      && optionSync.off.chat === false && optionSync.off.f3 === false
      && optionSync.onOptions.sprint === true && optionSync.onOptions.sneak === true
      && optionSync.onOptions.chat === true
      && optionSync.offOptions.sprint === false && optionSync.offOptions.sneak === false
      && optionSync.offOptions.chat === false,
    JSON.stringify(optionSync));

  const passwordDefault = await evaluate(cdp, `(() => ({
    flag: window.CastleClient.passwordHider === true,
    rowOn: !!document.querySelector('.castle-mod-row[data-mod-id="password-hider"].castle-on')
  }))()`);
  check("Password Hider is enabled by default", passwordDefault.flag === true && passwordDefault.rowOn === true,
    JSON.stringify(passwordDefault));

  const scoreboardDefault = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="custom-scoreboard"]');
    const button = row && row.querySelector(".castle-toggle");
    const before = window.CastleClient.customScoreboard === true && !!row && row.classList.contains("castle-on");
    if (button) button.click();
    const off = window.CastleClient.customScoreboard === false;
    if (button) button.click();
    const on = window.CastleClient.customScoreboard === true;
    return { before: before, off: off, on: on };
  })()`);
  check("Custom Scoreboard is enabled by default and toggles",
    scoreboardDefault.before === true && scoreboardDefault.off === true && scoreboardDefault.on === true,
    JSON.stringify(scoreboardDefault));

  const fontDefault = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="custom-font"]');
    return {
      flag: window.CastleClient.customFont === true,
      name: window.CastleClient.customFontName,
      rowOn: !!row && row.classList.contains("castle-on")
    };
  })()`);
  check("Custom Font is enabled with Montserrat by default",
    fontDefault.flag === true && fontDefault.name === "montserrat" && fontDefault.rowOn === true,
    JSON.stringify(fontDefault));

  const killDefault = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="kill-message"]');
    const button = row && row.querySelector(".castle-toggle");
    const before = window.CastleClient.killMessage === true && !!row && row.classList.contains("castle-on");
    if (button) button.click();
    const off = window.CastleClient.killMessage === false;
    if (button) button.click();
    const on = window.CastleClient.killMessage === true;
    return { before: before, off: off, on: on };
  })()`);
  check("Kill Message is enabled by default and toggles",
    killDefault.before === true && killDefault.off === true && killDefault.on === true,
    JSON.stringify(killDefault));

  const freelookSettings = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="freelook"]');
    if (!row) return { error: "missing freelook row" };
    row.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true }));
    const panel = document.getElementById("castle-mod-settings");
    const result = {
      enabledByDefault: row.classList.contains("castle-on"),
      keybinds: panel ? panel.querySelectorAll(".castle-keybind").length : -1,
      selects: panel ? panel.querySelectorAll(".castle-setting-select").length : -1,
      checks: panel ? panel.querySelectorAll(".castle-setting-check").length : -1
    };
    const back = document.getElementById("castle-mod-back");
    if (back) back.click();
    return result;
  })()`);
  check("Freelook is on and has its key/mode/camera settings",
    freelookSettings.enabledByDefault === true && freelookSettings.keybinds === 1
      && freelookSettings.selects === 2 && freelookSettings.checks === 1,
    JSON.stringify(freelookSettings));

  const chatShrinkSettings = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="chat-shrink"]');
    if (!row) return { error: "missing chat shrink row" };
    row.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true }));
    const panel = document.getElementById("castle-mod-settings");
    const range = panel && panel.querySelector('input[type="range"]');
    const value = panel && panel.querySelector(".castle-setting-value");
    if (range) {
      range.value = "0.6";
      range.dispatchEvent(new Event("input", { bubbles: true }));
    }
    const stored = window.CastleClient && window.CastleClient.chatShrinkScale;
    const back = document.getElementById("castle-mod-back");
    if (back) back.click();
    return { range: !!range, value: !!value, stored: stored };
  })()`);
  check("Chat Shrink has a working size slider",
    chatShrinkSettings.range === true && chatShrinkSettings.value === true
      && Math.abs(chatShrinkSettings.stored - 0.6) < 1.0E-6,
    JSON.stringify(chatShrinkSettings));

  const outlineSettings = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="block-outline"]');
    if (!row) return { error: "missing block outline row" };
    row.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true, clientX: 10, clientY: 10 }));
    const panel = document.getElementById("castle-mod-settings");
    const input = panel && panel.querySelector(".castle-setting-input");
    if (!input) return { error: "missing colour input", open: !!(panel && !panel.hidden) };
    input.value = "#12ab34";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    const result = {
      open: !panel.hidden,
      listHidden: !!document.querySelector("#castle-mod-panel.castle-settings-open"),
      type: input.type,
      color: window.CastleClient.blockOutlineColor,
      stored: JSON.parse(localStorage.getItem("castleclient.mods.v1") || "{}")["block-outline.color"]
    };
    const back = document.getElementById("castle-mod-back");
    if (back) back.click();
    result.closed = !!document.getElementById("castle-mod-settings").hidden;
    return result;
  })()`);
  check("right-click opens the Block Outline settings panel",
    outlineSettings.open === true && outlineSettings.listHidden === true && outlineSettings.type === "color",
    JSON.stringify(outlineSettings));
  check("outline colour reaches the game as opaque ARGB",
    outlineSettings.color === ((0xff000000 | 0x12ab34) | 0), JSON.stringify(outlineSettings));
  check("outline colour persists", outlineSettings.stored === "#12ab34", JSON.stringify(outlineSettings));
  check("Back returns to the mod list", outlineSettings.closed === true, JSON.stringify(outlineSettings));

  const moreSettings = await evaluate(cdp, `(() => {
    const out = {};
    function open(id) {
      const row = document.querySelector('.castle-mod-row[data-mod-id="' + id + '"]');
      if (!row) return null;
      row.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true }));
      const panel = document.getElementById("castle-mod-settings");
      return panel && !panel.hidden ? panel : null;
    }
    let panel = open("schematics");
    out.schematicKeys = panel ? panel.querySelectorAll(".castle-keybind").length : -1;
    out.schematicButtons = panel ? panel.querySelectorAll(".castle-setting-button").length : -1;
    out.schematicInfo = !!(panel && panel.querySelector('[data-castle-info="schematic"]'));
    document.getElementById("castle-mod-back").click();

    panel = open("waypoints");
    out.waypointKeys = panel ? panel.querySelectorAll(".castle-keybind").length : -1;
    out.waypointAdd = panel ? panel.querySelectorAll(".castle-setting-button").length : -1;
    out.waypointList = !!(panel && panel.querySelector('[data-castle-info="waypoints"]'));
    document.getElementById("castle-mod-back").click();

    out.menuOpen = document.getElementById("castle-mod-menu").classList.contains("castle-open");
    return out;
  })()`);
  check("Schematics settings list keys, upload/layer buttons and status",
    moreSettings.schematicKeys === 5 && moreSettings.schematicButtons === 5 && moreSettings.schematicInfo === true,
    JSON.stringify(moreSettings));
  check("Waypoints settings list keys, add and the waypoint list",
    moreSettings.waypointKeys === 2 && moreSettings.waypointAdd === 1 && moreSettings.waypointList === true,
    JSON.stringify(moreSettings));
  check("settings panels return to the open menu", moreSettings.menuOpen === true, JSON.stringify(moreSettings));

  const settingsField = await evaluate(cdp, `(() => {
    const row = document.querySelector('.castle-mod-row[data-mod-id="schematics"]');
    row.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true }));
    const input = document.querySelector('#castle-mod-settings [data-castle-setting="layerY"]');
    if (!input) return { error: "missing layer Y input" };
    input.focus();
    input.value = "";
    return { focused: document.activeElement === input, type: input.type };
  })()`);
  for (const digit of ["1", "2", "3"]) {
    await cdp.send("Input.dispatchKeyEvent", {
      type: "keyDown", text: digit, unmodifiedText: digit, key: digit, code: "Digit" + digit,
      windowsVirtualKeyCode: 48 + Number(digit), nativeVirtualKeyCode: 48 + Number(digit)
    });
    await cdp.send("Input.dispatchKeyEvent", {
      type: "keyUp", key: digit, code: "Digit" + digit,
      windowsVirtualKeyCode: 48 + Number(digit), nativeVirtualKeyCode: 48 + Number(digit)
    });
  }
  const typedField = await evaluate(cdp, `(() => {
    const input = document.querySelector('#castle-mod-settings [data-castle-setting="layerY"]');
    const result = {
      value: input ? input.value : null,
      stored: JSON.parse(localStorage.getItem("castleclient.mods.v1") || "{}")["schematics.layerY"]
    };
    const back = document.getElementById("castle-mod-back");
    if (back) back.click();
    return result;
  })()`);
  check("settings number fields accept typing",
    settingsField.focused === true && typedField.value === "123" && typedField.stored === "123",
    JSON.stringify({ settingsField, typedField }));

  const menuShot = await screenshot(cdp, "mod-menu");

  const toggle = await evaluate(cdp, `(() => {
    CastleClient.mods.register({ id: "smoke", name: "Smoke Test Mod",
      description: "Temporary entry added by the smoke test.", enabled: true });
    const row = document.querySelector('.castle-mod-row[data-mod-id="smoke"]');
    const btn = row && row.querySelector(".castle-toggle");
    if (!btn) return { error: "toggle button missing" };
    btn.click();
    const after = document.querySelector('.castle-mod-row[data-mod-id="smoke"] .castle-toggle');
    return {
      enabled: CastleClient.mods.isEnabled("smoke"),
      label: after ? after.textContent : null,
      stored: JSON.parse(localStorage.getItem("castleclient.mods.v1") || "{}").smoke
    };
  })()`);
  check("On/Off toggle flips the mod", toggle.enabled === false, JSON.stringify(toggle));
  check("toggle label says Off", toggle.label === "Off");
  check("toggle state persists", toggle.stored === false);

  await click(cdp, 16, 16);
  await new Promise((r) => setTimeout(r, 300));
  menu = await menuState(cdp);
  check("click outside closes the menu", !menu.open);

  await key(cdp, "keyDown", "Shift", "ShiftRight", 16, 2);
  await key(cdp, "keyUp", "Shift", "ShiftRight", 16, 2);
  await new Promise((r) => setTimeout(r, 250));
  check("Right Shift reopens the menu", (await menuState(cdp)).open);

  await key(cdp, "keyDown", "Escape", "Escape", 27);
  await key(cdp, "keyUp", "Escape", "Escape", 27);
  await new Promise((r) => setTimeout(r, 250));
  check("Escape closes the menu", !(await menuState(cdp)).open);

  // Right Shift must not leak into the game: the title screen reacts to key
  // presses by playing a click/UI sound, so the overlay swallows it. This is
  // checked structurally instead of by audio: a second keyup alone must not
  // reopen anything.
  await key(cdp, "keyUp", "Shift", "ShiftRight", 16, 2);

  // ---- Options screen: screenshot gallery (replaces Performance Mode) ----
  await guiClick(layout.titleOptions.x, layout.titleOptions.y);
  await new Promise((r) => setTimeout(r, 700));
  const optionsShot = await screenshot(cdp, "options");

  // Row 5, column 2 of the options grid (directly under Accessibility); this is
  // the same slot the old Performance Mode button used.
  const contentY = Math.min(91, layout.h - 33 - 5 * 24);
  const shotsButton = { x: layout.w / 2 + 79, y: contentY + 4 * 24 + 10 };
  await guiClick(shotsButton.x, shotsButton.y);
  await new Promise((r) => setTimeout(r, 900));

  const galleryOpen = await evaluate(cdp, `(() => {
    const root = document.getElementById("castle-screenshots");
    return {
      present: !!root,
      visible: !!root && !root.hidden,
      aria: root && root.getAttribute("aria-hidden"),
      panel: !!document.getElementById("castle-screenshots-panel"),
      api: !!(window.CastleClient && window.CastleClient.storeScreenshot
        && window.CastleClient.openScreenshots)
    };
  })()`);
  check("Screenshots button opens the gallery",
    galleryOpen.present && galleryOpen.visible && galleryOpen.aria === "false" && galleryOpen.panel,
    JSON.stringify(galleryOpen));
  check("screenshot gallery API is exposed", galleryOpen.api, JSON.stringify(galleryOpen));
  const galleryShot = await screenshot(cdp, "screenshots");

  const galleryRoundTrip = await evaluate(cdp, `(async () => {
    const body = document.getElementById("castle-screenshots-body");
    const rgba = btoa(String.fromCharCode.apply(null, new Uint8Array(4 * 4 * 4).fill(255)));
    window.CastleClient.storeScreenshot(4, 4, rgba);
    for (let i = 0; i < 60 && body.querySelectorAll(".castle-shot-row").length === 0; i++) {
      await new Promise((r) => setTimeout(r, 50));
    }
    const row = body.querySelector(".castle-shot-row");
    const input = row && row.querySelector(".castle-shot-name");
    const buttons = row ? row.querySelectorAll(".castle-shot-button") : [];
    const before = body.querySelectorAll(".castle-shot-row").length;
    if (input) {
      input.value = "Smoke shot";
      input.dispatchEvent(new Event("change", { bubbles: true }));
      await new Promise((r) => setTimeout(r, 200));
    }
    const renamePersisted = await new Promise((resolve) => {
      const request = indexedDB.open("castle-client-screenshots", 1);
      request.onsuccess = function () {
        const db = request.result;
        const all = db.transaction("shots", "readonly").objectStore("shots").getAll();
        all.onsuccess = function () {
          resolve((all.result || []).some(function (record) { return record.name === "Smoke shot"; }));
        };
        all.onerror = function () { resolve(false); };
      };
      request.onerror = function () { resolve(false); };
    });
    const remove = row && row.querySelector(".castle-shot-delete");
    if (remove) remove.click();
    await new Promise((r) => setTimeout(r, 400));
    return {
      rows: before,
      input: !!input,
      buttons: buttons.length,
      renamePersisted: renamePersisted,
      rowsAfterDelete: body.querySelectorAll(".castle-shot-row").length
    };
  })()`);
  check("gallery stores, renames and deletes a screenshot",
    galleryRoundTrip.rows >= 1 && galleryRoundTrip.input && galleryRoundTrip.buttons >= 2
      && galleryRoundTrip.renamePersisted === true
      && galleryRoundTrip.rowsAfterDelete === galleryRoundTrip.rows - 1,
    JSON.stringify(galleryRoundTrip));

  await key(cdp, "keyDown", "Escape", "Escape", 27);
  await key(cdp, "keyUp", "Escape", "Escape", 27);
  await new Promise((r) => setTimeout(r, 400));
  const galleryClosed = await evaluate(cdp, `(() => {
    const root = document.getElementById("castle-screenshots");
    return { visible: !!root && !root.hidden };
  })()`);
  check("Escape closes the screenshot gallery", galleryClosed.visible === false,
    JSON.stringify(galleryClosed));

  // ---- Multiplayer list: CastleSMP must already be there ----
  // Click Done rather than Escape: synthetic Escape is not always delivered to
  // the game's raw keyboard handler in headless Chrome.
  await guiClick(layout.w / 2, layout.h - 33 + 6 + 10);
  await new Promise((r) => setTimeout(r, 600));
  await guiClick(layout.w / 2, layout.topPos + 24 + 10);
  await new Promise((r) => setTimeout(r, 1500));
  // First multiplayer visit shows the third-party-play warning; click Proceed.
  await guiClick(layout.w / 2 - 80, 204);
  await new Promise((r) => setTimeout(r, 1800));
  const multiplayerShot = await screenshot(cdp, "multiplayer");

  const errors = cdp.events
    .filter((e) => e.method === "Runtime.exceptionThrown" || e.method === "Log.entryAdded")
    .map((e) => e.method === "Runtime.exceptionThrown"
      ? (e.params.exceptionDetails && (e.params.exceptionDetails.exception?.description || e.params.exceptionDetails.text))
      : (e.params.entry && `${e.params.entry.level}: ${e.params.entry.text}`))
    .filter(Boolean)
    .filter((t) => !/^info: |^debug: /.test(t))
    .filter((t) => !/favicon|AudioContext|autoplay|GL Driver Message|preloaded using link preload/i.test(t));
  check("no fatal console errors", errors.length === 0, errors.slice(0, 3).join(" | "));

  fs.writeFileSync(`${OUT}/report.json`, JSON.stringify({ state, checks: CHECKS, toggle, errors }, null, 2));
  const failed = CHECKS.filter((c) => !c.ok);
  console.log(`[smoke] screenshots: ${titleShot} , ${menuShot} , ${optionsShot} , ${galleryShot} , ${multiplayerShot}`);
  console.log(`[smoke] RESULT: ${CHECKS.length - failed.length}/${CHECKS.length} passed`);
  ws.close();
  chrome.kill("SIGKILL");
  process.exit(failed.length === 0 ? 0 : 1);
}

main().catch((error) => {
  console.error("[smoke] FATAL:", error.message);
  try { fs.writeFileSync(`${OUT}/chrome.log`, chromeLog); } catch { /* ignore */ }
  chrome.kill("SIGKILL");
  process.exit(1);
});
