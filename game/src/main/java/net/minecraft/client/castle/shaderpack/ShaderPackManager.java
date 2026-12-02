package net.minecraft.client.castle.shaderpack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

/**
 * Castle Client phase two: the OptiFine/Iris shader-pack loader and GLSL compiler,
 * without a world renderer yet. Packs are uploaded from the shell, unzipped,
 * parsed and every enabled program is preprocessed and translated to GLSL ES
 * 3.00. The settings card reports what loaded and any errors.
 *
 * <p>This uses the pure-Java pack reader and translator adapted from
 * minecraft-web by chiikabu (Apache-2.0; see THIRD_PARTY_NOTICES.md).
 */
public final class ShaderPackManager {

   private static volatile String status = "No shader pack loaded.";
   private static volatile String worldSuffix = "";
   private static volatile boolean busy;
   private static volatile PackPrograms awaitingGpu;
   private static volatile String awaitingBaseStatus = "";
   private static final java.util.Map<String, Integer> GPU_PROGRAMS = new java.util.HashMap<>();
   private static volatile PackPrograms activePack;
   private static volatile PackPrograms loadingPack;
   private static volatile ShaderPack loadingFile;
   private static volatile int loadingIndex;
   private static volatile int loadingTotal;
   private static volatile String loadingBase = "";
   /** New selection made while the previous pack is still loading/compiling. */
   private static volatile String pendingUpload;

   private ShaderPackManager() {
   }

   public static void tick(final Minecraft minecraft) {
      if (loadingPack != null) {
         advanceLoad();
         return;
      }
      if (awaitingGpu != null) {
         compileOneGpuProgram(awaitingGpu);
         return;
      }
      if (busy) {
         // Do not tear down the pack that is still being read/released while its
         // background thread is alive. Remember the newest choice instead.
         String queued = CastleClientBridge.takeShaderPackUpload();
         if (queued != null && !queued.isEmpty()) {
            pendingUpload = queued;
            CastleClientBridge.setShaderPackStatus("Queued next shader pack...");
         }
         return;
      }

      String upload = pendingUpload;
      pendingUpload = null;
      if (upload == null || upload.isEmpty()) {
         upload = CastleClientBridge.takeShaderPackUpload();
      }
      if (upload == null || upload.isEmpty()) {
         return;
      }

      if (upload.startsWith("__clear__")) {
         releaseGpuPrograms();
         status = "No shader pack loaded.";
         CastleClientBridge.setShaderPackStatus(status());
         return;
      }

      // Release the old targets/programs first, then let the background reader
      // allocate the new pack. Starting the new load while the previous pack's
      // GPU targets were still alive was the OOM path when switching shaders.
      releaseGpuPrograms();
      busy = true;
      status = "Reading pack...";
      CastleClientBridge.setShaderPackStatus(status());
      final String selected = upload;
      Util.backgroundExecutor().execute(() -> {
         String result;
         try {
            result = load(selected);
         } catch (Throwable throwable) {
            result = "Shader pack failed: " + throwable;
         }
         status = result;
         busy = false;
         minecraft.execute(() -> CastleClientBridge.setShaderPackStatus(status));
      });
   }

   private static void compileOneGpuProgram(final PackPrograms programs) {
      if (!net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.available()) {
         awaitingGpu = null;
         status = awaitingBaseStatus + "\nGPU bridge unavailable on this backend.";
         CastleClientBridge.setShaderPackStatus(status());
         return;
      }

      List<PackPrograms.Program> all = allGpuPrograms(programs);
      for (PackPrograms.Program program : all) {
         if (!program.gpuTried) {
            program.gpuTried = true;
            program.gpuProgram = program.name.equals("final")
               ? net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.compileFullscreen(
                  program.name, program.vertex, program.fragment)
               : net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.compileProgram(
                  program.name, program.vertex, program.fragment
               );
            if (program.gpuProgram == 0) {
               program.gpuError = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.programLog(0);
            } else {
               GPU_PROGRAMS.put(program.name, program.gpuProgram);
            }
            break;
         }
      }

      int tried = 0;
      int linked = 0;
      for (PackPrograms.Program program : all) {
         if (program.gpuTried) {
            tried++;
            if (program.gpuProgram != 0) {
               linked++;
            }
         }
      }

      if (tried < all.size()) {
         status = awaitingBaseStatus + "\nGPU links: " + linked + "/" + all.size() + "...";
         CastleClientBridge.setShaderPackStatus(status());
         return;
      }

      StringBuilder text = new StringBuilder(awaitingBaseStatus);
      text.append('\n').append("GPU links: ").append(linked).append('/').append(all.size());
      for (PackPrograms.Program program : all) {
         if (program.gpuProgram == 0) {
            text.append('\n').append(program.name).append(": ")
               .append(program.gpuError.isEmpty() ? "link failed" : program.gpuError);
         }
      }
      awaitingGpu = null;
      // The translated sources are only needed for the GPU link. Drop them (and
      // the pack's text cache) so the wasm heap has room for the pack targets.
      for (PackPrograms.Program program : all) {
         if (program.gpuProgram != 0) {
            program.vertex = null;
            program.fragment = null;
         }
      }
      // World programs we do not link yet (entities/hand/particles/...) would
      // otherwise keep their large translated sources for the whole session.
      for (PackPrograms.Program program : programs.worldPrograms.values()) {
         if (program != null) {
            program.vertex = null;
            program.fragment = null;
         }
      }
      status = text.toString();
      CastleClientBridge.setShaderPackStatus(status());
   }

