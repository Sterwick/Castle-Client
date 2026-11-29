# Castle Client 26.2

Kyprix If you see this don't make your own client off this, and only make pull requests on updates your 99.99% sure will work. (Check with AI, thats what I do when I'm also too lazy)

Castle Client is a Castle Client branded build of the Eaglercraft 26.2 (u2) workspace.
The game engine is still Eaglercraft/Minecraft 26.2 — this project changes the
player-facing branding and adds the Castle Client mod-menu overlay.

Some assets were taken from actual open source fabric mods on github.
FINALLY IM FUCKING DONE WITH LITEMATICA

## What was changed (Take this as a summary of the commits that was added before github repo)
(And yes, this summary was made by AI)

| Area | Change |
| --- | --- |
| Title-screen logo | `game/src/main/resources/assets/minecraft/textures/gui/title/minecraft.png` is now the Castle Client logo (1024×340, drawn 256×85). `LogoRenderer` no longer draws the Minecraft/Java Edition logos or the `minceraft` easter egg. |
| Title-screen text | Bottom-left version line reads `Castle Client 26.2`, with `Client by sterwickg` below it. The Eaglercraft Credits screen lists `Made by o_xer` and `Client Made By Sterwickg` in the same aqua style. |
| Splash text | Moved below the taller 3:1 logo (`SplashRenderer`). |
| Menu background | `Panorama.extractRenderState` draws one static, pre-darkened frame (`castle_menu.png`) cover-fitted to the window instead of the vanilla spinning cube-map panorama; the cube-map files stay in the pack but are never rendered, and the Panorama Speed accessibility slider no longer has a visible effect. The source photo is `panorama.png` in the repo root; regenerate the frame with `npm run make:menu-background`, which downsamples to 1920 px wide and multiplies brightness by 0.72. If the packed texture is missing, the client draws a dark fallback gradient instead of the magenta checkerboard. |
| Web shells | `target_teavm/src/web/index.html` and `target_teavm_wasm_gc/src/web/index.html` use Castle Client titles, metadata, favicon, boot logo, countdown text and loading copy. The Mojang red boot stage was removed. |
| Mod menu | A centered, tall overlay injected into both web shells, opened by the **Mods** button directly below **Multiplayer** on the title screen, or by **Right Shift**. It closes with Right Shift, Escape, or a click outside. It has a search bar and a scrollable two-column grid. **Fullbright** bypasses the vanilla gamma clamp in the lightmap renderer, **Totem Counter** draws a totem icon plus your combined totem count in the top-left corner, **Keystrokes** shows animated WASD/space, LMB/RMB CPS and FPS, **AppleSkin** recolours the black outline of the saturated part of the hunger bar to gold and adds food values to tooltips, **Minimap** draws a circular Xaero-style map with coordinates in the top-right corner, **Armor HUD** shows your four armor slots and their durability next to the hotbar, **Smaller Tools** shrinks the item in your first-person hand so it covers less of the screen, **No Hurt Cam** removes the damage camera shake, **Dynamic FOV** lets sprinting and speed effects widen the view (on by default; turn it off to lock the FOV), **Health Indicators** draws hearts above mobs and players for their current health (note: some servers consider health indicators cheating, so check their rules), **Visual FPS Boosts** renders the world at 70% internal resolution and caps far entities, particles and block entities (the largest FPS gain, at the cost of a softer image), **Smart Hitboxes** outlines the entity under the crosshair, **Mouse Tweaks** scroll-to-move works in containers, **Crystal Optimizer** clears a crystal you hit without waiting for the server, **Anchor Optimizer** clears a respawn anchor you detonate without waiting for the server, **Block Outline** draws the block outline in a colour you pick, **Low Fire** lowers the burning overlay, **Shulker Tooltips** shows a shulker box's 9x3 contents in its tooltip, or `Empty` for an empty box, **Schematics** uploads `.litematic`, `.schem` and `.nbt` builds and draws wanted blocks as normal models with a blue outline, plus a verifier and a material list, **Waypoints** is on by default and marks named coloured places with beams, edge arrows and minimap dots, The left sidebar filters the grid into **All, Combat, Movement, Gui, FPS, World and Misc**; enabled cards get a plain green outline and the selected section gets a solid green sliver, with no glow. **Password Hider** is enabled by default and masks text after `/login` or `/register` as `*`, keeping spaces. **Freelook** has key, hold/toggle, camera and invert settings; **Clear Chat** removes the dark box behind chat; **Toggle Sprint** and **Toggle Sneak** flip the game's own Sprint/Sneak: Toggle options from the menu; **Chat Shrink** resizes chat with a slider; **Easy F3** shows or hides the debug overlay; **Combo Counter** counts consecutive entity hits; **CPvP Mode** hides explosion particles for clearer crystal fights; **TNT Timer** shows primed TNT fuses; **Clock** shows overworld time; **Creamy Keys** plays soft keyboard/mouse clicks; **Better Totems** shrinks/fades the totem activation; **3D Mace** uses a held-only 3D mace model; **Elytra Pitch** shows pitch and flight stats with optimal-angle markers; **Shader Packs** loads and validates OptiFine/Iris packs; **Motion Blur** blends frames for smooth camera motion at 35% strength by default; **More Tooltips** adds durability, hunger/saturation, stack size and repair cost lines; **AutoGG** sends a configurable message after game-end messages; **Custom Font** is on by default and swaps the default text font to Montserrat or another bundled face; **Auto Respawn** sends the normal respawn request immediately; **Custom Music** uploads an MP3 and replaces Minecraft music with configurable volume and frequency; **More Chat History** raises the chat/command history cap from 100 to 1000; **WispCraft** toggles Microsoft/cracked identity and opens account settings; **Custom Scoreboard** is on by default and has X/Y offset and scale settings; on CastleSMP with the minimap on it uses scale 0.8 and Y 115. Right-click **Block Outline**, **Freelook**, **Elytra Pitch**, **Motion Blur**, **More Tooltips**, **AutoGG**, **Custom Font**, **Chat Shrink**, **Creamy Keys**, **Better Totems**, **Custom Music**, **Schematics**, **Waypoints** or **Custom Scoreboard** for its settings; right-click **WispCraft** for account actions. The **Zoom** mod is always on and is not listed in the panel: hold **Z** to zoom. Right Shift never opens the panel while a text field has focus, so typing in chat cannot trigger it. |
| Screenshot gallery | The **Screenshots...** button in **Options** (the slot the old Performance Mode button used) opens a Minecraft-styled gallery backed by IndexedDB. Every F2 capture is stored there as a PNG, and each entry can be renamed, downloaded, or deleted. This exists because the web client has no file viewer for its normal screenshot downloads. |
| FPS & TPS counter | The **Show FPS & TPS** video setting (`options.eaglerPerformanceCounters`) now defaults to **off**. Profiles saved by older builds are migrated once on first launch, so their stored `true` no longer turns the overlay on; re-enabling it in **Video Settings** afterwards sticks, because `Options` writes a `castleclient.perfCountersDefaultOff` marker next to it. |
| Community server | `ServerList.ensureCastleSmpAtTop()` guarantees **CastleSMP** (`wss://castlesmp.eagler.host`, EaglerX) is present, unhidden and at index 0. It runs when the multiplayer screen opens and on **Refresh**. Deleting the row keeps it hidden only until one of those happens, so it always comes back at the top. |
| Resource-pack icon | `game/src/main/resources/pack.png` is now the Castle Client castle mark. |
| Audio pack | `npm run make:sounds` uses `wasm-toolchain/make-sounds-epk.js` to pack the 26.2 effects plus a curated background-audio set into `sounds.epk` (about 148 MB). It keeps the main overworld, nether, end and menu music, cave/biome/underwater/weather ambience, and drops music discs and the many one-shot ambient variants. `--all-audio` packs every track instead. Sources are `--source <dir>` or `CASTLE_SOUNDS_SOURCES`; the local default is `wasm-toolchain/audio-extra` plus a 26.2 asset tree. `music.epk` remains a valid empty pack because everything ships in `sounds.epk`. |

