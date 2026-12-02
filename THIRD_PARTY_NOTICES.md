# Third-party notices

## Incari Client

The following files are adapted from
[Incari Client](https://github.com/incari-client/incari-client), which is
licensed under the GNU General Public License, version 3, with its Minecraft
linking exception (see Incari's `LICENSE` and `LICENSE-EXCEPTION.txt`):

- `game/src/main/java/net/minecraft/client/castle/optimization/TextLayouts.java`
- `game/src/main/java/net/minecraft/castle/optimization/BlockStateSharing.java`
- `game/src/main/java/net/minecraft/client/castle/optimization/LazyDataFixer.java`
- `game/src/main/java/com/mojang/blaze3d/vertex/VertexMath.java`
- `platform-teavm/src/main/java/net/lax1dude/eaglercraft/v1_8/internal/webgl2/QuadIndices.java`
- `platform-teavm/src/main/java/net/lax1dude/eaglercraft/v1_8/internal/webgl2/DrawRows.java`
- `platform-teavm/src/main/java/net/lax1dude/eaglercraft/v1_8/internal/webgl2/WebGL2MultiDraw.java`
- `game/src/main/java/net/minecraft/client/renderer/MultiDrawTerrain.java` (Castle's
  glue for Incari's ADR 0022 draw-row/multi-draw path)
- `game/src/main/java/net/minecraft/client/castle/font/CastleSmoothFont.java` and
  `CastleFontCmap.java` (smooth TrueType glyph provider and cmap reader)

They correspond to Incari's ADRs 0022 (terrain multi-draw), 0025 (memory diet)
and 0030 (game-side optimizations).

## minecraft-web shader pack compiler

The shader-pack parser and GLSL compiler under
`game/src/main/java/net/minecraft/client/castle/shaderpack/` are adapted from
[chiikabu/minecraft-web](https://github.com/chiikabu/minecraft-web), Copyright
2026 chiikabu, licensed under the Apache License 2.0. The adapted files are
`ShaderPack`, `GlslPreprocessor`, `GlslTranslator`, `GlslFixer`, `PackOptions`,
`PackExpression` and `PackPrograms`, plus the WebGL2 `GlApi` bridge, JSO
extension interfaces and `CastleShaderRuntime`; they are used to validate and
link uploaded packs in this phase.

## ViaVersion / ViaBackwards

The `incari.via` classes under `game/src/main/java/incari/via/` are adapted from
[incari-client](https://github.com/incari-client/incari-client) (GPLv3; see that
repository's licence and ADR 0017). The runtime also depends on
`com.viaversion:viaversion-common` and `com.viaversion:viabackwards-common`,
which are GPLv3. Castle Client's Via mod only enables/disables this background
translation stage; Via remains the work of the ViaVersion authors.

## Iris Shaders (vendored source)

`game/src/iris/java` contains the `common` sources of **Iris Shaders** for
Minecraft 26.2, from https://github.com/IrisShaders/iris (branch `26.2`,
commit in `game/src/iris/IRIS_COMMIT.txt`). Iris is licensed under the GNU
Lesser General Public License v3.0; the full text is in
`game/src/iris/LICENSE`. The sources are compiled by `:game:compileIrisJava`
while the runtime rendering hooks are ported into this game tree. Local
adaptations are listed in `game/src/iris/README.md`.

## Bundled shader packs

The four zips in `shaderpacks/` are third-party shader packs redistributed
unchanged for use with Castle Client's Shader Packs card. They are **not** Castle
Client's work and remain under their authors' licences:

- **Photon** — Copyright © 2021-2025 Benjamin Stott ("SixthSurge").
  See `shaderpacks/` and https://github.com/sixthsurge/photon.
- **Complementary Reimagined** — EminGT / Complementary Development.
  See https://www.complementary.dev/shaders/.
- **MakeUp Ultra Fast** — Javier Garduño (javiergcim), LGPL-3.0.
  See https://github.com/javiergcim/MakeUpUltraFast.
- **Solas Shader** — Septonious. See https://modrinth.com/shader/solas-shader.

See `shaderpacks/CREDITS.md` for the per-pack list.

## Resource and mod ports

- **Mace but 3D** resource pack (MIT): `game/src/main/resources/assets/castle/models/item/mace_in_hand.json`,
  `game/src/main/resources/assets/castle/items/mace_3d.json`, and
  `game/src/main/resources/assets/minecraft/textures/item/mace_in_hand.png` are adapted from
  Volery39's Mace but 3D resource pack.
- **Elytra Pitch** (MIT): `game/src/main/java/net/minecraft/client/castle/elytra/ElytraPitch.java`
  is a Java port of kennethsible's Elytra Pitch HUD and settings.
- **Motion Blur**: `game/src/main/java/net/minecraft/client/castle/motionblur/MotionBlur.java`
  and `game/src/main/resources/assets/castle/shaders/core/motion_blur.fsh` are Castle's
  own frame-blending implementation of the effect popularised by MotionBlur Plus.
- **Visual Ping**: the numeric tab-list latency and colour thresholds in
  `game/src/main/java/net/minecraft/client/castle/ping/VisualPing.java` follow the
  behaviour of SpunkyInsaan's Visual Ping; the implementation is Castle's own.
- **More Tooltips**: `game/src/main/java/net/minecraft/client/castle/tooltip/MoreTooltips.java`
  implements the durability, hunger/saturation, stack-size and repair-cost lines
  associated with More More Tooltips.
- **Montserrat**, **Silkscreen**, **VT323** and **Press Start 2P** font atlases
  under `game/src/main/resources/assets/castle/textures/font/` are generated from
  the Google Fonts releases of those families, licensed under the SIL Open Font
  License 1.1. The license texts are in `licenses/`. The Incari copyright and GPL notice apply to those files. If
this repository is redistributed, Incari's license terms and the GPL's source
requirements should be reviewed with that in mind.