   private static List<PackPrograms.Program> allGpuPrograms(final PackPrograms programs) {
      List<PackPrograms.Program> out = new java.util.ArrayList<>();
      java.util.Set<PackPrograms.Program> seen =
         java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
      for (PackPrograms.Program program : programs.programs) {
         if (program != null && seen.add(program)) {
            out.add(program);
         }
      }
      // Only the world programs this runtime currently draws. Entity/hand/etc.
      // programs are still translated but not linked yet: Photon's versions use
      // signed/unsigned comparisons GLSL ES rejects, and we composite vanilla
      // entities over the pack scene instead.
      String[] used = {
         "gbuffers_terrain", "gbuffers_terrain_solid", "gbuffers_terrain_cutout",
         "gbuffers_water", "shadow", "shadow_solid", "shadow_cutout"
      };
      for (String name : used) {
         PackPrograms.Program program = programs.worldProgram(name);
         if (program != null && seen.add(program)) {
            out.add(program);
         }
      }
      return out;
   }

   public static int finalProgram() {
      Integer program = GPU_PROGRAMS.get("final");
      return program == null ? 0 : program;
   }

   public static PackPrograms activePack() {
      return activePack;
   }

   private static void releaseGpuPrograms() {
      ShaderPackPipeline.INSTANCE.release();
      awaitingGpu = null;
      activePack = null;
      loadingPack = null;
      loadingFile = null;
      loadingIndex = 0;
      loadingTotal = 0;
      loadingBase = "";
      net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.resetPackPipeline();
      for (int program : GPU_PROGRAMS.values()) {
         net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(program);
      }
      GPU_PROGRAMS.clear();
   }

   public static String status() {
      String base = status;
      String suffix = worldSuffix;
      return suffix == null || suffix.isEmpty() ? base : base + "\n" + suffix;
   }

   public static void setWorldSuffix(final String suffix) {
      worldSuffix = suffix == null ? "" : suffix;
   }

   private static String load(final String payload) {
      int tab = payload.indexOf('\t');
      if (tab <= 0) {
         return "Shader pack failed: malformed upload.";
      }

      String name = payload.substring(0, tab);
      byte[] zip;
      try {
         zip = Base64.getDecoder().decode(payload.substring(tab + 1));
      } catch (IllegalArgumentException exception) {
         return "Shader pack failed: invalid upload data.";
      }

      System.out.println("[shaderpack] upload " + name + " (" + zip.length + " bytes)");

      Map<String, byte[]> entries;
      try {
         entries = unzip(zip);
      } catch (IOException exception) {
         return "Shader pack failed: " + exception.getMessage();
      }

      System.out.println("[shaderpack] unzipped " + entries.size() + " entries");
      ShaderPack pack = ShaderPack.fromZipEntries(name, entries);
      if (pack == null) {
         return "Not a shader pack: no shaders/ folder in " + name;
      }
      System.out.println("[shaderpack] pack root recognized");

      // Phase two skips the option-file scan: Photon's 500+ option declarations
      // are the heaviest regex path and are not needed to validate programs yet.
      // Still turn off the expensive features that are broken or unstable in the
      // WebGL2 runtime (screen-space reflection history and temporal blur).
      Map<String, String> options = new HashMap<>();
      String lowerName = name.toLowerCase(java.util.Locale.ROOT);
      if (lowerName.contains("photon")) {
         options.put("ENVIRONMENT_REFLECTIONS", "false");
         options.put("SKY_REFLECTIONS", "false");
         options.put("SHADOW_SSRT", "false");
         options.put("SHADOW_COLOR", "false");
         options.put("SHADOW_VPS", "false");
         options.put("TAA", "false");
         options.put("TAAU", "false");
         options.put("MOTION_BLUR", "false");
         options.put("DOF", "false");
         options.put("FXAA", "false");
         options.put("CLOUDS_TEMPORAL_UPSCALING", "1");
         options.put("ATMOSPHERE_SATURATION_BOOST", "false");
         options.put("PURKINJE_SHIFT", "false");
         options.put("BLOOM", "false");
         options.put("CAS", "false");
         options.put("REFRACTION", "false");
         options.put("WATER_REFRACTION", "false");
      }
      // Parse the pack's option files. The previous phase skipped this to make
      // validation cheaper, but profiles/program conditions in shaders.properties
      // decide whether gbuffers_terrain exists at all (MakeUp/Complementary/Solas
      // reported "no terrain program" without it).
      PackPrograms programs = new PackPrograms(pack, "minecraft:overworld", options);
      System.out.println("[shaderpack] loadBegin");
      programs.loadBegin();
      int total = programs.stepsTotal();
      System.out.println("[shaderpack] loadBegin done, steps=" + total);
      // Translate one pass per tick (reference buildSteps); a blocking loop here
      // stalled the main thread for tens of seconds on Photon.
      loadingFile = pack;
      loadingIndex = 0;
      loadingTotal = total;
      loadingBase = pack.name;
      loadingPack = programs;
      return pack.name + " — translating " + total + " passes...";
   }