## Title screen and asset cache

The title screen is a left-column Castle layout with the normal Singleplayer,
Multiplayer, Mods and Options buttons, a right-hand profile card with the
animated player/cape preview, Edit Profile and Credits, and the version line
reading `Castle Client · Minecraft 26.2`. There is no offline-mode label, no
cosmetics button and no Incari button.

The web build registers `sw.js`, which caches the large static payloads
(`assets.epk`, `sounds.epk`, the Wasm/runtime files and WispCraft) in Cache
Storage on first load. Surge serves the same static tree, so later visits load
from that cache; a new build id names a new cache and removes the old one.

## Background optimizations (ported from Incari)

These run automatically. They have no mod row and no toggle, and they change
only CPU/GPU memory and draw bookkeeping, not movement, combat, reach,
hitboxes, packets or server interaction.

Ported from Incari's ADR 0025 (memory diet) and ADR 0030 (game-side
optimizations):

- **Worker mesher.** Castle already had this before the port: `MeshWorkerRuntime`,
  `MeshWorkerCompiler` and `mesh-worker.wasm` mesh sections off the main thread,
  with a bounded inline path for blocks the player just changed. ADR 0023 is
  therefore already in the build.
- **Terrain multi-draw (ADR 0022).** Where the browser has `WEBGL_multi_draw`,
  solid and cutout sections sharing a vertex heap are submitted with
  `multiDrawElementsWEBGL`: 32-bit sequential quad indices and one draw-row
  uniform block indexed by `gl_DrawID` carry each section's position and fade.
  Translucent sections keep their sorted per-section index buffers and are still
  drawn one at a time. Without the extension, or if the draw-row shader fails to
  compile, the stock terrain pipelines are used automatically. Append
  `?multidraw=off` to the page URL to compare against the stock path.
