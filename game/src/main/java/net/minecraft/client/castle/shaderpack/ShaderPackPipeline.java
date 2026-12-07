package net.minecraft.client.castle.shaderpack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;

/**
 * Shader-pack driver. It owns the per-pack target/pass specs and routes the
 * vanilla world draws through the pack's G-buffer programs. The pack's
 * prepare/deferred/composite/final chain then runs over those buffers and the
 * result is composited back over vanilla's entities and held item.
 */
public final class ShaderPackPipeline {

   public static final ShaderPackPipeline INSTANCE = new ShaderPackPipeline();

   /** Must match CastleShaderPackPipeline.MAX_PACK_PIXELS (1280x720). */
   private static final long MAX_PACK_PIXELS = 1280L * 720L;

   public static int packWidth(final int width, final int height) {
      return packDimension(width, height, true);
   }

   public static int packHeight(final int width, final int height) {
      return packDimension(width, height, false);
   }

   private static int packDimension(final int width, final int height, final boolean useWidth) {
      long pixels = Math.max(1L, (long)width * (long)height);
      double scale = Math.sqrt((double)MAX_PACK_PIXELS / (double)pixels);
      if (scale > 1.0D) {
         scale = 1.0D;
      }
      return Math.max(1, (int)Math.round((useWidth ? width : height) * scale));
   }

   private PackPrograms pack;
   private ShaderPackUniforms uniforms;
   private String targetSpec = "";
   private String[] passSpecs = new String[0];
   private String[] worldSpecs = new String[0];
   private Map<String, byte[]> textures = new HashMap<>();
   private int linkedSignature;
   private boolean warned;
   private boolean lastEnabled;
   private boolean worldStarted;
   private PackPrograms blockIdPack;
   private byte[] blockIdBytes;
   private int blockIdRows;
   private RenderTarget mainTarget;
   private String lastWorldLine = "";
   private boolean worldThisFrame;

   private ShaderPackPipeline() {
   }

   /**
    * Called after the level extractor but before {@code LevelRenderer.render}.
    * Prepares the pack targets and tells the platform that terrain draws should be
    * redirected into the pack's G-buffer for this frame.
    */
   public boolean beginWorld(final RenderTarget main) {
      this.worldThisFrame = false;
      // Never let a failed begin leave the encoder redirecting terrain into a
      // pack target that no final pass will present this frame.
      this.worldStarted = false;
      CastleShaderRuntime.disablePackWorld();
      boolean enabled = CastleClientBridge.getCastleBoolean("shaderPackPipeline");
      if (!enabled) {
         this.reportWorld("world: pipeline off");
         this.disableWorld();
         this.lastEnabled = false;
         return false;
      }
      this.lastEnabled = true;
      this.mainTarget = main;
      if (main.getColorTexture() == null || !CastleShaderRuntime.available()) {
         this.reportWorld("world: renderer unavailable");
         this.disableWorld();
         return false;
      }

      PackPrograms active = ShaderPackManager.activePack();
      if (active == null || active.programs.isEmpty()) {
         this.reportWorld("world: no pack loaded");
         this.disableWorld();
         return false;
      }
      if (!this.prepare(active)) {
         this.reportWorld("world: post programs not linked");
         this.disableWorld();
         return false;
      }

      boolean terrainLinked = false;
      for (String spec : this.worldSpecs) {
         if (spec.startsWith("solid|")) {
            terrainLinked = true;
            break;
         }
      }
      boolean hasFinal = false;
      for (String spec : this.passSpecs) {
         if (spec.startsWith("final|")) {
            hasFinal = true;
            break;
         }
      }
      if (!terrainLinked) {
         this.reportWorld("world: no terrain program");
         this.disableWorld();
         return false;
      }
      // A missing final pass is not fatal: the platform copies the pack's scene
      // target to the main framebuffer, matching the reference runtime. This
      // keeps terrain lighting visible when only the final program failed.
      if (!hasFinal) {
         this.reportWorld("world: no final pass; copying the pack scene");
      }

      this.updateBlockIds(active);

      Minecraft minecraft = Minecraft.getInstance();
      float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      Map<String, float[]> values = this.uniforms.build(minecraft, minecraft.gameRenderer,
         packWidth(main.width, main.height), packHeight(main.width, main.height), partialTick);
      byte[] blockIds = this.blockIdBytes;
      int blockRows = this.blockIdRows;
      if (blockIds == null) {
         blockIds = ShaderBlockIds.textureBytes();
         blockRows = ShaderBlockIds.textureRows();
      }
      this.worldStarted = CastleShaderRuntime.beginPackWorld(
         main.width, main.height, this.targetSpec, this.passSpecs, this.worldSpecs, values, this.textures,
         blockIds, blockRows, !active.skyBasicDiscards
      );
      this.worldThisFrame = this.worldStarted;
      String platformStatus = CastleShaderRuntime.packWorldStatus();
      this.reportWorld(this.worldStarted ? platformStatus
         : (platformStatus == null || platformStatus.isEmpty()
            ? "world: targets/helpers unavailable" : platformStatus));
      return this.worldStarted;
   }

