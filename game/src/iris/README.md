# Iris 26.2 (vendored common sources)

Source: https://github.com/IrisShaders/iris, branch `26.2`
Commit: see `IRIS_COMMIT.txt`
License: GNU LGPL-3.0 (see `LICENSE`)

Only the `common` module's `main`, `api`, `headers` and `vendored` source
sets are vendored here. Fabric/NeoForge entrypoints are not included.

These sources compile against the game with `:game:compileIrisJava` and are
kept out of the normal `:game:compileJava` path while the runtime hooks are
ported.

Local adaptations (kept intentionally small so upstream can be re-synced):

- `net/irisshaders/iris/BuildConfig.java` is a hand-written stand-in for the
  Gradle-generated class.
- `mixinterface/CustomPass` extends `com.mojang.blaze3d.systems.CustomPass`,
  the bridge interface added to the game.
- `shadows/ShadowRenderer` uses the six-component `ChunkSectionsToRender`
  constructor exposed by this game tree.
- `mixin/MixinRenderPass3` casts the game's `CustomPass` back to Iris's
  interface.
- The Iris access widener is applied directly to the game classes (widened
  visibility for `GlDevice`, `GlRenderPass`, `GlStateManager` state classes,
  `GlProgram`, `RenderSetup`, `RenderType`, sprite internals, etc.).
- `platform/IrisPlatformHelpers` instantiates `CastleIrisPlatform` instead of
  using `ServiceLoader`; the platform bridge supplies the game/config dirs and
  key-binding passthrough.
- Loader-only paths tolerate a missing client/GL context: `StandardMacros`,
  `SamplerLimits`, `FeatureFlags`, `IrisRenderSystem` support probes and
  `Iris.handleException` no longer assume a live renderer.
- `CastleIrisHarness` plus `:game:runIrisHarness` loads a bundled pack through
  the real Iris `ShaderPack`/`ProgramSet` loader as a desktop smoke test.