- **Lazy data fixer.** The data fixer is built on first use instead of at
  start-up. The browser also turns off `CHECK_DATA_FIXER_SCHEMA`, which was
  building every schema since 2013 only to discard the result. Old worlds and
  options still go through the real fixer.
- **Block-state sharing.** Occlusion face arrays and full-block answers are
  shared between states, and sturdy-face answers are computed once per support
  shape instead of once per state. Castle already interned the sturdy-face
  tables; this extends the same idea to the remaining arrays.
- **Text layout cache.** World text, name tags and GUI text reuse their laid-out
  glyphs when the content, position, colour, shadow and background match. It is
  cleared on font reloads and font-option changes, and obfuscated text is never
  cached.
- **Vertex math.** Baked quads reuse two vectors, and glyph transforms use
  fused multiply-adds instead of allocating a vector per vertex.
- **Shared layer array and model-view matrix.** `ChunkSectionLayer.all()` avoids
  cloning the enum array in terrain loops, and all of a frame's terrain uniforms
  share one model-view matrix instead of cloning it per visible section.
- **Terrain draw-list reuse.** The frame's group maps/list objects, section-info
  records, model-view matrix and row buffer are reused, and each section's
  uber-buffer slice is cached until an upload or translucent re-sort invalidates
  it. Building the terrain draw list no longer allocates a section-info record or
  fresh group lists per visible section every frame; the small draw descriptors
  the renderer API still requires are created as before.
- **Single-thread lock elision.** In the browser, `PalettedContainer`'s
  `ThreadingDetector` skips its lock and semaphore: the page's game thread is
  the only thread that can touch that container, and the integrated server runs
  in its own worker with its own objects.
- **Terrain heap and staging sizes** were already reduced and split per layer
  for the web build; those sizes are kept.

The adapted classes are listed in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md);
Incari is GPL-3.0 with a Minecraft linking exception.

Not enabled, because they cannot be copied safely into Castle's 26.2 renderer
without changing the picture or risking a PvP-visible difference:

- **ADR 0030 facing culling, draw-list persistence, animated-sprite culling,
  HUD texture caching and chest baking.** Each depends on Incari's own mesher
  tables, atlas tracking or GUI stratum pipeline. The safe allocation and lock
  parts above are in; the visual-path parts are left on the game's code so the
  rendered frame stays identical.

## Mod menu

The overlay is plain DOM, independent of the game's rendering, so it survives
all web targets. It never steals input unless it is open: Right Shift and Esc
are captured before the game sees them. While the search box is focused, other
keys are stopped before the game's handler so typing does not trigger controls.

The title-screen **Mods** button is a normal Minecraft `Button`, so it lines up
with the other menu buttons at any GUI scale and window size. It only asks the
shell to toggle the overlay through `CastleClientBridge.toggleModMenu()`
(`:platform` no-op, `:platform-teavm` `@JSBody`), the same same-FQN shadowing
pattern the rest of the platform layer uses. The panel is centered and dims the
page behind it; clicking that dimmed area closes it.