   public boolean worldThisFrame() {
      return this.worldThisFrame;
   }

   /** Drops all pack-derived state before another pack is loaded (pack-switch OOM). */
   public void release() {
      if (this.pack != null) {
         this.pack.release();
      }
      this.pack = null;
      this.uniforms = null;
      this.textures = new java.util.HashMap<>();
      this.targetSpec = "";
      this.passSpecs = new String[0];
      this.worldSpecs = new String[0];
      this.linkedSignature = 0;
      this.warned = false;
      this.worldStarted = false;
      this.blockIdPack = null;
      this.blockIdBytes = null;
      this.blockIdRows = 0;
      this.lastEnabled = false;
      this.lastWorldLine = "";
   }

   /** Called after opaque terrain, before translucent terrain, while a pack is shading the world. */
   public boolean beforeTranslucent() {
      if (!this.worldStarted || this.mainTarget == null) {
         return false;
      }
      // All opaque terrain has now been recorded, so the shadow map can be
      // rendered once, complete, before the pack's deferred lighting samples it.
      CastleShaderRuntime.runPackShadow();
      return CastleShaderRuntime.beforePackTranslucent(this.mainTarget.getColorTexture(),
         this.mainTarget.width, this.mainTarget.height);
   }

   /** Called after the frame graph, before the held item, to keep entities for compositing. */
   public boolean captureWorldFrame(final RenderTarget main) {
      if (!this.worldStarted || main.getColorTexture() == null || main.getDepthTexture() == null) {
         return false;
      }
      return CastleShaderRuntime.captureWorldFrame(
         main.getColorTexture(), main.getDepthTexture(), main.width, main.height
      );
   }

