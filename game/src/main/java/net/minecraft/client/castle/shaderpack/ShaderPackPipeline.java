package net.minecraft.client.castle.shaderpack;

import java.util.HashMap;
import java.util.Map;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import com.mojang.blaze3d.pipeline.RenderTarget;

/**
 * Stage-three beta driver. It feeds the vanilla colour and depth buffers to the
 * pack's prepare/deferred/composite/final chain. The pack's own G-buffer world
 * programs and shadow pass are still being wired; until then the terrain is
 * restored from the vanilla frame and only the pack's sky, atmosphere, clouds,
 * fog, bloom and colour grading run over it.
 */
public final class ShaderPackPipeline {

   public static final ShaderPackPipeline INSTANCE = new ShaderPackPipeline();

   private PackPrograms pack;
   private ShaderPackUniforms uniforms;
   private String targetSpec = "";
   private String[] passSpecs = new String[0];
   private Map<String, byte[]> textures = new HashMap<>();
   private int linkedSignature;
   private boolean warned;
   private boolean lastEnabled;

   private ShaderPackPipeline() {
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
         return false;
      }

      PackPrograms active = ShaderPackManager.activePack();
      if (active == null || active.programs.isEmpty()) {
         return false;
      }

      int signature = 0;
      for (PackPrograms.Program program : active.programs) {
         if (program.gpuProgram != 0) {
            signature = signature * 31 + program.gpuProgram;
         }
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
         this.linkedSignature = signature;
         this.warned = false;
      }
      if (signature == 0) {
         return false;
      }

      Minecraft minecraft = Minecraft.getInstance();
      float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      Map<String, float[]> values = this.uniforms.build(minecraft, minecraft.gameRenderer,
         main.width, main.height, partialTick);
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

   private static String buildTargetSpec(final PackPrograms pack) {
      StringBuilder out = new StringBuilder();
      for (int i = 0; i < pack.directives.formats.length; i++) {
         ShaderPack.BufferSize size = pack.directives.bufferSizes[i];
         boolean relative = size == null || size.relative;
         float width = size == null ? 1.0F : size.width;
         float height = size == null ? 1.0F : size.height;
         boolean clear = Boolean.TRUE.equals(pack.directives.clear[i]);
         boolean mipmap = pack.directives.mipmap[i];
         boolean nearest = pack.directives.nearest[i];
         out.append(i).append(',')
            .append(width).append(',')
            .append(height).append(',')
            .append(relative ? 1 : 0).append(',')
            .append(clear ? 1 : 0).append(',')
            .append(mipmap ? 1 : 0).append(',')
            .append(nearest ? 1 : 0).append(';');
      }
      return out.toString();
   }

   private static String[] buildPassSpecs(final PackPrograms pack) {
      java.util.List<String> passes = new java.util.ArrayList<>();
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
         byte[] data = pack.pack.bytes(path.startsWith("/") ? path : "/" + path);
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