The panel is `min(86vh, 760px)` tall, with a search field above a two-column
scrollable grid. There are no placeholder boxes; every slot is a real mod. **Fullbright**, **Totem Counter**, **Keystrokes**,
**AppleSkin**, **Minimap**, **Armor HUD**, **Smaller Tools**, **No Hurt Cam**, **Dynamic FOV**, **Entity Culling**, **No Glint**, **Health Bars**, **Visual FPS Boosts**, **Smart Hitboxes**, **Mouse Tweaks**, **Crystal Optimizer**, **Anchor Optimizer**, **Block Outline**, **Low Fire**, **Shulker Tooltips**, **Schematics**, **Waypoints**, **No Fog**, **Hitbox**, **Password Hider**, **Clear Weather**, **Auto Sprint**, **Freelook**, **Clear Chat**, **Motion Blur**, **More Tooltips**, **AutoGG**, **Custom Font**, **CPvP Mode**, **Shader Packs**, **WispCraft**, **More Chat History** and **Custom Scoreboard** are working mods. **Zoom** is always active and has no row in the panel. Categories place **No Hurt Cam**, **Smaller Tools**
and **Low Fire** in Combat, **Freelook** in Misc, and **Fullbright** and
**Clear Chat** in Gui.

Fullbright toggles `window.CastleClient.fullbright`. The shell seeds that flag
from `localStorage` before the game starts, and the game's lightmap polls it
through `CastleClientBridge.isFullbright()`, raising the brightness factor to
`8.0` — far past the vanilla `0..1` gamma clamp — when it is on. There is no CSS
filter on the canvas, so the real lightmap (including caves) is recomputed.

Totem Counter toggles `window.CastleClient.totemCounter`. `Hud` reads it through
`CastleClientBridge.isTotemCounterEnabled()` and, when on, draws the totem item
icon with the combined count of every totem in the main inventory, hotbar,
equipment slots and offhand on a translucent dark plate in the top-left corner.
It sits directly under the Keystrokes panel when that mod is also on.

Keystrokes toggles `window.CastleClient.keystrokes`. `Hud` reads it through
`CastleClientBridge.isKeystrokesEnabled()` and draws a KeystrokesMod-style panel:
W above A/S/D, a wide space bar, LMB/RMB boxes with live CPS, and an FPS chip.
Key backgrounds and label colors ease toward their pressed state using real
frame time, so the animation is identical at any framerate. CPS counts rising
mouse-button edges in the last second; the click history is a fixed-size ring
buffer, so it never allocates per frame.

AppleSkin toggles `window.CastleClient.appleSkin`. `Hud` reads it through
`CastleClientBridge.isAppleSkinEnabled()` and, over the `saturation / 20` slice
of the 81 px food row, keeps the vanilla hunger icons but draws a cloned sprite
on top, so the black outline of every covered drumstick becomes the saturation
gold instead of gaining an outer halo. The sprite is generated once by
`npm run make:hud-sprites` (`wasm-toolchain/make-hud-sprites.js`): it copies
`food_empty.png` (and the `_hunger` variant), clears every interior pixel that
is not on the 1 px border of the silhouette and recolours the remaining rim. The
vanilla meat highlight stays visible through the hollow interior, and the
partially covered icon at the left edge is clipped with a scissor, so the bar
never looks thick. Both sprites are written to `source/assets/...` and
`game/src/main/resources/...`; re-run the script if the vanilla art or the gold
changes. `ItemStack` also appends `+N hunger` (green) and `+N saturation`
(gold) lines to food tooltips. All flags come from the same `localStorage` map,
so every mod survives a reload.

Minimap toggles `window.CastleClient.minimap`. `Hud` reads it through
`CastleClientBridge.isMinimapEnabled()` and draws a Xaero-style circular map in
the top-right corner: north-up, 128 blocks across at GUI scale 3, with the
player arrow rotating with view yaw, a north marker and an `X/Y/Z` plate
underneath. The first build allocates one 128×128 `NativeImage` backed by a
`DynamicTexture`; afterwards the HUD reuses it and only re-rasterizes when the
player crosses a block boundary (throttled to 250 ms) or every 2 seconds. A
rebuild writes 16 rows per frame and uploads the texture once the whole map is
ready, so the previous map stays visible and no single frame pays for all 16k
columns. Each
texel samples the world-surface block, takes its vanilla `MapColor` and shades
it by the height difference against the west and north neighbours, so cliffs
and hills read as light/dark bands. Unloaded chunks and the outside of the
circle are transparent, with a two-tone beveled frame baked into the texture, so
a frame costs one textured quad plus a handful of triangle-scanline fills.