   public boolean apply(final RenderTarget main) {
      boolean enabled = CastleClientBridge.getCastleBoolean("shaderPackPipeline");
      if (enabled && !this.lastEnabled) {
         CastleShaderRuntime.resetPackPipeline();
         this.pack = null;
         this.linkedSignature = 0;
         this.warned = false;
      }
      this.lastEnabled = enabled;
      if (!enabled || main.getColorTexture() == null || !CastleShaderRuntime.available()) {
         this.disableWorld();
         return false;
      }

      if (this.worldStarted) {
         this.worldStarted = false;
         if (CastleShaderRuntime.renderPackWorld(
               main.getColorTexture(), main.getDepthTexture(), main.width, main.height)) {
            this.reportWorld(CastleShaderRuntime.packWorldStatus());
            return true;
         }
         String failure = CastleShaderRuntime.packWorldStatus();
         this.reportWorld(failure == null || failure.isEmpty()
            ? "world: render did not run" : failure);
         CastleShaderRuntime.disablePackWorld();
      }

      PackPrograms active = ShaderPackManager.activePack();
      if (active == null || active.programs.isEmpty()) {
         this.disableWorld();
         return false;
      }
      if (!this.prepare(active)) {
         this.disableWorld();
         return false;
      }

      // A pack with a terrain program owns the world through the G-buffer path.
      // While its programs/targets are still being prepared, keep vanilla rather
      // than running the post-only beta (which allocated a second full target set
      // and OOM'd on the web build).
      if (active.terrain != null) {
         // Keep whatever beginWorld reported (no terrain / building / helper
         // failure / NaN); overwriting it with "waiting" hid the real cause.
         return false;
      }

      Minecraft minecraft = Minecraft.getInstance();
      float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      Map<String, float[]> values = this.uniforms.build(minecraft, minecraft.gameRenderer,
         packWidth(main.width, main.height), packHeight(main.width, main.height), partialTick);
      boolean drawn = CastleShaderRuntime.renderPack(
         main.getColorTexture(), main.getDepthTexture(), main.width, main.height,
         this.targetSpec, this.passSpecs, values, this.textures
      );
      if (!drawn && !this.warned) {
         this.warned = true;
         System.err.println("[shaderpack] beta pipeline did not draw; keeping the vanilla frame");
      }
      return drawn;
   }

   private boolean prepare(final PackPrograms active) {
      int signature = 0;
      for (PackPrograms.Program program : active.programs) {
         if (program.gpuProgram != 0) {
            signature = signature * 31 + program.gpuProgram;
         }
      }
      for (PackPrograms.Program program : active.worldPrograms.values()) {
         if (program != null && program.gpuProgram != 0) {
            signature = signature * 31 + program.gpuProgram;
         }
      }
      if (active.terrain != null && active.terrain.gpuProgram != 0) {
         signature = signature * 31 + active.terrain.gpuProgram;
      }
      if (active.water != null && active.water.gpuProgram != 0) {
         signature = signature * 31 + active.water.gpuProgram;
      }

      if (this.pack != active) {
         this.pack = active;
         this.uniforms = new ShaderPackUniforms(active);
         this.targetSpec = buildTargetSpec(active);
         this.textures = buildTextures(active);
         this.linkedSignature = 0;
         this.warned = false;
      }
      if (signature != this.linkedSignature) {
         this.passSpecs = buildPassSpecs(active);
         this.worldSpecs = buildWorldSpecs(active);
         this.linkedSignature = signature;
         this.warned = false;
      }
      return signature != 0;
   }

   private void updateBlockIds(final PackPrograms active) {
      if (this.blockIdPack == active && ShaderBlockIds.active) {
         return;
      }
      ShaderBlockIds.build(active.blockProperties, active.log);
      this.blockIdPack = active;
      this.blockIdBytes = ShaderBlockIds.textureBytes();
      this.blockIdRows = ShaderBlockIds.textureRows();
      ShaderBlockIds.active = true;
   }

   private void reportWorld(final String line) {
      String value = line == null ? "" : line;
      if (value.equals(this.lastWorldLine)) {
         return;
      }
      this.lastWorldLine = value;
      System.out.println("[shaderpack] " + value);
      ShaderPackManager.setWorldSuffix(value);
      CastleClientBridge.setShaderPackStatus(ShaderPackManager.status());
   }

   private void disableWorld() {
      this.worldStarted = false;
      CastleShaderRuntime.disablePackWorld();
      if (ShaderBlockIds.active) {
         ShaderBlockIds.active = false;
         ShaderBlockIds.clear();
         this.blockIdPack = null;
      }
   }