   private static void advanceLoad() {
      PackPrograms programs = loadingPack;
      ShaderPack pack = loadingFile;
      if (programs == null) {
         return;
      }
      try {
         if (loadingIndex < loadingTotal) {
            System.out.println("[shaderpack] step " + (loadingIndex + 1) + "/" + loadingTotal);
            programs.loadStep();
            loadingIndex++;
         }
         if (loadingIndex >= loadingTotal) {
            finishLoad(pack, programs);
            return;
         }
         status = loadingBase + "\nTranslating shaders " + loadingIndex + "/" + loadingTotal + "...";
         CastleClientBridge.setShaderPackStatus(status());
      } catch (Throwable throwable) {
         loadingPack = null;
         loadingFile = null;
         loadingIndex = 0;
         loadingTotal = 0;
         status = "Shader pack failed: " + throwable;
         CastleClientBridge.setShaderPackStatus(status());
      }
   }

   private static void finishLoad(final ShaderPack pack, final PackPrograms programs) {
      System.out.println("[shaderpack] compile pass done");
      pack.releaseTextCache();
      pack.releaseFiles();
      awaitingGpu = programs;
      activePack = programs;
      loadingPack = null;
      loadingFile = null;
      loadingIndex = 0;
      loadingTotal = 0;
      loadingBase = "";

      int errors = 0;
      for (PackPrograms.Program program : programs.programs) {
         errors += program.errors.size();
      }

      StringBuilder text = new StringBuilder();
      text.append(pack.name).append(" — ").append(programs.programs.size()).append(" passes, ")
         .append(errors).append(errors == 1 ? " error" : " errors");
      text.append('\n').append("dimension folder: ")
         .append(programs.folder.isEmpty() ? "(root)" : programs.folder);
      if (programs.terrain != null) {
         text.append('\n').append("terrain: ").append(programs.terrain.name);
      }
      if (programs.water != null) {
         text.append('\n').append("water: ").append(programs.water.name);
      }
      if (programs.shadow != null) {
         text.append('\n').append("shadow: ").append(programs.shadow.name);
      }
      if (!programs.unsupported.isEmpty()) {
         text.append('\n').append("not provided: ").append(String.join(", ", programs.unsupported));
      }
      for (PackPrograms.Program program : programs.programs) {
         if (!program.errors.isEmpty()) {
            text.append('\n').append(program.name).append(": ").append(program.errors.get(0));
         }
      }
      text.append('\n').append("options: ").append(programs.optionMacros.size()).append(" declared");
      awaitingBaseStatus = text.toString();
      status = text.toString();
      CastleClientBridge.setShaderPackStatus(status());
   }

   private static Map<String, byte[]> unzip(final byte[] zip) throws IOException {
      Map<String, byte[]> entries = new HashMap<>();
      try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zip))) {
         ZipEntry entry;
         byte[] buffer = new byte[8192];
         while ((entry = input.getNextEntry()) != null) {
            if (entry.isDirectory()) {
               continue;
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            int read;
            while ((read = input.read(buffer)) != -1) {
               output.write(buffer, 0, read);
            }
            entries.put(entry.getName(), output.toByteArray());
         }
      }
      return entries;
   }
}