Armor HUD toggles `window.CastleClient.armorHud`. `Hud` reads it through
`CastleClientBridge.isArmorHudEnabled()` and reproduces the default look of
uku's Armor HUD: a vanilla-hotbar-style strip left of the hotbar with the four
armor slots (helmet, chestplate, leggings, boots) in the mod's `IF_ANY_PRESENT`
mode, so all four slots appear as soon as one piece is worn and missing pieces
show the vanilla empty-slot icon. The item icon keeps its normal durability bar
(and count), the strip is anchored exactly like the mod's default `HOTBAR`/`LEFT`
configuration (7 px gap to the hotbar, shifting left for the offhand slot or the
hotbar attack indicator), and the strip disappears while no armor is worn.
Pieces at or below 10% or 20 points of durability get the mod's 8×8 red warning
badge above the slot, including its default ±2 px random bob; the badge's pixels
are embedded in `Hud`, so the HUD still needs no extra texture assets.

Smaller Tools toggles `window.CastleClient.smallerTools` (card id
`smaller-tools`). `ItemInHandRenderer.renderItem` reads it through
`CastleClientBridge.isSmallerToolsEnabled()` and, for first-person item
contexts only, scales the item pose to `0.75`, then pops that scale before the
caller continues. The empty-hand arm, maps and third-person/entity items are
never scaled.

Crystal Optimizer toggles `window.CastleClient.fastCrystals` (its card id is
`fast-crystals`). `MultiPlayerGameMode.attack` reads it through
`CastleClientBridge.isFastCrystalsEnabled()` and, after the normal attack packet
and swing, removes that end crystal from the client level
with `ClientLevel.removeEntity(id, RemovalReason.DISCARDED)` — the same path the
server's removal packet uses, so a later packet is a no-op. The next placement
ray therefore ignores the crystal you just broke and a new one can go down
immediately. The server still decides the explosion, so damage and knockback are
unchanged; the mod only changes what your client aims at.

Anchor Optimizer toggles `window.CastleClient.anchorOptimizer` (card id
`anchor-optimizer`). After a charged respawn anchor is detonated,
`MultiPlayerGameMode.performUseItemOn` reads
`CastleClientBridge.isAnchorOptimizerEnabled()` and records the anchor position.
`useItemOn` applies that removal with `Level.removeBlock(pos, false)` once the
block-use prediction has closed, so the prediction handler cannot put the
anchor back when the server acknowledges the action. The next placement ray
therefore ignores the anchor you just used and a new one can go down
immediately. Anchors in dimensions where they only set the respawn point
(checked with `EnvironmentAttributes.RESPAWN_ANCHOR_WORKS`) are left in place,
and the server still owns the explosion.

Block Outline toggles `window.CastleClient.blockOutline`. `LevelRenderer.submitBlockOutline`
reads it through `CastleClientBridge.isBlockOutlineEnabled()` and replaces the
vanilla `ARGB.black(102)` outline colour with the opaque ARGB value from
`CastleClientBridge.getCastleBlockOutlineColor()` (`-1` keeps vanilla). The
colour comes from the card's settings panel: right-click the **Block Outline**
row, pick a colour, and the shell stores `block-outline.color` next to the mod
flags and pushes it as `window.CastleClient.blockOutlineColor` both at boot and
on every change. The high-contrast accessibility outline is left alone.

Low Fire toggles `window.CastleClient.lowFire`. `ScreenEffectRenderer.submitFire`
reads it through `CastleClientBridge.isLowFireEnabled()` and moves both
first-person fire quads from `-0.3` to `-0.55` on the Y axis, so the overlay sits
lower on screen and covers less of the view while burning.

Shulker Tooltips toggles `window.CastleClient.shulkerTooltips`. `BlockItem.getTooltipImage`
returns a `ShulkerTooltip` for shulker box items while the mod is on and the
vanilla tooltip display still shows `minecraft:container`; `ClientTooltipComponent`
maps it to `ClientShulkerTooltip`, which draws the 9x3 grid with plain slot fills
and the normal item icons, counts and durability bars. An empty box renders a
single grey `Empty` line instead of the grid. No shulker data is duplicated: the
component is the vanilla `ItemContainerContents`.

Smart Hitboxes toggles `window.CastleClient.smartHitboxes`. When on,
`LevelRenderer.submitCastleSmartHitboxes` reads `Minecraft.crosshairPickEntity`
— the entity vanilla already resolved for the current frame's crosshair pick, so
it is by definition inside vanilla reach — and emits one white cuboid into the
same gizmo pipeline the `F3+B` debug hitboxes use. Only that entity is outlined;
nothing else on screen is annotated, and the vanilla keybind is untouched.

Mouse Tweaks toggles `window.CastleClient.mouseTweaks`. `AbstractContainerScreen`
scrolls the hovered slot by sending a `ContainerInput.QUICK_MOVE` for it, i.e.
exactly the packet a shift-click produces. Doing it through the normal
container-input path keeps the server authoritative; the menu is never edited
client-side, so nothing can desync. Scrolling is ignored while an item is on the
cursor, matching vanilla shift-click rules.