   private void rebuildSections() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level != null) {
         minecraft.levelExtractor.allChanged();
      }
   }

   private static String[] buildWorldSpecs(final PackPrograms pack) {
      List<String> out = new ArrayList<>();
      addWorldProgram(out, "solid", pack.worldProgram("gbuffers_terrain_solid"), pack.terrain);
      addWorldProgram(out, "cutout", pack.worldProgram("gbuffers_terrain_cutout"), pack.terrain);
      PackPrograms.Program water = pack.water;
      if (water == null) {
         water = pack.worldProgram("gbuffers_water");
      }
      addWorldProgram(out, "water", water, pack.terrain);
      addWorldProgram(out, "shadow_solid", pack.worldProgram("shadow_solid"), pack.shadow);
      addWorldProgram(out, "shadow_cutout", pack.worldProgram("shadow_cutout"), pack.shadow);
      return out.toArray(new String[0]);
   }

   private static void addWorldProgram(final List<String> out, final String kind,
      final PackPrograms.Program preferred, final PackPrograms.Program fallback) {
      PackPrograms.Program program = preferred != null ? preferred : fallback;
      if (program == null || program.gpuProgram == 0) {
         return;
      }
      StringBuilder buffers = new StringBuilder();
      if (program.drawBuffers != null) {
         for (int i = 0; i < program.drawBuffers.length; i++) {
            if (i > 0) {
               buffers.append(',');
            }
            buffers.append(program.drawBuffers[i]);
         }
      }
      out.add(kind + "|" + program.gpuProgram + "|" + buffers + "|"
         + (program.blend == null ? "" : program.blend) + "|"
         + program.scaleX + "|" + program.scaleY + "|"
         + (program.alphaTest == null ? "" : program.alphaTest));
   }

   private static String buildTargetSpec(final PackPrograms pack) {
      // Allocating all 16 colortex targets at full resolution is ~130 MB of
      // HDR textures before scratch copies; that OOMs the web build while a
      // pack's targets are being created. Only allocate the targets the pack
      // actually writes (drawbuffers) or explicitly configures.
      boolean[] used = new boolean[pack.directives.formats.length];
      used[0] = true;
      java.util.List<PackPrograms.Program> allPrograms = new java.util.ArrayList<>(pack.programs);
      allPrograms.addAll(pack.worldPrograms.values());
      if (pack.terrain != null) allPrograms.add(pack.terrain);
      if (pack.water != null) allPrograms.add(pack.water);
      if (pack.shadow != null) allPrograms.add(pack.shadow);
      for (PackPrograms.Program program : allPrograms) {
         if (program == null || program.drawBuffers == null) continue;
         for (int buffer : program.drawBuffers) {
            if (buffer >= 0 && buffer < used.length) used[buffer] = true;
         }
      }
      for (int i = 0; i < used.length; i++) {
         if (pack.directives.formats[i] != null || pack.directives.bufferSizes[i] != null
               || pack.directives.clear[i] != null || pack.directives.mipmap[i]
               || pack.directives.nearest[i]) {
            used[i] = true;
         }
      }
      StringBuilder out = new StringBuilder();
      for (int i = 0; i < used.length; i++) {
         if (!used[i]) continue;
         ShaderPack.BufferSize size = pack.directives.bufferSizes[i];
         boolean relative = size == null || size.relative;
         float width = size == null ? 1.0F : size.width;
         float height = size == null ? 1.0F : size.height;
         boolean clear = Boolean.TRUE.equals(pack.directives.clear[i]);
         boolean mipmap = pack.directives.mipmap[i];
         boolean nearest = pack.directives.nearest[i];
         String format = pack.directives.formats[i];
         out.append(i).append(',')
            .append(width).append(',')
            .append(height).append(',')
            .append(relative ? 1 : 0).append(',')
            .append(clear ? 1 : 0).append(',')
            .append(mipmap ? 1 : 0).append(',')
            .append(nearest ? 1 : 0).append(',')
            .append(format == null || format.isEmpty() ? "RGBA16F" : format).append(';');
      }
      return out.toString();
   }

   private static String[] buildPassSpecs(final PackPrograms pack) {
      List<String> passes = new ArrayList<>();
      for (PackPrograms.Program program : pack.programs) {
         if (program.gpuProgram == 0) {
            continue;
         }
         StringBuilder buffers = new StringBuilder();
         if (program.drawBuffers != null) {
            for (int i = 0; i < program.drawBuffers.length; i++) {
               if (i > 0) {
                  buffers.append(',');
               }
               buffers.append(program.drawBuffers[i]);
            }
         }
         passes.add(program.name + "|" + program.gpuProgram + "|" + buffers + "|"
            + program.scaleX + "|" + program.scaleY);
      }
      return passes.toArray(new String[0]);
   }

   private static Map<String, byte[]> buildTextures(final PackPrograms pack) {
      Map<String, byte[]> out = new HashMap<>();
      for (Map.Entry<String, String> entry : pack.properties.asMap().entrySet()) {
         String key = entry.getKey();
         if (!key.startsWith("texture.")) {
            continue;
         }
         String rest = key.substring("texture.".length());
         String[] parts = rest.split("\\.");
         String program;
         String sampler;
         if (parts.length == 1) {
            program = "*";
            sampler = parts[0].equals("noise") ? "noisetex" : parts[0];
         } else {
            program = parts[0];
            sampler = parts[1];
         }
         String value = entry.getValue().trim();
         if (value.isEmpty()) {
            continue;
         }
         String[] tokens = value.split("\\s+");
         String path = tokens[0];
         if (path.startsWith("minecraft:")) {
            continue;
         }
         String absolute = path.startsWith("/") ? path : "/" + path;
         byte[] data = pack.textureFiles.get(absolute);
         if (data == null) {
            data = pack.pack.bytes(absolute);
         }
         if (data == null) {
            continue;
         }
         if (tokens.length >= 6 && tokens[1].startsWith("TEXTURE_")) {
            int target = mapTarget(tokens[1]);
            int internal = mapInternal(tokens[2]);
            int width = parseInt(tokens[3], 1);
            int height = parseInt(tokens[4], 1);
            int depth = parseInt(tokens[5], 1);
            int format = tokens.length > 6 ? mapFormat(tokens[6]) : 6408;
            int type = tokens.length > 7 ? mapType(tokens[7]) : 5121;
            String spec = program + "|" + sampler + "|RAW|" + target + "|" + width + "|" + height + "|"
               + depth + "|" + internal + "|" + format + "|" + type;
            out.put(spec, data);
         } else {
            out.put(program + "|" + sampler + "|PNG", data);
         }
      }
      return out;
   }

   private static int mapTarget(final String value) {
      return value.equals("TEXTURE_3D") ? 32879 : 3553;
   }

   private static int mapInternal(final String value) {
      switch (value) {
         case "RGB16F": return 34843;
         case "R8": return 33321;
         case "RGBA16F": return 34842;
         case "RGBA8": return 32856;
         case "RG8": return 33327;
         case "RG16F": return 33327;
         case "R16F": return 33325;
         case "RGBA16": return 32859;
         case "RGB8": return 32849;
         case "R11F_G11F_B10F": return 35898;
         case "R32F": return 33326;
         default: return 32856;
      }
   }

   private static int mapFormat(final String value) {
      switch (value) {
         case "RGB": return 6407;
         case "RGBA": return 6408;
         case "RED": return 6403;
         case "RG": return 33319;
         default: return 6408;
      }
   }

   private static int mapType(final String value) {
      switch (value) {
         case "HALF_FLOAT": return 5131;
         case "FLOAT": return 5126;
         case "UNSIGNED_SHORT": return 5123;
         default: return 5121;
      }
   }

   private static int parseInt(final String value, final int fallback) {
      try {
         return Integer.parseInt(value);
      } catch (NumberFormatException exception) {
         return fallback;
      }
   }
}
