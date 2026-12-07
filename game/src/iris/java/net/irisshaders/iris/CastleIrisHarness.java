package net.irisshaders.iris;

import java.nio.file.Files;

import net.irisshaders.iris.platform.IrisPlatformHelpers;
import net.irisshaders.iris.shaderpack.DimensionId;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;

/** Desktop smoke test: load a bundled pack through the Iris loader. */
public final class CastleIrisHarness {
   private CastleIrisHarness() {
   }

   public static void main(final String[] args) throws Exception {
      com.mojang.blaze3d.systems.RenderSystem.initRenderThread();
      Files.createDirectories(IrisPlatformHelpers.getInstance().getConfigDir());
      new Iris().onEarlyInitialize();
      Iris.getIrisConfig().setShaderPackName(args.length > 0 ? args[0] : "ComplementaryReimagined_r5.10.zip");
      Iris.loadShaderpack();
      ShaderPack pack = Iris.getCurrentPack().orElse(null);
      if (pack == null) {
         System.out.println("IRIS_PACK_LOAD_FAILED");
         System.exit(2);
         return;
      }

      ProgramSet overworld = pack.getProgramSet(DimensionId.OVERWORLD);
      ProgramSource terrain = overworld.get(ProgramId.TerrainSolid).orElse(null);
      System.out.println("IRIS_PACK=" + Iris.getCurrentPackName());
      System.out.println("IRIS_DIMENSIONS=" + pack.getDimensionMap().keySet());
      System.out.println("IRIS_TERRAIN_SOLID=" + (terrain != null && terrain.isValid()));
      System.out.println("IRIS_BOOLEAN_OPTIONS=" + pack.getShaderPackOptions().getOptionSet().getBooleanOptions().size());
      System.out.println("IRIS_LOADER_OK");
      System.exit(0);
   }
}