Schematics toggles `window.CastleClient.schematics`. `SchematicManager` reads the
three formats Castle Client supports — Litematica `.litematic` (every region
merged into one box), Sponge/WorldEdit `.schem` versions 1 to 3, and the game's
structure `.nbt` — through `SchematicReader`. Old block states are upgraded with
the game's data fixer, and blocks this version does not have are dropped with a
count in the load message. Pre-1.13 MCEdit `.schematic` files are refused with a
clear message. Palette index 0 means "nothing", so a litematic's area outside
its regions and a structure's void stay empty instead of demanding air. The
schematic is placed with its lowest corner where you stand. Loading is done from
the right-click settings panel with an **Upload...** button; there is no in-game
load key. **K** moves the placed schematic to you, **R** turns it 90° and **X**
unloads it, but **K** and **R** start unbound. The settings panel also has
**Single layer only**, **Layer Y**, and **Layer up**/**Layer down** buttons; the
layer keys (Page Up/Page Down by default) are rebindable. Overlays are
depth-tested, so blocks hidden behind terrain are not drawn. The verifier
compares the world against the file in 16-block sections over several ticks.
Correct blocks and correct air draw no overlay at all. A missing block is rendered
as the wanted block model with a blue outline; neighbouring wanted states are
fed to the model, so stairs, fences and panes connect like they will after
placement. A block where the file explicitly wants air keeps its normal world
model and gets a pink outline; a wrong block keeps its normal world model and
gets a red outline; a same-block wrong state is amber. The old left-side
schematic panel has been removed; loaded-file details and progress stay in the
settings panel.

Waypoints toggles `window.CastleClient.waypoints` and starts enabled. **N** marks
where you stand, **U** opens a list of this world's waypoints, and deaths leave a
red cross that is cleared when you walk back to it. Each waypoint has a stable
id, a name, one of twelve preset colours, an icon, its own show and beam
switches, and is stored per dimension in `EagRuntime` storage
(`castle.waypoints`, v2; v1 saves are read and upgraded) so it survives a reload.
Right-click the card to rebind **N** and **U**, add a waypoint where you stand,
or rename, recolour and delete any waypoint in the list.
Over the world `WaypointManager.render` emits a marker, an optional 40-block
beam and a billboard label with the distance; `extractHud` draws clamped edge
arrows with names for points out of view, and `drawMinimapDots` puts coloured
dots on the Minimap mod when both are on.

The mod menu's Right Shift shortcut is suppressed while a text field has focus.
Every frame `Minecraft.runTick` calls `CastleClientBridge.setCastleTyping`, which
pushes `window.CastleClient.typing` from the current `Screen` (chat, sign/book
editors and any focused `EditBox`/`AbstractTextAreaWidget`), and the web shell
returns early instead of toggling the panel when it sees that flag.

Zoom is always enabled and deliberately absent from the mod menu. `Camera`
polls the **Z** key (GLFW key code 90) while no screen is open and eases the
field of view down to 1/4 of normal over a few frames, then eases back when the
key is released. It only changes the first-person world FOV, so the HUD, third
person and screenshots behave normally.

An empty registry is exposed to future mods:

```js
CastleClient.mods.register({
  id: "example",
  name: "Example Mod",
  description: "Shown in the Castle Client mod menu.",
  enabled: true,
  onToggle(enabled) {
    // Hook the real mod behaviour here.
  }
});
```

Available API:

- `CastleClient.mods.register(mod)` / `unregister(id)`
- `CastleClient.mods.list()`
- `CastleClient.mods.isEnabled(id)` / `setEnabled(id, enabled)`
- `CastleClient.mods.open()` / `close()` / `toggle()` / `isOpen()`
- `castleclient:mod-toggle` window event, `detail = { id, enabled, mod }`

Toggle states are persisted in `localStorage` under `castleclient.mods.v1`.
Built-in mods are installed by the shell on boot; anything registered later is
appended to the same grid.

## Shader Packs

**Shader Packs** is a Misc card that appears only when the page URL includes
`?shaders=on` (append it to the URL). It lists four bundled OptiFine/Iris packs, each
with a **Select** button, top to bottom:

1. **(Recommended, Fast) Photon** — Photon v1.4
2. **(Cool, Average) Complementary** — Complementary Reimagined r5.10
3. **(Lightweight, Fast) Makeup** — MakeUp Ultra Fast 9.6a
4. **(Beautiful, Laggy, Buggy) Solas** — Solas Shader v3.9

You can also upload your own `.zip`; uploaded packs get **Select**, **Rename** and
**Delete** buttons and are named after the zip file you chose. Uploaded packs are
stored in the browser (IndexedDB), so they survive reloads. Pack rendering is
always active: there is no separate test-render or "apply pipeline" checkbox.

When a pack is selected Castle unzips it, reads `shaders.properties`,
`block.properties`, dimension folders and every enabled program, preprocesses and
translates the GLSL to ES 3.00, compiles and links each program on the real WebGL2
context, and reports the pass count, GPU links and errors in the card. When a pass
declares more varying vectors than the WebGL2 minimum, the bridge packs its float
varyings into tightly packed `vec4` arrays and rebuilds them in the fragment
shader; built-in fragment inputs such as `gl_FragCoord` are counted against that
budget too. The heavyweight option-file scan is still skipped.

Section meshes carry the pack's `block.properties` id and the quad face in the
spare high bits of the lightmap coordinate while a pack is active, so
`gbuffers_terrain` receives `mc_Entity`, a face normal and tangent without changing
the 28-byte BLOCK format; vanilla's lightmap sampler masks those bits back off.
Solid, cutout and translucent terrain draws are redirected into the pack's
`colortex` targets and depth buffer, then the pack's `prepare`, `deferred`, cloud,
`composite` and `final` passes shade that real G-buffer. Vanilla entities,
particles and the held item are composited back over the result with a depth test,
so mobs and the hand do not disappear. The pack's custom noise, atmosphere-LUT and
3D worley textures and the Iris camera/time/weather/biome uniforms are supplied.

A real 1024×1024 shadow map is rendered every other frame through the pack's
`shadow_solid`/`shadow_cutout` programs and exposed as `shadowtex0`/`shadowtex1`/
`shadowcolor0`; the pack's `shadowMapResolution` is clamped to 1024 to match.

### ViaVersion and WispCraft

**ViaVersion** runs automatically in the background and has no mod card or
switch. When a server's pinged protocol differs from this client's protocol, it
loads ViaVersion/ViaBackwards on the connector thread and installs the
translation stage on that connection's Netty pipeline.

**WispCraft** is a Misc mod, off by default. Right-click the card and the
normal WispCraft GUI opens. **Add an account** starts Microsoft's device-code
flow and shows the code/link inside that GUI; **Disconnect** is added next to
Remove account and clears the active tokens without deleting the saved account
list. While the mod is on, WISP connections use the signed-in Microsoft profile;
while it is off, they use the cracked/offline name. This build bundles WispCraft
without its global WebSocket replacement, since Castle already has its own Wisp
transport.

### Bundled shader credits

**Castle Client did not make these shaders.** They are bundled unchanged so they
can be selected in-game; all credit belongs to their authors and each pack stays
under its own licence:

| Pack | Author |
| --- | --- |
| Photon | SixthSurge (Benjamin Stott) |
| Complementary Reimagined | EminGT |
| MakeUp Ultra Fast | Javier Garduño (javiergcim) |
| Solas Shader | Septonious |

See `shaderpacks/CREDITS.md` for upstream links. Please support the authors and
do not re-upload their packs as your own work.

The pack reader, GLSL translator and GL bridge are adapted from
[chiikabu/minecraft-web](https://github.com/chiikabu/minecraft-web)
(Apache-2.0; see `THIRD_PARTY_NOTICES.md`).

## Custom Font faces

The **Custom Font** card (Misc, on by default) swaps the default
`minecraft:default` font set at runtime; no resource reload is needed. The card's
select offers **Montserrat** (the default), **Silkscreen**, **VT323**,
**Press Start 2P** or **Vanilla**. Montserrat loads as a real TrueType provider:
the browser gives the font bytes to a `FontFace`, rasterizes each glyph on a 2D
canvas at the current GUI scale, and uploads the anti-aliased coverage to the
game's font atlas. That is the same approach Incari uses, so the default text is
smooth rather than an 8×8 upscale. On a platform without canvas font support it
falls back to a 128×48 bitmap atlas. The other faces remain bitmap atlases in
`assets/castle/textures/font/`; unmapped characters fall through to the vanilla
font and unifont providers, so chat, signs and server symbols keep working. The
fonts are generated from the SIL Open Font License releases of Montserrat,
Silkscreen, VT323 and Press Start 2P; the license texts are in `licenses/`.

## CPvP Mode

**CPvP Mode** is a Combat mod, off by default. While enabled it skips new
explosion-related particle spawns (`explosion_emitter`, `explosion`, `poof`,
`smoke`, `large_smoke`, `white_smoke` and `flash`). It is client-side only:
explosion damage, knockback, sounds, block changes and packets are untouched.
Other effects that use those same generic smoke types are hidden too; campfire-specific smoke types are unaffected.

`KILL` is bold and uses the red gradient from `#FF6666` to `#E2164C`; the player
name is grey and not bold. The message stays for three seconds and fades out over
the last 0.75 s, and another kill replaces it. Turning the card off clears any
message and stops the tracking.

## Always-on HUD features

**Visual Ping** and **Zoom** are always active and have no mod row.

- **Visual Ping** replaces the tab-list signal bars with each player's numeric
  ping, coloured green at 50 ms and below, red at 250 ms and above, with a hue
  sweep between. The tab slot is widened by 40 px so names and scores still fit.
  If every player on the tab list stays at 1 ms or less for three seconds, the
  server is assumed to be blocking latency packets; the numeric display turns
  itself off for that connection and vanilla signal bars return until you
  disconnect or join a new connection. It is read-only HUD information: no
  packets, no gameplay changes.
- **Zoom** holds **Z** for a smooth FOV zoom.

## Always-on engine tuning

Three background optimizations are always enabled and intentionally have no mod
menu switch:

- **Noisium-style noise memo.** `NormalNoise.getValue` keeps a small
  direct-mapped memo of exact coordinate triples, so world generation stops
  re-evaluating noise positions that several density functions request again.
  Keys are raw IEEE bits, so a hit always returns the exact value the regular
  path would have produced.
- **FerriteCore-style block-state dedup.** Block-state face-support tables are
  canonicalized and shared instead of allocating one 18-entry boolean array per
  state. Vanilla already shares property and neighbour tables, so this completes
  the applicable part of FerriteCore for this engine.
- **Lithium-style chunk tick.** `ServerLevel.tickChunk` no longer pushes and
  pops the profiler once per randomly ticking block, which is the dominant cost
  inside that loop in singleplayer. Random positions are still allocated fresh,
  exactly like vanilla, because `randomTick` handlers queue follow-up block and
  fluid ticks whose `ScheduledTick` keeps the `BlockPos` reference; reusing one
  mutable position would corrupt those queued ticks. Only the integrated server
  is affected, so this is a singleplayer win; multiplayer servers tick
  themselves.

## Build

Java 25 and Node are required. `npm install` once for the Brotli decoder.

```sh
# Compile the patched game code only
./gradlew :game:compileJava --console=plain --no-daemon

# Pack the Castle Client resources into assets.epk
./gradlew :target_lwjgl_desktop:buildAssetsEPK --console=plain --no-daemon

# Pack the real sound effects. Point CASTLE_SOUNDS_SOURCES (or --source) at an
# assets/minecraft tree; with no sources it writes a valid empty pack fallback.
npm run make:sounds

# Link the three WASM-GC images
EAGLER_LINK_HEAP_MIB=11264 node wasm-toolchain/link-web-target-standalone.js client
EAGLER_LINK_HEAP_MIB=11264 node wasm-toolchain/link-web-target-standalone.js mesh
node wasm-toolchain/link-server-standalone.js

# Assemble the multi-file website
bash wasm-toolchain/deploy_wasm_web.sh
python3 -m http.server 8000 --directory target_teavm_wasm_gc/build/web
```

Or build the single-file client with `npm run build:single`.

OR (IMPORTANT NOTE FROM STERWICKG HERE) Rebuild using bash rebuild-release.sh
This sometimes fixes corruption

See `GUIDE.md` for the upstream build constraints (roughly 10 GiB of build
memory, 1.5-3 hours for full build with sound).

## Notes

- Minecraft/Mojang assets are not redistributed here; build from the project
  inputs you are entitled to use.
- OptiFine/Iris shaderpacks are supported through the **Shader Packs** card.
  Four packs are bundled in `shaderpacks/`; heavier packs are limited by the
  WebGL2 feature set and by the browser's GPU, not by a missing loader.
- Browsers keep a new `AudioContext` suspended until a user gesture. The web
  shell resumes it on the first click, keypress or touch, so one interaction
  after the game boots is all that is needed to hear the sound effects.
- `receipt.json` and the manifest files belong to the upstream workspace and
  are left untouched so the project can still be reused by the patcher.
